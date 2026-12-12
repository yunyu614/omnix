package com.dsh.modrepo.download;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 统一下载引擎。
 *
 * 特性：
 * - 多线程 Range 分段（默认 8，可配 1~16）；
 * - 断开后续传（分段状态持久化在 DownloadStore）；
 * - ETag / Last-Modified 校验，远端变了就重下，不拼旧段；
 * - 429/5xx 有限次退避重试；
 * - 暂停 / 继续 / 取消 / 重试；
 * - 校验（大小 + 可选 SHA-256 + ZIP 结构）。
 *
 * 状态通过 Listener 回调到 UI 线程，Bridge 只负责转发。
 */
public class DownloadEngine {

    public interface Listener {
        void onProgress(DownloadTask t);
        void onState(DownloadTask t);
    }

    /** 单段下载任务 */
    private static final class SegmentJob implements Runnable {
        final DownloadTask task;
        final DownloadTask.Segment seg;
        final String ifRange;
        final AtomicBoolean stopped;
        SegmentJob(DownloadTask t, DownloadTask.Segment s, String ir, AtomicBoolean stop) {
            task = t; seg = s; ifRange = ir; stopped = stop;
        }
        public void run() {
            // 由 DownloadEngine 实现，见 startSegment
        }
    }

    private final File baseDir;
    private final DownloadStore store;
    private final List<DownloadTask> tasks = new ArrayList<DownloadTask>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Listener listener;

    private ExecutorService pool;
    private final AtomicBoolean stopFlag = new AtomicBoolean(false);
    private volatile DownloadTask current;

    public DownloadEngine(File baseDir, Listener l) {
        this.baseDir = baseDir;
        this.baseDir.mkdirs();
        this.store = new DownloadStore(baseDir);
        this.listener = l;
        tasks.addAll(store.load());
        // 上次没跑完的任务标成 paused，等用户点继续
        boolean changed = false;
        for (DownloadTask t : tasks) {
            if (!t.finished()) { t.state = DownloadTask.PAUSED; changed = true; }
        }
        if (changed) store.save(tasks);
    }

    public List<DownloadTask> getAll() { return tasks; }

    public DownloadTask get(String id) {
        for (DownloadTask t : tasks) if (t.id.equals(id)) return t;
        return null;
    }

    public int maxThreads = 8;

    /** 创建任务，不自动开始 */
    public synchronized DownloadTask enqueue(String url, File target, String name, String source) {
        DownloadTask t = new DownloadTask();
        t.id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        t.url = url;
        t.targetPath = target == null ? new File(baseDir, name).getAbsolutePath() : target.getAbsolutePath();
        t.fileName = name;
        t.source = source == null ? "manual" : source;
        Artifact pre = Artifact.fromName(name, url);
        t.artifactType = pre.type;
        t.postAction = pre.postAction;
        t.typeDetail = pre.detail;
        t.threadCount = Math.max(1, Math.min(16, maxThreads));
        t.state = DownloadTask.WAITING;
        t.startedAt = System.currentTimeMillis();
        t.updatedAt = t.startedAt;
        tasks.add(t);
        store.save(tasks);
        return t;
    }

    /** 开始或恢复一个任务 */
    public void start(final String id) {
        final DownloadTask t = get(id);
        if (t == null || t.finished()) return;
        t.state = DownloadTask.CONNECTING;
        t.error = null;
        emitState(t);
        new Thread(new Runnable() { public void run() { runTask(t); } }, "omnix-dl-" + id).start();
    }

    /** 核心下载流程 */
    private void runTask(DownloadTask t) {
        try {
            File dest = new File(t.targetPath);
            File parent = dest.getParentFile();
            if (parent != null) parent.mkdirs();

            // 1. 探测
            HttpRangeClient.Probe p = HttpRangeClient.probe(t.url);
            if (p.error != null) { fail(t, "连接失败: " + p.error); return; }
            if (p.code >= 400) { fail(t, "HTTP " + p.code); return; }
            if (p.totalBytes < 0) { fail(t, "无法确定文件大小"); return; }

            // 2. 远端是否变了
            if (t.totalBytes > 0 && t.totalBytes != p.totalBytes) {
                // 大小变了，旧分段作废
                resetSegments(t);
            }
            if (t.etag != null && p.etag != null && !t.etag.equals(p.etag)) {
                resetSegments(t);
            }
            t.totalBytes = p.totalBytes;
            t.etag = p.etag;
            t.lastModified = p.lastModified;
            t.rangeSupported = p.rangeSupported;

            // 3. 分段
            if (p.rangeSupported && p.totalBytes >= 65536) {
                if (t.segments == null || t.segments.length == 0) {
                    t.segments = splitSegments(p.totalBytes, t.threadCount);
                }
            } else {
                t.segments = new DownloadTask.Segment[]{
                        new DownloadTask.Segment(0, 0, p.totalBytes - 1)};
                t.rangeSupported = false;
            }

            t.state = DownloadTask.DOWNLOADING;
            emitState(t);

            // 4. 并发跑分段
            boolean ok;
            if (p.rangeSupported) {
                ok = runMulti(t, dest);
            } else {
                ok = runSingle(t, dest);
            }
            if (!ok) return;  // fail 已在内部调用

            // 5. 校验
            t.state = DownloadTask.VERIFYING;
            emitState(t);
            String v = DownloadVerifier.verify(dest, t.totalBytes, t.sha256Expected);
            if (v != null) { fail(t, v); return; }

            // 下载完成后用真实文件精判类型（ZIP 中央目录 / 魔数），
            // 覆盖下载前按扩展名的粗判。postAction 仍只表示"可以做什么"，不自动执行。
            Artifact real = Artifact.inspect(dest, t.fileName, t.url);
            t.artifactType = real.type;
            t.postAction = real.postAction;
            t.typeDetail = real.detail + (real.certain ? "" : "（未确认）");

            t.state = DownloadTask.DONE;
            t.downloadedBytes = t.totalBytes;
            t.updatedAt = System.currentTimeMillis();
            store.save(tasks);
            emitState(t);
        } catch (Exception e) {
            fail(t, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private DownloadTask.Segment[] splitSegments(long total, int n) {
        n = Math.max(1, Math.min(16, n));
        DownloadTask.Segment[] out = new DownloadTask.Segment[n];
        long chunk = total / n;
        long start = 0;
        for (int i = 0; i < n; i++) {
            long end = (i == n - 1) ? total - 1 : start + chunk - 1;
            out[i] = new DownloadTask.Segment(i, start, end);
            start = end + 1;
        }
        return out;
    }

    private void resetSegments(DownloadTask t) {
        t.segments = null;
        t.downloadedBytes = 0;
        File tmp = new File(t.targetPath + ".part");
        if (tmp.exists()) tmp.delete();
    }

    /** 多线程分段下载到 .part 文件 */
    private boolean runMulti(final DownloadTask t, File dest) {
        final File part = new File(t.targetPath + ".part");
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(part, "rw");
            raf.setLength(t.totalBytes);
            raf.close();
            raf = null;

            pool = Executors.newFixedThreadPool(t.threadCount);
            List<Future<Boolean>> futures = new ArrayList<Future<Boolean>>();
            final String ifRange = t.etag != null ? t.etag : t.lastModified;

            for (final DownloadTask.Segment seg : t.segments) {
                if (seg.complete()) continue;
                futures.add(pool.submit(new java.util.concurrent.Callable<Boolean>() {
                    public Boolean call() { return fetchSegment(t, seg, ifRange, part); }
                }));
            }
            boolean allOk = true;
            for (Future<Boolean> f : futures) {
                try {
                    if (!f.get()) allOk = false;
                } catch (Exception e) {
                    allOk = false;
                }
            }
            pool.shutdown();
            pool.awaitTermination(5, TimeUnit.SECONDS);
            pool = null;

            if (stopFlag.get()) { t.state = DownloadTask.PAUSED; emitState(t); return false; }
            if (!allOk) { fail(t, "部分分段下载失败"); return false; }

            // 合并：.part → 目标
            if (!part.renameTo(dest)) {
                // 跨分区或被占用，退回复制
                copyFile(part, dest);
                part.delete();
            }
            return true;
        } catch (Exception e) {
            fail(t, e.getMessage());
            return false;
        } finally {
            if (raf != null) try { raf.close(); } catch (Exception ignored) {}
            if (pool != null) { pool.shutdownNow(); pool = null; }
        }
    }

    private boolean fetchSegment(DownloadTask t, DownloadTask.Segment seg,
                                 String ifRange, File part) {
        int attempt = 0;
        while (true) {
            if (stopFlag.get()) return false;
            HttpURLConnection c = null;
            RandomAccessFile raf = null;
            try {
                c = HttpRangeClient.openRange(t.url, seg.start + seg.done, seg.end, ifRange);
                if (!HttpRangeClient.checkContentRange(c, seg.start + seg.done, seg.end)) {
                    c.disconnect();
                    c = null;
                    throw new java.io.IOException("Content-Range 不匹配");
                }
                InputStream in = c.getInputStream();
                raf = new RandomAccessFile(part, "rw");
                raf.seek(seg.start + seg.done);
                byte[] buf = new byte[65536];
                int n;
                long segDone = seg.done;
                long lastEmit = 0;
                while ((n = in.read(buf)) > 0) {
                    if (stopFlag.get()) { in.close(); return false; }
                    raf.write(buf, 0, n);
                    segDone += n;
                    synchronized (t) {
                        t.downloadedBytes += n;
                    }
                    if (System.currentTimeMillis() - lastEmit > 200) {
                        lastEmit = System.currentTimeMillis();
                        emitProgress(t);
                    }
                }
                in.close();
                seg.done = segDone;
                return true;
            } catch (java.io.IOException e) {
                int code = c == null ? 0 : 0;
                attempt++;
                if (attempt > 3) return false;
                // 退避
                try { Thread.sleep(500L * attempt); } catch (Exception ignored) {}
            } catch (Exception e) {
                attempt++;
                if (attempt > 3) return false;
                try { Thread.sleep(500L * attempt); } catch (Exception ignored) {}
            } finally {
                if (raf != null) try { raf.close(); } catch (Exception ignored) {}
                if (c != null) c.disconnect();
            }
        }
    }

    /** 单线程下载（服务器不支持 Range） */
    private boolean runSingle(DownloadTask t, File dest) {
        HttpURLConnection c = null;
        FileOutputStream out = null;
        try {
            c = HttpRangeClient.open(t.url, "GET");
            int code = c.getResponseCode();
            if (code != 200) { fail(t, "HTTP " + code); return false; }
            InputStream in = c.getInputStream();
            File tmp = new File(t.targetPath + ".part");
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int n;
            long lastEmit = 0;
            while ((n = in.read(buf)) > 0) {
                if (stopFlag.get()) {
                    in.close();
                    out.close();
                    t.state = DownloadTask.PAUSED;
                    emitState(t);
                    return false;
                }
                out.write(buf, 0, n);
                t.downloadedBytes += n;
                if (System.currentTimeMillis() - lastEmit > 200) {
                    lastEmit = System.currentTimeMillis();
                    emitProgress(t);
                }
            }
            out.close();
            out = null;
            in.close();
            if (!tmp.renameTo(dest)) { copyFile(tmp, dest); tmp.delete(); }
            return true;
        } catch (Exception e) {
            fail(t, e.getMessage());
            return false;
        } finally {
            if (out != null) try { out.close(); } catch (Exception ignored) {}
            if (c != null) c.disconnect();
        }
    }

    private void copyFile(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            try { in.close(); } catch (Exception ignored) {}
            try { out.close(); } catch (Exception ignored) {}
        }
    }

    private void fail(DownloadTask t, String msg) {
        t.state = DownloadTask.FAILED;
        t.error = msg;
        t.updatedAt = System.currentTimeMillis();
        store.save(tasks);
        emitState(t);
    }

    public void pause(String id) {
        DownloadTask t = get(id);
        if (t == null || t.finished()) return;
        stopFlag.set(true);
        if (pool != null) pool.shutdownNow();
        t.state = DownloadTask.PAUSED;
        t.updatedAt = System.currentTimeMillis();
        store.save(tasks);
        emitState(t);
    }

    public void resume(String id) {
        DownloadTask t = get(id);
        if (t == null || !DownloadTask.PAUSED.equals(t.state)) return;
        stopFlag.set(false);
        start(id);
    }

    public void cancel(String id) {
        DownloadTask t = get(id);
        if (t == null) return;
        stopFlag.set(true);
        if (pool != null) pool.shutdownNow();
        t.state = DownloadTask.CANCELED;
        t.updatedAt = System.currentTimeMillis();
        File tmp = new File(t.targetPath + ".part");
        if (tmp.exists()) tmp.delete();
        store.save(tasks);
        emitState(t);
    }

    private void emitProgress(final DownloadTask t) {
        t.updatedAt = System.currentTimeMillis();
        ui.post(new Runnable() { public void run() {
            if (listener != null) listener.onProgress(t);
        }});
    }

    private void emitState(final DownloadTask t) {
        store.save(tasks);
        ui.post(new Runnable() { public void run() {
            if (listener != null) listener.onState(t);
        }});
    }

    /** 设置并发线程数（新任务生效，运行中的任务不变） */
    public void setThreads(int n) {
        maxThreads = Math.max(1, Math.min(16, n));
    }

    /** 清理已取消/已完成超过 7 天的任务记录 */
    public synchronized void prune() {
        long cutoff = System.currentTimeMillis() - 7L * 24 * 3600 * 1000;
        boolean changed = false;
        for (int i = tasks.size() - 1; i >= 0; i--) {
            DownloadTask t = tasks.get(i);
            if (t.updatedAt < cutoff && (DownloadTask.DONE.equals(t.state)
                    || DownloadTask.CANCELED.equals(t.state))) {
                tasks.remove(i);
                changed = true;
            }
        }
        if (changed) store.save(tasks);
    }
}
