package com.dsh.modrepo.download;

import org.json.JSONObject;

/**
 * 下载任务的状态与元数据。
 *
 * 一个任务对应一个目标文件，内部按 Range 切成若干段。
 * 状态机：WAITING → CONNECTING → DOWNLOADING → VERIFYING → DONE
 * 任一阶段可转 PAUSED / FAILED / CANCELED。
 */
public class DownloadTask {

    public static final String WAITING = "waiting";
    public static final String CONNECTING = "connecting";
    public static final String DOWNLOADING = "downloading";
    public static final String PAUSED = "paused";
    public static final String RESUMING = "resuming";
    public static final String VERIFYING = "verifying";
    public static final String DONE = "done";
    public static final String FAILED = "failed";
    public static final String CANCELED = "canceled";

    public String id;
    public String url;
    public String targetPath;
    public String fileName;
    public String source;          // 来源标识（repo/tools/rom/manual）
    public String artifactType;    // apk/root_module_zip/rom_ota_zip/...（下载后确定）
    public String postAction;      // none/install_apk/install_module/... 默认 none
    public String typeDetail;      // 判定依据，给 UI 显示
    public String sha256Expected;  // 可信摘要，没有就是 null

    public long totalBytes = -1;
    public long downloadedBytes = 0;
    public String etag;
    public String lastModified;
    public int threadCount = 8;
    public String state = WAITING;
    public String error;

    public long speedBytesPerSec;  // 采样计算的瞬时速度
    public long avgBytesPerSec;
    public long startedAt;
    public long updatedAt;

    public Segment[] segments;
    public boolean rangeSupported;

    public DownloadTask() {}

    public static class Segment {
        public int index;
        public long start;
        public long end;       // 含
        public long done;      // 已写字节
        public String state = WAITING;

        public Segment() {}
        public Segment(int i, long s, long e) { index = i; start = s; end = e; }
        public long length() { return end - start + 1; }
        public boolean complete() { return done >= length(); }
    }

    public boolean finished() {
        return DONE.equals(state) || FAILED.equals(state) || CANCELED.equals(state);
    }

    /** 状态 → JSON（给 Bridge 回传） */
    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("url", url);
            o.put("path", targetPath);
            o.put("name", fileName);
            o.put("source", source);
            o.put("artifactType", artifactType == null ? "" : artifactType);
            o.put("postAction", postAction == null ? Artifact.POST_NONE : postAction);
            o.put("typeDetail", typeDetail == null ? "" : typeDetail);
            o.put("state", state);
            o.put("total", totalBytes);
            o.put("done", downloadedBytes);
            o.put("speed", speedBytesPerSec);
            o.put("avgSpeed", avgBytesPerSec);
            o.put("threads", threadCount);
            o.put("range", rangeSupported);
            o.put("error", error == null ? "" : error);
            if (totalBytes > 0 && downloadedBytes >= 0) {
                o.put("progress", downloadedBytes * 100.0 / totalBytes);
                long left = totalBytes - downloadedBytes;
                o.put("eta", speedBytesPerSec > 0 ? left / speedBytesPerSec : -1);
            }
        } catch (Exception ignored) {}
        return o;
    }

    /** 持久化用的完整 JSON（含分段） */
    public JSONObject toStoreJson() {
        JSONObject o = toJson();
        try {
            o.put("etag", etag == null ? "" : etag);
            o.put("lm", lastModified == null ? "" : lastModified);
            o.put("sha256", sha256Expected == null ? "" : sha256Expected);
            o.put("started", startedAt);
            o.put("updated", updatedAt);
            if (segments != null) {
                org.json.JSONArray arr = new org.json.JSONArray();
                for (Segment s : segments) {
                    JSONObject so = new JSONObject();
                    so.put("i", s.index);
                    so.put("s", s.start);
                    so.put("e", s.end);
                    so.put("d", s.done);
                    so.put("st", s.state);
                    arr.put(so);
                }
                o.put("segments", arr);
            }
        } catch (Exception ignored) {}
        return o;
    }
}
