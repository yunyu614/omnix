package com.dsh.modrepo;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * WebDAV 远程备份。
 *
 * 只做三件事：上传、列目录、下载。用 HttpURLConnection + Basic Auth，
 * 不引第三方库，保持 APK 体积。
 *
 * 注意：App 的网络走系统代理（NetProxy 等），访问局域网 WebDAV 时
 * 需要把 Omnix 加入代理绕过名单，否则请求会被代理吞掉。
 */
class Remote {

    static final String PREF = "omnix_remote";

    static android.content.SharedPreferences prefs() {
        try {
            android.app.Activity a = MainActivity.self;
            if (a == null) return null;
            return a.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE);
        } catch (Exception e) { return null; }
    }

    static String url()      { android.content.SharedPreferences p = prefs(); return p == null ? "" : p.getString("url", ""); }
    static String user()     { android.content.SharedPreferences p = prefs(); return p == null ? "" : p.getString("user", ""); }
    static String pass()     { android.content.SharedPreferences p = prefs(); return p == null ? "" : p.getString("pass", ""); }
    static String subdir()   { android.content.SharedPreferences p = prefs(); return p == null ? "" : p.getString("dir", "omnix"); }

    static void save(String u, String usr, String pw, String dir) {
        android.content.SharedPreferences p = prefs();
        if (p == null) return;
        p.edit().putString("url", u).putString("user", usr).putString("pass", pw).putString("dir", dir).apply();
    }

    private static HttpURLConnection open(String fullUrl, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(fullUrl).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        String u = user(), p = pass();
        if (!u.isEmpty()) {
            String token = android.util.Base64.encodeToString(
                    (u + ":" + p).getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
            c.setRequestProperty("Authorization", "Basic " + token);
        }
        return c;
    }

    private static String base() {
        String u = url().trim();
        if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        String d = subdir().trim();
        if (!d.isEmpty()) u = u + "/" + (d.startsWith("/") ? d.substring(1) : d);
        return u;
    }

    /** 测试连接：对目录做一次 PROPFIND，207 或 200 视为可达 */
    static String ping() {
        if (url().isEmpty()) return Res.err(Res.INVALID, "还没填 WebDAV 地址");
        try {
            String b = base();
            HttpURLConnection c = open(b + "/", "PROPFIND");
            c.setRequestProperty("Depth", "0");
            int code = c.getResponseCode();
            drain(c);
            if (code == 207 || code == 200) return Res.ok("连接成功（HTTP " + code + "）\n" + b);
            if (code == 404) return Res.err(Res.NOT_FOUND, "目录不存在，可先点「创建目录」");
            if (code == 401 || code == 403) return Res.err(Res.NO_PERM, "认证失败（HTTP " + code + "）");
            return Res.err(Res.UNSUPPORTED, "服务器返回 HTTP " + code);
        } catch (Exception e) {
            return Res.err(Res.TIMEOUT, "连不上：" + e.getClass().getSimpleName()
                    + "\n如果是局域网地址，把 Omnix 加入代理绕过名单再试", String.valueOf(e.getMessage()));
        }
    }

    /** 创建备份目录（MKCOL） */
    static String mkdir() {
        try {
            String b = base();
            // 逐级创建：a/b/c
            String root = url().trim();
            if (root.endsWith("/")) root = root.substring(0, root.length() - 1);
            String d = subdir().trim();
            if (d.isEmpty()) return Res.err(Res.INVALID, "没有设置子目录名");
            StringBuilder cur = new StringBuilder(root);
            for (String part : d.split("/")) {
                if (part.isEmpty()) continue;
                cur.append('/').append(part);
                HttpURLConnection c = open(cur.toString(), "MKCOL");
                int code = c.getResponseCode();
                drain(c);
                if (code != 201 && code != 405 && code != 301)   // 201 新建，405 已存在
                    return Res.err(Res.UNSUPPORTED, "创建 " + cur + " 失败（HTTP " + code + "）");
            }
            return Res.ok("目录已就绪：" + base());
        } catch (Exception e) {
            return Res.err(Res.TIMEOUT, "创建失败：" + e.getMessage());
        }
    }

    /** 上传一个本地文件到 WebDAV */
    static String upload(String localPath) {
        if (localPath == null || !new File(localPath).exists()) return Res.err(Res.NOT_FOUND, "本地文件不存在");
        if (url().isEmpty()) return Res.err(Res.INVALID, "还没配置 WebDAV");
        String name = new File(localPath).getName();
        try {
            String target = base() + "/" + name;
            HttpURLConnection c = open(target, "PUT");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/octet-stream");
            c.setFixedLengthStreamingMode((int) new File(localPath).length());
            InputStream in = new FileInputStream(localPath);
            OutputStream out = c.getOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close(); in.close();
            int code = c.getResponseCode();
            drain(c);
            if (code == 200 || code == 201 || code == 204)
                return Res.ok("已上传 " + name + "（HTTP " + code + "）\n" + target);
            return Res.err(code == 401 ? Res.NO_PERM : Res.UNSUPPORTED, "上传失败 HTTP " + code);
        } catch (Exception e) {
            return Res.err(Res.TIMEOUT, "上传失败：" + e.getMessage());
        }
    }

    /** 列出远程目录里的备份文件 */
    static String list() {
        org.json.JSONArray arr = new org.json.JSONArray();
        if (url().isEmpty()) return arr.toString();
        try {
            HttpURLConnection c = open(base() + "/", "PROPFIND");
            c.setRequestProperty("Depth", "1");
            int code = c.getResponseCode();
            String body = readAll(c);
            c.disconnect();
            if (code != 207 && code != 200) return arr.toString();
            // 极简解析：抓 <D:href> 或 <href>
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("<[^>]*href[^>]*>([^<]+)</[^>]*href>", java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(body);
            while (m.find()) {
                String href = m.group(1).trim();
                String name = href.endsWith("/") ? "" : href.substring(href.lastIndexOf('/') + 1);
                if (name.isEmpty()) continue;
                try { arr.put(new org.json.JSONObject().put("name", name).put("path", href)); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return arr.toString();
    }

    /** 从 WebDAV 下载到本地 */
    static String download(String name, String destDir) {
        if (name == null || name.contains("/") || name.contains("..")) return Res.err(Res.INVALID, "文件名非法");
        try {
            HttpURLConnection c = open(base() + "/" + name, "GET");
            int code = c.getResponseCode();
            if (code != 200) { drain(c); return Res.err(Res.NOT_FOUND, "下载失败 HTTP " + code); }
            new File(destDir).mkdirs();
            File out = new File(destDir, name);
            InputStream in = c.getInputStream();
            FileOutputStream fo = new FileOutputStream(out);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            fo.close(); in.close(); c.disconnect();
            return Res.ok("已下载 " + name + "\n" + out.getAbsolutePath());
        } catch (Exception e) {
            return Res.err(Res.TIMEOUT, "下载失败：" + e.getMessage());
        }
    }

    /** 把本地最近的备份批量上传 */
    static String uploadAll() {
        File dir = new File(AppData.DIR);
        File[] fs = dir.listFiles();
        if (fs == null) return Res.err(Res.NOT_FOUND, "本地还没有备份");
        List<String> done = new ArrayList<String>();
        int fail = 0;
        for (File f : fs) {
            if (!f.getName().endsWith(".tar.gz")) continue;
            String r = upload(f.getAbsolutePath());
            if (r.startsWith("ok")) done.add(f.getName()); else fail++;
            if (done.size() >= 50) break;
        }
        if (done.isEmpty()) return Res.err(Res.UNSUPPORTED, "全部上传失败（" + fail + " 个）");
        return Res.ok("已上传 " + done.size() + " 个" + (fail > 0 ? "，失败 " + fail + " 个" : ""));
    }

    private static void drain(HttpURLConnection c) {
        try {
            InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) { byte[] b = new byte[8192]; while (in.read(b) > 0) {} in.close(); }
        } catch (Exception ignored) {}
    }

    private static String readAll(HttpURLConnection c) throws Exception {
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
