package com.dsh.modrepo.download;

import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.Locale;

/**
 * 固件 / 下载链接探测。
 *
 * 只做 HEAD（失败时降级为 GET 前几字节 + Range 探测），不下载文件内容。
 * 输出用于：
 *   1. 告诉用户这个链接到底是什么（OTA ZIP / payload.bin / Fastboot ROM / APK / 网页）
 *   2. 判断服务端是否支持 Range（决定下载器能不能多线程）
 *   3. 给出后续动作建议，不自动执行
 */
public final class FirmwareProbe {

    public static final String T_OTA_ZIP = "rom_ota_zip";
    public static final String T_PAYLOAD = "payload_bin";
    public static final String T_FASTBOOT = "fastboot_rom";
    public static final String T_FACTORY = "factory_image";
    public static final String T_IMAGE = "partition_image";
    public static final String T_APK = "apk";
    public static final String T_ZIP = "generic_zip";
    public static final String T_BIN = "binary";
    public static final String T_HTML = "web_page";
    public static final String T_UNKNOWN = "unknown";

    public String finalUrl = "";
    public int status = -1;
    public String contentType = "";
    public long length = -1;
    public String fileName = "";
    public boolean rangeSupported;
    public String type = T_UNKNOWN;
    public String hint = "";
    public String error = "";

    public static FirmwareProbe probe(String url) {
        FirmwareProbe p = new FirmwareProbe();
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            p.error = "只支持 http(s) 链接";
            return p;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            // 弱网下 12s/20s 会让用户以为卡死；缩短到 6s/8s，失败立刻报错
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestMethod("HEAD");
            c.setRequestProperty("User-Agent", "Omnix/2.5 (Android)");
            // 注意：HEAD 上不要带 Range。阿里云 OSS 等对象存储对 HEAD+Range
            // 会走额外分支，反而更慢；Range 只在下面的 GET 降级里用。

            int code = c.getResponseCode();

            // 部分 CDN 对 HEAD 返回 403/405/501，降级为 1 字节 GET 只读响应头
            if (code == 403 || code == 405 || code == 501) {
                try { c.disconnect(); } catch (Throwable ignored) { }
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setConnectTimeout(6000);
                c.setReadTimeout(8000);
                c.setRequestMethod("GET");
                c.setRequestProperty("User-Agent", "Omnix/2.5 (Android)");
                c.setRequestProperty("Range", "bytes=0-0");
                code = c.getResponseCode();
            }
            p.status = code;
            p.finalUrl = c.getURL().toString();

            String ct = c.getContentType();
            p.contentType = ct == null ? "" : ct.toLowerCase(Locale.US);
            long len = c.getContentLengthLong();
            if (len <= 0) {
                // HEAD 的 Content-Length 有时是 0，尝试 Content-Range
                String cr = c.getHeaderField("Content-Range");
                if (cr != null) {
                    int slash = cr.lastIndexOf('/');
                    if (slash > 0) {
                        try { len = Long.parseLong(cr.substring(slash + 1).trim()); } catch (Throwable ignored) { }
                    }
                }
            }
            p.length = len;
            p.rangeSupported = "bytes".equalsIgnoreCase(c.getHeaderField("Accept-Ranges"))
                    || code == 206;

            p.fileName = nameFromUrl(p.finalUrl);
            if (p.fileName.isEmpty()) p.fileName = nameFromDisposition(c.getHeaderField("Content-Disposition"));

            p.type = classify(p.fileName, p.contentType, code);
            p.hint = hintFor(p.type, p.rangeSupported);
            if (code >= 400) {
                p.error = "服务器返回 " + code;
            }
        } catch (IOException e) {
            p.error = e.getClass().getSimpleName() + "：" + safe(e.getMessage());
        } catch (Throwable t) {
            p.error = "探测失败：" + safe(t.getMessage());
        } finally {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
        }
        return p;
    }

    /** 纯按名字/类型判定，供离线或已知文件名时复用 */
    public static String classify(String fileName, String contentType, int status) {
        String n = fileName == null ? "" : fileName.toLowerCase(Locale.US);
        String ct = contentType == null ? "" : contentType.toLowerCase(Locale.US);

        if (ct.contains("text/html") || n.endsWith(".html") || n.endsWith(".htm")) return T_HTML;

        if (n.endsWith("payload.bin") || n.equals("payload.bin")) return T_PAYLOAD;
        if (n.endsWith(".img") || ct.contains("application/octet-stream") && n.endsWith(".img")) return T_IMAGE;

        if (n.endsWith(".tgz") || n.endsWith(".tar.gz") || n.endsWith(".tar")) return T_FASTBOOT;

        if (n.endsWith(".apk") || n.endsWith(".apks")) return T_APK;

        if (n.endsWith(".zip")) {
            // 文件名本身能区分一部分
            if (n.contains("factory") || n.contains("fastboot")) return T_FACTORY;
            if (n.contains("ota") || n.contains("update")) return T_OTA_ZIP;
            if (n.contains("init_boot") || n.contains("boot")) return T_ZIP;
            return T_ZIP;
        }
        if (n.endsWith(".bin")) return T_BIN;
        if (n.endsWith(".mtz")) return "mtz";

        if (ct.contains("zip")) return T_ZIP;
        if (ct.contains("octet-stream")) return T_BIN;
        if (ct.isEmpty() && status > 0) return T_UNKNOWN;
        return T_UNKNOWN;
    }

    public static String hintFor(String type, boolean range) {
        String r = range ? "支持断点续传与多线程" : "服务端不支持 Range，只能单线程下载";
        switch (type) {
            case T_OTA_ZIP: return "OTA 包：可解析 payload 并提取分区（" + r + "）";
            case T_PAYLOAD: return "payload.bin：可直接列分区（" + r + "）";
            case T_FASTBOOT: return "Fastboot ROM：解包后可提取 images/ 下的镜像（" + r + "）";
            case T_FACTORY: return "Factory 镜像包：解包后提取镜像（" + r + "）";
            case T_IMAGE: return "分区镜像：可保存 / 校验，不会自动刷写";
            case T_APK: return "应用安装包：" + r;
            case T_ZIP: return "ZIP 包：下载后按内部结构判定（" + r + "）";
            case T_BIN: return "二进制文件：" + r;
            case T_HTML: return "这是网页不是文件直链，需要找到真实的下载地址";
            default: return "无法识别文件类型";
        }
    }

    public static String nameFromUrl(String url) {
        try {
            String path = new URL(url).getPath();
            if (path == null) return "";
            int slash = path.lastIndexOf('/');
            String n = slash >= 0 ? path.substring(slash + 1) : path;
            return URLDecoder.decode(n, "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    public static String nameFromDisposition(String cd) {
        if (cd == null) return "";
        int i = cd.toLowerCase(Locale.US).indexOf("filename=");
        if (i < 0) return "";
        String s = cd.substring(i + 9).trim();
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) s = s.substring(1, s.length() - 1);
        return s;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
