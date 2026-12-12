package com.dsh.modrepo.payload;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * payload-dumper-go 的进程封装。
 *
 * 二进制放在 assets/payload/payload-dumper-arm64，首次使用时解压到 filesDir/bin。
 * 只做只读提取：list / metadata / extract，不写系统分区。
 */
public class PayloadEngine {

    /** 作为 native lib 打包（lib/arm64-v8a/libpayload_dumper.so），安装后位于 nativeLibraryDir，可执行 */
    public static final String BIN_NAME = "libpayload_dumper.so";

    private final Context app;
    private final File binFile;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public interface ListCb {
        void onList(List<Partition> parts, String device, String version, String err);
    }

    public interface ProgressCb {
        void onProgress(String phase, int percent, String partition, String line);
    }

    public interface ExtractCb {
        void onDone(boolean ok, String outDir, String err);
    }

    public interface CancelCheck {
        boolean isCancelled();
    }

    public static class Partition {
        public String name;
        public long size;
        public String op;          // FULL / DIFF / ...
        public boolean needsOld;
        public boolean supported;
        public long downloaded;    // 已知时
        public String sha256;      // metadata 声明时

        public Partition(String name, long size, String op, boolean needsOld, boolean supported) {
            this.name = name;
            this.size = size;
            this.op = op;
            this.needsOld = needsOld;
            this.supported = supported;
        }
    }

    public PayloadEngine(Context ctx) {
        this.app = ctx.getApplicationContext();
        String nativeDir = app.getApplicationInfo().nativeLibraryDir;
        File nb = nativeDir == null ? null : new File(nativeDir, BIN_NAME);
        // app 数据目录在 Android 10+ 的 SELinux 下通常禁止 exec（app_data_file 无 execute 权限），
        // 所以优先用安装时解压出来的 nativeLibraryDir 副本
        this.binFile = (nb != null && nb.exists()) ? nb : new File(app.getFilesDir(), "bin/" + BIN_NAME);
    }

    /** 确保二进制就位；不依赖 root。 */
    public boolean ensureBinary() {
        try {
            // nativeLibraryDir 里已有可执行副本，直接用
            if (binFile.exists() && binFile.canExecute()) return true;
            File dir = binFile.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            long assetSize = -1;
            try (InputStream probe = app.getAssets().open("payload/" + BIN_NAME)) {
                assetSize = readFully(probe, null);
            } catch (Exception ignored) { }
            if (binFile.exists() && assetSize > 0 && binFile.length() == assetSize) {
                binFile.setExecutable(true, false);
                return true;
            }
            try (InputStream in = app.getAssets().open("payload/" + BIN_NAME);
                 OutputStream out = new FileOutputStream(binFile)) {
                copy(in, out);
            }
            binFile.setExecutable(true, false);
            binFile.setReadable(true, false);
            return binFile.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 把 SAF URI 复制到 cache，返回本地路径。只做一次，避免每次子进程重新读 content://。 */
    public String localize(Uri uri, File cacheDir, ProgressCb cb) throws Exception {
        String name = "payload-input.bin";
        try {
            String last = uri.getLastPathSegment();
            if (last != null && last.length() > 0) name = last.replaceAll("[^A-Za-z0-9._-]", "_");
        } catch (Exception ignored) { }
        File dst = new File(cacheDir, name);
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("无法打开来源");
            try (OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[64 * 1024];
                long total = 0, lastTick = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    total += n;
                    if (cb != null && System.currentTimeMillis() - lastTick > 200) {
                        lastTick = System.currentTimeMillis();
                        int pct0 = -1;
                        try {
                            long len = dst.length();
                            pct0 = len > 0 ? (int) (total * 100 / Math.max(len, total)) : 0;
                        } catch (Exception ignored) { }
                        final int pct = pct0;
                        final long totalF = total;
                        final ProgressCb fcb = cb;
                        main.post(new Runnable() { public void run() { fcb.onProgress("copy", pct, "", "已复制 " + human(totalF)); } });
                    }
                }
            }
        }
        return dst.getAbsolutePath();
    }

    /** 列分区（-j JSON）。 */
    public void list(final String localPath, final ListCb cb) {
        io.execute(new Runnable() { public void run() {
            try {
                if (!ensureBinary()) {
                    post(cb, null, null, null, "引擎未就位");
                    return;
                }
                // 标准 payload-dumper-go：-l 列表，-m 机器可读（name:sizeKB 每行）
                // 支持 http(s) 直链：引擎内部按 Range 只读需要的字节，不下载整包
                Proc r = execCmd(new String[]{binFile.getAbsolutePath(), "-l", "-m", localPath}, 180_000, null);
                if (r.code != 0) {
                    post(cb, null, null, null, "list 失败(" + r.code + "): " + tail(r.stderr(), 300));
                    return;
                }
                String json = r.out().trim();
                int i = json.indexOf('[');
                if (i < 0) i = json.indexOf('{');
                if (i < 0) {
                    post(cb, null, null, null, "list 无输出");
                    return;
                }
                json = json.substring(i);
                List<Partition> parts = parseList(json);
                post(cb, parts, null, null, null);
            } catch (Throwable t) {
                post(cb, null, null, null, err(t));
            }
        } });
    }

    /** 提取。partitions 为空表示全量（由 UI 明确确认后传入全部名字）。 */
    public void extract(final String localPath, final List<String> partitions, final File outDir, final int concurrency,
                        final ProgressCb cb, final ExtractCb done, final CancelCheck cancel) {
        io.execute(new Runnable() { public void run() {
            Proc proc = null;
            try {
                final ExtractCb fdone = done;
                if (!ensureBinary()) { main.post(new Runnable() { public void run() { fdone.onDone(false, null, "引擎未就位"); } }); return; }
                if (!outDir.exists() && !outDir.mkdirs()) { main.post(new Runnable() { public void run() { fdone.onDone(false, null, "无法创建输出目录"); } }); return; }
                List<String> cmd = new ArrayList<>();
                cmd.add(binFile.getAbsolutePath());
                cmd.add("-o");
                cmd.add(outDir.getAbsolutePath());
                // 标准 CLI：-c 是并发数（flag 名 concurrency 的简写）
                cmd.add("-c");
                cmd.add(String.valueOf(Math.max(1, Math.min(concurrency, 8))));
                if (partitions != null && !partitions.isEmpty()) {
                    cmd.add("-p");
                    cmd.add(join(partitions, ","));
                }
                cmd.add(localPath);
                final Proc[] ref = new Proc[1];
                proc = new Proc(cmd, cancel);
                ref[0] = proc;
                final ProgressCb fcb = cb;
                proc.lineCb = new Proc.LineSink() {
                    public void on(String line) {
                        if (fcb == null || line == null || line.isEmpty()) return;
                        int pct = -1;
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})\\s*%").matcher(line);
                        if (m.find()) { try { pct = Integer.parseInt(m.group(1)); } catch (Throwable ignored) { } }
                        final int fp = pct;
                        final String fl = line.length() > 160 ? line.substring(0, 160) : line;
                        main.post(new Runnable() { public void run() { fcb.onProgress("extract", fp, "", fl); } });
                    }
                };
                proc.start();
                final Proc fproc = proc;
                proc.pump(new Runnable() { public void run() {
                    if (cancel != null && cancel.isCancelled() && fproc != null) fproc.kill();
                } });
                proc.waitFor(0);
                int code = proc.awaitCode();
                boolean cancelled = cancel != null && cancel.isCancelled();
                final String outPath = outDir.getAbsolutePath();
                if (cancelled) {
                    main.post(new Runnable() { public void run() { fdone.onDone(false, outPath, "已取消"); } });
                } else if (code != 0) {
                    final String e = tail(proc.stderr(), 400);
                    final int fcode = code;
                    main.post(new Runnable() { public void run() { fdone.onDone(false, outPath, "提取失败(" + fcode + "): " + e); } });
                } else {
                    main.post(new Runnable() { public void run() { fdone.onDone(true, outPath, null); } });
                }
            } catch (Throwable t) {
                if (proc != null) proc.kill();
                final ExtractCb fdone2 = done;
                final String op2 = outDir != null ? outDir.getAbsolutePath() : null;
                final String msg = err(t);
                main.post(new Runnable() { public void run() { fdone2.onDone(false, op2, msg); } });
            }
        } });
    }

    // ---- 内部 ----

    private List<Partition> parseList(String json) throws Exception {
        // 机器可读格式：每行 "name:sizeKB"
        String t = json.trim();
        if (!t.startsWith("[") && !t.startsWith("{")) {
            List<Partition> lines = new ArrayList<>();
            for (String line : t.split("\n")) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("Found") || l.startsWith("payload")) continue;
                int c = l.lastIndexOf(':');
                if (c <= 0) continue;
                String nm = l.substring(0, c).trim();
                long kb = 0;
                try { kb = Long.parseLong(l.substring(c + 1).trim()); } catch (Throwable ignored) { }
                if (nm.isEmpty() || nm.contains(" ")) continue;
                lines.add(new Partition(nm, kb * 1024L, "FULL", false, true));
            }
            if (!lines.isEmpty()) return lines;
        }
        List<Partition> out = new ArrayList<>();
        if (json.startsWith("{")) {
            JSONObject o = new JSONObject(json);
            JSONArray arr = o.optJSONArray("partitions");
            if (arr != null) json = arr.toString();
        }
        JSONArray arr = json.startsWith("[") ? new JSONArray(json) : new JSONArray("[" + json + "]");
        Pattern pct = Pattern.compile("(\\d+)%");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String name = first(o, "partition_name", "name", "PartitionName");
            if (name == null || name.isEmpty()) continue;
            long size = o.optLong("size", o.optLong("partition_size", 0));
            String op = first(o, "operation", "op", "type");
            if (op == null) op = "FULL";
            String ops = op.toUpperCase();
            boolean diff = ops.contains("DIFF") || ops.contains("DELTA");
            String unsupported = first(o, "unsupported", "note");
            boolean sup = !(unsupported != null && !unsupported.isEmpty());
            if (diff) sup = false; // 增量需旧镜像，UI 单独处理
            out.add(new Partition(name, size, op, diff, sup));
        }
        return out;
    }

    private Proc execCmd(String[] cmd, long timeoutMs, CancelCheck cancel) throws Exception {
        Proc p = new Proc(java.util.Arrays.asList(cmd), cancel);
        p.start();
        p.pump(null);
        p.waitFor(timeoutMs);
        p.code = p.awaitCode();
        return p;
    }

    private void post(ListCb cb, List<Partition> parts, final String dev, final String ver, final String err) {
        final List<Partition> fParts = parts;
        final ListCb fcb = cb;
        main.post(new Runnable() { public void run() { fcb.onList(fParts, dev, ver, err); } });
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) {
            if (o.has(k)) {
                String v = o.optString(k, null);
                if (v != null && !v.isEmpty()) return v;
            }
        }
        return null;
    }

    private static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(l.get(i));
        }
        return sb.toString();
    }

    public static String human(long b) {
        if (b < 1024) return b + " B";
        double k = b / 1024.0;
        if (k < 1024) return String.format(java.util.Locale.US, "%.1f KB", k);
        double m = k / 1024.0;
        if (m < 1024) return String.format(java.util.Locale.US, "%.1f MB", m);
        return String.format(java.util.Locale.US, "%.2f GB", m / 1024.0);
    }

    private static long readFully(InputStream in, OutputStream out) throws java.io.IOException {
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) { total += n; if (out != null) out.write(buf, 0, n); }
        return total;
    }

    private static void copy(InputStream in, OutputStream out) throws java.io.IOException {
        readFully(in, out);
    }

    private static String tail(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        if (s.isEmpty()) return "";
        return s.length() > max ? s.substring(s.length() - max) : s;
    }

    private static String err(Throwable t) {
        return t.getClass().getSimpleName() + ": " + (t.getMessage() == null ? "" : t.getMessage());
    }

    /** 子进程封装：流式读 stdout/stderr，支持取消。 */
    private static class Proc {
        private final ProcessBuilder pb;
        private final CancelCheck cancel;
        private Process p;
        private final StringBuilder out = new StringBuilder();
        private final StringBuilder err = new StringBuilder();
        private final AtomicBoolean killed = new AtomicBoolean(false);

        interface LineSink { void on(String line); }
        LineSink lineCb;

        Proc(List<String> cmd, CancelCheck cancel) {
            this.pb = new ProcessBuilder(cmd);
            this.pb.redirectErrorStream(false);
            this.cancel = cancel;
        }

        void start() throws java.io.IOException {
            pb.environment().put("TMPDIR", appTmp());
            p = pb.start();
        }

        private static String appTmp() {
            return "/data/local/tmp";
        }

        void pump(Runnable onCheck) {
            Thread t1 = new Thread(new Runnable() { public void run() { readStream(p.getInputStream(), out, false); } });
            Thread t2 = new Thread(new Runnable() { public void run() { readStream(p.getErrorStream(), err, true); } });
            t1.start(); t2.start();
            if (onCheck != null) {
                Thread t3 = new Thread(new Runnable() { public void run() {
                    while (p.isAlive()) {
                        onCheck.run();
                        try { Thread.sleep(200); } catch (InterruptedException e) { return; }
                    }
                } });
                t3.setDaemon(true); t3.start();
            }
        }

        private void readStream(InputStream in, StringBuilder sink, boolean stderr) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sink.append(line).append('\n');
                    if (lineCb != null) { final String l = line; lineCb.on(l); }
                }
            } catch (Throwable ignored) { }
        }

        int awaitCode() { try { return p.waitFor(); } catch (InterruptedException e) { return -1; } }
        void waitFor(long ms) {
            try { if (ms <= 0) p.waitFor(); else p.waitFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS); }
            catch (InterruptedException ignored) { }
        }
        void kill() {
            if (!killed.compareAndSet(false, true)) return;
            try { p.destroy(); } catch (Throwable ignored) { }
            try {
                // 递归杀掉子进程树（payload-dumper 可能 fork 解压 worker）
                killTree(pidOf(p));
            } catch (Throwable ignored) { }
            try { p.destroyForcibly(); } catch (Throwable ignored) { }
        }

        private static int pidOf(Process proc) {
            try {
                java.lang.reflect.Field f = proc.getClass().getDeclaredField("pid");
                f.setAccessible(true);
                return f.getInt(proc);
            } catch (Throwable t) {
                return -1;
            }
        }

        private static void killTree(int pid) {
            if (pid <= 0) return;
            // 先杀子进程，再杀自己
            File dir = new File("/proc/" + pid + "/task");
            File[] tasks = dir.listFiles();
            if (tasks != null) {
                for (File t : tasks) {
                    File ch = new File(t, "children");
                    try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(ch))) {
                        String line = r.readLine();
                        if (line == null || line.trim().isEmpty()) continue;
                        for (String c : line.trim().split("\\s+")) {
                            try { killTree(Integer.parseInt(c)); } catch (Throwable ignored) { }
                        }
                    } catch (Throwable ignored) { }
                }
            }
            try { Runtime.getRuntime().exec(new String[]{"kill", "-9", String.valueOf(pid)}).waitFor(); }
            catch (Throwable ignored) { }
        }
        String out() { return out.toString(); }
        String stderr() { return err.toString(); }
        int code;
    }
}
