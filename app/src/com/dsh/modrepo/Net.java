package com.dsh.modrepo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网络层：统一 UA（过 Cloudflare）、超时、下载进度，以及「最新版本」解析。
 *
 * 版本解析刻意避开 api.github.com：未认证只有 60 次/小时，用完就整片列表加载失败。
 * 这里先用 releases/latest 的跳转拿到 tag，再取 expanded_assets 页面里的资产链接，
 * 两条都是普通网页请求，没有速率限制；API 只作为最后的兜底。
 */
final class Net {

    private static final String UA = "Mozilla/5.0 (Linux; Android 14; M2101K9C) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int MAX_BODY = 6 * 1024 * 1024;

    private Net() {}

    public interface Progress { void on(long done, long total); }

    /* ---------------- 基本请求 ---------------- */

    /** 返回 "code\u0001body" */
    static String get(String url) {
        HttpURLConnection c = null;
        try {
            c = open(url, "GET");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : slurp(in, MAX_BODY);
            return code + "\u0001" + body;
        } catch (Exception e) {
            return "0\u0001" + e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** POST，返回 "code\u0001body" */
    static String post(String url, String body, String ctype) {
        HttpURLConnection c = null;
        try {
            c = open(url, "POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", ctype == null ? "application/json" : ctype);
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.close();
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String resp = in == null ? "" : slurp(in, 2 * 1024 * 1024);
            return code + "\u0001" + resp;
        } catch (Exception e) {
            return "0\u0001" + e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** 下载到本地，返回 "ok\u0001path\u0001size" 或 "fail\u0001原因" */
    static String download(String url, File dest, Progress cb) {
        HttpURLConnection c = null;
        try {
            File parent = dest.getParentFile();
            if (parent != null) parent.mkdirs();
            c = open(url, "GET");
            int code = c.getResponseCode();
            if (code >= 400) return "fail\u0001HTTP " + code;
            long total = c.getContentLength();
            InputStream in = c.getInputStream();
            FileOutputStream out = new FileOutputStream(dest);
            byte[] buf = new byte[65536];
            long done = 0, last = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (cb != null && (done - last > 262144 || (total > 0 && done >= total))) {
                    last = done;
                    cb.on(done, total);
                }
            }
            out.close();
            in.close();
            return "ok\u0001" + dest.getAbsolutePath() + "\u0001" + done;
        } catch (Exception e) {
            return "fail\u0001" + e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /* ---------------- 最新版本解析 ---------------- */

    static final class Release {
        String tag = "";
        String version = "";
        String url = "";
        String file = "";
        long size = 0;
    }

    /**
     * 解析仓库最新发布的安装包。
     * 顺序：expanded_assets 页面（无速率限制）→ GitHub API（兜底）。
     */
    static Release latestRelease(String repo) {
        Release r = new Release();
        try {
            String tag = latestTag(repo);
            if (!tag.isEmpty()) {
                r.tag = tag;
                r.version = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
                if (fromAssetsPage(repo, tag, r)) return r;
            }
        } catch (Exception ignored) {}
        return fromApi(repo, r);
    }

    /** releases/latest 的跳转地址里带 tag，不需要 API */
    private static String latestTag(String repo) throws Exception {
        HttpURLConnection c = null;
        String cur = "https://github.com/" + repo + "/releases/latest";
        try {
            for (int hop = 0; hop < 5; hop++) {
                c = open(cur, "GET");
                c.setInstanceFollowRedirects(false);
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                c.disconnect();
                c = null;
                if (code >= 300 && code < 400 && loc != null) {
                    if (loc.contains("/releases/tag/")) {
                        String tag = loc.substring(loc.indexOf("/releases/tag/") + 14);
                        int q = tag.indexOf('?');
                        if (q > 0) tag = tag.substring(0, q);
                        return tag.trim();
                    }
                    cur = loc.startsWith("http") ? loc : "https://github.com" + loc;
                    continue;
                }
                break;
            }
        } finally {
            if (c != null) c.disconnect();
        }
        return "";
    }

    private static final Pattern ASSET = Pattern.compile(
            "href=\"(/[^\"]+/releases/download/[^\"]+?)\"", Pattern.CASE_INSENSITIVE);

    private static boolean fromAssetsPage(String repo, String tag, Release r) {
        String url = "https://github.com/" + repo + "/releases/expanded_assets/" + tag;
        String res = get(url);
        int sep = res.indexOf('\u0001');
        if (sep <= 0) return false;
        int code;
        try { code = Integer.parseInt(res.substring(0, sep)); } catch (Exception e) { return false; }
        if (code != 200) return false;
        String html = res.substring(sep + 1);

        String apk = null, apkDebug = null, zip = null;
        Matcher m = ASSET.matcher(html);
        while (m.find()) {
            String href = m.group(1);
            String name = href.substring(href.lastIndexOf('/') + 1);
            String low = name.toLowerCase();
            if (low.endsWith(".apk")) {
                if (low.contains("debug")) apkDebug = href;
                else if (apk == null) apk = href;
            } else if (low.endsWith(".zip") && zip == null) {
                zip = href;
            }
        }
        String pick = apk != null ? apk : apkDebug != null ? apkDebug : zip;
        if (pick == null) return false;
        r.url = pick.startsWith("http") ? pick : "https://github.com" + pick;
        r.file = pick.substring(pick.lastIndexOf('/') + 1);
        return true;
    }

    private static Release fromApi(String repo, Release r) {
        String res = get("https://api.github.com/repos/" + repo + "/releases/latest");
        int sep = res.indexOf('\u0001');
        if (sep <= 0) return r;
        try {
            org.json.JSONObject j = new org.json.JSONObject(res.substring(sep + 1));
            if (j.has("message")) return r;
            String tag = j.optString("tag_name", "");
            r.tag = tag;
            r.version = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
            org.json.JSONArray assets = j.optJSONArray("assets");
            org.json.JSONObject pick = null;
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    org.json.JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String n = a.optString("name", "").toLowerCase();
                    if (n.endsWith(".apk") && !n.contains("debug")) { pick = a; break; }
                }
                if (pick == null) for (int i = 0; i < assets.length(); i++) {
                    org.json.JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String n = a.optString("name", "").toLowerCase();
                    if (n.endsWith(".apk") || n.endsWith(".zip")) { pick = a; break; }
                }
            }
            if (pick != null) {
                r.url = pick.optString("browser_download_url", "");
                r.file = pick.optString("name", "");
                r.size = pick.optLong("size", 0);
            }
        } catch (Exception ignored) {}
        return r;
    }

    /* ---------------- 内部 ---------------- */

    private static HttpURLConnection open(String url, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(12000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "*/*");
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        c.setInstanceFollowRedirects(true);
        return c;
    }

    private static String slurp(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) {
            bo.write(b, 0, n);
            if (bo.size() > limit) break;
        }
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
