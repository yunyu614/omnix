package com.dsh.modrepo.download;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 下载任务持久化。
 *
 * 用应用私有目录下的一个 JSON 文件存所有任务，进程被杀/重启后可恢复。
 * 不做数据库，任务量级很小；写入用临时文件 + rename 保证原子性。
 */
public class DownloadStore {

    private final File file;

    public DownloadStore(File baseDir) {
        File d = new File(baseDir, "download");
        d.mkdirs();
        this.file = new File(d, "tasks.json");
    }

    /** 读全部任务；文件不存在或损坏返回空列表，不抛异常 */
    public List<DownloadTask> load() {
        List<DownloadTask> out = new ArrayList<DownloadTask>();
        if (!file.isFile()) return out;
        try {
            FileInputStream in = new FileInputStream(file);
            byte[] buf = new byte[(int) file.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n <= 0) break;
                off += n;
            }
            in.close();
            JSONObject root = new JSONObject(new String(buf, "UTF-8"));
            JSONArray arr = root.optJSONArray("tasks");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DownloadTask t = new DownloadTask();
                t.id = o.optString("id");
                t.url = o.optString("url");
                t.targetPath = o.optString("path");
                t.fileName = o.optString("name");
                t.source = o.optString("source");
                t.etag = o.optString("etag");
                t.lastModified = o.optString("lm");
                t.sha256Expected = o.optString("sha256");
                t.totalBytes = o.optLong("total", -1);
                t.downloadedBytes = o.optLong("done", 0);
                t.threadCount = o.optInt("threads", 8);
                t.state = o.optString("state", DownloadTask.WAITING);
                t.error = o.optString("error");
                t.startedAt = o.optLong("started", 0);
                t.updatedAt = o.optLong("updated", 0);
                t.rangeSupported = o.optBoolean("range", false);
                JSONArray segs = o.optJSONArray("segments");
                if (segs != null) {
                    t.segments = new DownloadTask.Segment[segs.length()];
                    for (int j = 0; j < segs.length(); j++) {
                        JSONObject so = segs.optJSONObject(j);
                        if (so == null) continue;
                        DownloadTask.Segment s = new DownloadTask.Segment();
                        s.index = so.optInt("i");
                        s.start = so.optLong("s");
                        s.end = so.optLong("e");
                        s.done = so.optLong("d");
                        s.state = so.optString("st", DownloadTask.WAITING);
                        t.segments[j] = s;
                    }
                }
                out.add(t);
            }
        } catch (Exception ignored) {
            // 损坏就丢弃，任务会显示失败，不静默拼错文件
        }
        return out;
    }

    /** 全量保存（临时文件 + rename，避免写一半崩溃留下坏 JSON） */
    public synchronized void save(List<DownloadTask> tasks) {
        try {
            JSONObject root = new JSONObject();
            JSONArray arr = new JSONArray();
            for (DownloadTask t : tasks) arr.put(t.toStoreJson());
            root.put("tasks", arr);
            root.put("v", 1);
            File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(root.toString().getBytes("UTF-8"));
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!tmp.renameTo(file)) {
                file.delete();
                tmp.renameTo(file);
            }
        } catch (Exception ignored) {
            // 持久化失败不影响当前会话
        }
    }
}
