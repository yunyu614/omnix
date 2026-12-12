package com.dsh.modrepo.download;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * HTTP Range 客户端。负责单次 Range 请求的发起、状态码判定和响应头解析。
 *
 * 只做协议层的事：不写文件、不管重试策略（由 DownloadEngine 决定）。
 */
public class HttpRangeClient {

    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36";

    public static final int OK = 200;
    public static final int PARTIAL = 206;
    public static final int RANGE_NOT_SATISFIABLE = 416;

    /** 探测结果 */
    public static class Probe {
        public long totalBytes = -1;
        public boolean rangeSupported;
        public String etag;
        public String lastModified;
        public int code;
        public String error;
    }

    /**
     * 探测资源大小和 Range 能力。
     *
     * 先 HEAD，HEAD 被拒再 GET 读 0-0 的 Range 看是否 206。
     */
    public static Probe probe(String url) {
        Probe p = new Probe();
        HttpURLConnection c = null;
        try {
            c = open(url, "HEAD");
            p.code = c.getResponseCode();
            readHeaders(c, p);
            if (p.code >= 200 && p.code < 300) {
                // 服务器对 HEAD 返回了 Content-Length，再看是否 Accept-Ranges
                p.rangeSupported = "bytes".equalsIgnoreCase(c.getHeaderField("Accept-Ranges"));
                if (p.totalBytes < 0) {
                    c.disconnect();
                    c = null;
                    return probeByGet(url);
                }
                if (!p.rangeSupported) {
                    // 有些服务器 HEAD 不报 Accept-Ranges，但 GET Range 可用，再确认一次
                    c.disconnect();
                    c = null;
                    Probe g = probeByGet(url);
                    if (g.rangeSupported) p.rangeSupported = true;
                    if (g.totalBytes > 0) p.totalBytes = g.totalBytes;
                }
                return p;
            }
            // HEAD 不被支持，退回 GET
            c.disconnect();
            c = null;
            return probeByGet(url);
        } catch (Exception e) {
            p.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return p;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static Probe probeByGet(String url) {
        Probe p = new Probe();
        HttpURLConnection c = null;
        try {
            c = open(url, "GET");
            c.setRequestProperty("Range", "bytes=0-0");
            p.code = c.getResponseCode();
            readHeaders(c, p);
            if (p.code == PARTIAL) {
                p.rangeSupported = true;
                String cr = c.getHeaderField("Content-Range"); // bytes 0-0/12345
                if (cr != null) {
                    int slash = cr.lastIndexOf('/');
                    if (slash >= 0) {
                        try { p.totalBytes = Long.parseLong(cr.substring(slash + 1).trim()); }
                        catch (Exception ignored) {}
                    }
                }
            } else if (p.code == OK) {
                p.rangeSupported = false;
            }
            return p;
        } catch (Exception e) {
            p.error = e.getClass().getSimpleName() + ": " + e.getMessage();
            return p;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static void readHeaders(HttpURLConnection c, Probe p) {
        String len = c.getHeaderField("Content-Length");
        if (len != null) {
            try { p.totalBytes = Long.parseLong(len.trim()); } catch (Exception ignored) {}
        }
        p.etag = c.getHeaderField("ETag");
        p.lastModified = c.getHeaderField("Last-Modified");
    }

    /** 发起一个 Range 请求。调用方负责读流和关连接 */
    public static HttpURLConnection openRange(String url, long start, long end,
                                              String ifRange) throws IOException {
        HttpURLConnection c = open(url, "GET");
        c.setRequestProperty("Range", "bytes=" + start + "-" + end);
        if (ifRange != null && ifRange.length() > 0) {
            c.setRequestProperty("If-Range", ifRange);
        }
        int code = c.getResponseCode();
        if (code != PARTIAL && code != OK) {
            c.disconnect();
            throw new IOException("HTTP " + code + " (期望 206/200)");
        }
        if (code == OK) {
            // 服务器忽略了 Range，返回整个文件，不能当成单段数据写
            c.disconnect();
            throw new IOException("服务器不支持 Range（返回 200）");
        }
        return c;
    }

    /** 校验响应里的 Content-Range 是否与请求区间一致 */
    public static boolean checkContentRange(HttpURLConnection c, long start, long end) {
        String cr = c.getHeaderField("Content-Range"); // bytes 0-99/12345
        if (cr == null) return false;
        cr = cr.trim();
        if (!cr.startsWith("bytes ")) return false;
        String rest = cr.substring(6).trim();
        int slash = rest.indexOf('/');
        if (slash < 0) return false;
        String range = rest.substring(0, slash).trim();
        int dash = range.indexOf('-');
        if (dash < 0) return false;
        try {
            long s = Long.parseLong(range.substring(0, dash).trim());
            long e = Long.parseLong(range.substring(dash + 1).trim());
            return s == start && e == end;
        } catch (Exception e) {
            return false;
        }
    }

    public static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Encoding", "identity");
        // 跟随重定向由 HttpURLConnection 默认处理，但要允许跨协议
        c.setInstanceFollowRedirects(true);
        return c;
    }

    /** 读流到缓冲区，返回实际读到的字节数；-1 表示 EOF */
    public static int read(InputStream in, byte[] buf) throws IOException {
        return in.read(buf);
    }
}
