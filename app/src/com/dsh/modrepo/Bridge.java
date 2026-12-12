package com.dsh.modrepo;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * JS ↔ 原生 的唯一入口。
 *
 * 每个方法都只做三件事：参数校验、切线程、把结果按事件推回前端。
 * 事件名与 {@link #CONTRACT} 一一对应，前端启动时自检，漏接会在 logcat 里报 CONTRACT-MISS。
 */
final class Bridge {

    /** 系统信息类事件（sys 事件里的 id） */
    static final String[] SYS_IDS = {
        "detail", "apps", "battery", "parts", "modules", "slot", "fontest", "lspbundle",
        "spoofprops", "versions"
    };

    /** 主动推送的事件通道 */
    static final String[] CHANNELS = {
        "env", "http", "dl", "dlp", "sys", "installed", "frozen",
        "opdone", "batchdone", "toast", "config",
        "ilog", "idone"        // 刷模块时的实时输出与结束
    };

    private static final String DL_DIR = "/storage/emulated/0/Download/ModRepo";
    private static final int BODY_CAP = 32;

    private final MainActivity host;
    private final Context ctx;
    /** 请求体暂存：正文不进 JS 字符串，前端用 body(id) 同步取，避免超长串 */
    private final Map<String, String> bodies = new LinkedHashMap<String, String>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > BODY_CAP;
        }
    };

    Bridge(MainActivity host) {
        this.host = host;
        this.ctx = host.getApplicationContext();
    }

    /* ================= 基础 ================= */

    @JavascriptInterface public void env() {
        host.bg(new Runnable() { public void run() { host.emit("env", Env.snapshot(host)); } });
    }

    @JavascriptInterface public String contract() {
        try {
            JSONObject o = new JSONObject();
            o.put("sys", new JSONArray(java.util.Arrays.asList(SYS_IDS)));
            o.put("channels", new JSONArray(java.util.Arrays.asList(CHANNELS)));
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface public void cfgSet(String k, String v) { Cfg.set(ctx, k, v); }

    @JavascriptInterface public String cfgGet(String k, String d) { return Cfg.get(ctx, k, d); }

    @JavascriptInterface public String version() {
        try { return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName; }
        catch (Exception e) { return ""; }
    }

    @JavascriptInterface public String systemDark() {
        try {
            int ui = android.content.res.Resources.getSystem().getConfiguration().uiMode;
            return (ui & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES ? "1" : "0";
        } catch (Exception e) { return "0"; }
    }

    @JavascriptInterface public void log(String m) { android.util.Log.i("Omnix", String.valueOf(m)); }

    @JavascriptInterface public void toast(String m) { host.emit("toast", m); }

    @JavascriptInterface public void copyText(final String t) {
        host.ui(new Runnable() { public void run() {
            try {
                android.content.ClipboardManager cm =
                        (android.content.ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Omnix", t));
            } catch (Exception ignored) {}
        }});
    }

    @JavascriptInterface public void openUrl(final String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        host.ui(new Runnable() { public void run() {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                host.startActivity(i);
            } catch (Exception ignored) {}
        }});
    }

    @JavascriptInterface public void openManager() {
        host.ui(new Runnable() { public void run() {
            String[] pkgs = { "me.weishu.kernelsu", "com.rifsxd.ksunext", "com.sukisu.ultra",
                    "com.sukisu.sukisu", "com.resukisu.resukisu", "com.zhuo.mksu",
                    "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk",
                    "me.bmax.apatch", "com.blink.apatch", "org.lsposed.manager" };
            for (String p : pkgs) {
                try {
                    Intent i = host.getPackageManager().getLaunchIntentForPackage(p);
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        host.startActivity(i);
                        return;
                    }
                } catch (Exception ignored) {}
            }
            host.emit("toast", "未找到已安装的管理器");
        }});
    }

    @JavascriptInterface public void setDepth(int d) { host.depth = d; }

    @JavascriptInterface public void finishApp() { host.ui(new Runnable() { public void run() { host.finish(); } }); }

    @JavascriptInterface public void bars(String bgHex, boolean darkIcons) { host.applyBars(bgHex, darkIcons); }

    @JavascriptInterface public void setIcon(String theme) { host.applyIcon(theme); }

    /* ================= 网络 ================= */

    @JavascriptInterface public void fetch(final String id, final String url) {
        host.bg(new Runnable() { public void run() {
            String r = Net.get(url);
            int sep = r.indexOf('\u0001');
            String code = sep > 0 ? r.substring(0, sep) : "0";
            String body = sep > 0 ? r.substring(sep + 1) : r;
            synchronized (bodies) { bodies.put(id, body); }
            emitHttp(id, code, body);
        }});
    }

    @JavascriptInterface public void post(final String id, final String url, final String payload, final String ctype) {
        host.bg(new Runnable() { public void run() {
            String r = Net.post(url, payload, ctype);
            int sep = r.indexOf('\u0001');
            String code = sep > 0 ? r.substring(0, sep) : "0";
            String body = sep > 0 ? r.substring(sep + 1) : r;
            synchronized (bodies) { bodies.put(id, body); }
            emitHttp(id, code, body);
        }});
    }

    private void emitHttp(String id, String code, String body) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("code", Integer.parseInt(code.trim()));
            o.put("len", body.length());
            host.emit("http", o.toString());
        } catch (Exception ignored) {}
    }

    /**
     * 解析仓库最新发布（原生侧走网页跳转 + expanded_assets，不消耗 GitHub API 配额）。
     * 结果按 http 事件的形状回推，前端复用同一套 Promise 逻辑。
     */
    @JavascriptInterface public void release(final String id, final String repo) {
        host.bg(new Runnable() { public void run() {
            Net.Release r = Net.latestRelease(repo);
            try {
                JSONObject o = new JSONObject();
                o.put("tag", r.tag);
                o.put("version", r.version);
                o.put("url", r.url);
                o.put("file", r.file);
                o.put("size", r.size);
                String json = o.toString();
                synchronized (bodies) { bodies.put(id, json); }
                emitHttp(id, r.url.isEmpty() ? "404" : "200", json);
            } catch (Exception e) {
                emitHttp(id, "500", "{}");
            }
        }});
    }

    @JavascriptInterface public String body(String id) {
        synchronized (bodies) {
            String b = bodies.remove(id);
            return b == null ? "" : b;
        }
    }

    /** 下载到 Download/ModRepo/name，进度推 dlp */
    /** 统一多线程下载引擎（懒加载） */
    private com.dsh.modrepo.download.DownloadEngine dlEngine;

    private synchronized com.dsh.modrepo.download.DownloadEngine engine() {
        if (dlEngine == null) {
            dlEngine = new com.dsh.modrepo.download.DownloadEngine(
                    new File(host.getFilesDir(), "dl"),
                    new com.dsh.modrepo.download.DownloadEngine.Listener() {
                        public void onProgress(com.dsh.modrepo.download.DownloadTask t) {
                            try {
                                JSONObject o = new JSONObject();
                                o.put("id", t.id);
                                o.put("done", t.downloadedBytes);
                                o.put("total", t.totalBytes);
                                o.put("speed", t.speedBytesPerSec);
                                o.put("threads", t.threadCount);
                                host.emit("dlp", o.toString());
                            } catch (Exception ignored) {}
                        }
                        public void onState(com.dsh.modrepo.download.DownloadTask t) {
                            try {
                                JSONObject o = t.toJson();
                                host.emit("dlt", o.toString());
                            } catch (Exception ignored) {}
                        }
                    });
        }
        return dlEngine;
    }

    /**
     * 下载文件 —— 走统一多线程引擎，不再用 Net.download。
     *
     * 返回 taskId（同步），进度通过 dlp 事件推送，状态通过 dlt 事件推送。
     */
    @JavascriptInterface public String fetchFile(final String id, final String url, final String name) {
        return fetchFile(id, url, name, "manual");
    }

    /**
     * 提交下载任务。
     *
     * @param source 来源标识（repo/tools/rom/manual），只用于统计和 UI 分组，
     *               不决定任何后续动作。类型由 Artifact 判定。
     */
    @JavascriptInterface public String fetchFile(final String id, final String url, final String name, final String source) {
        if (name == null || name.trim().isEmpty() || name.contains("/") || name.contains("..")) {
            emitDl(id, false, "文件名非法", "", 0);
            return "";
        }
        File dir = new File(DL_DIR);
        dir.mkdirs();
        File dest = new File(dir, name);
        com.dsh.modrepo.download.DownloadTask t = engine().enqueue(url, dest, name,
                source == null || source.isEmpty() ? "manual" : source);
        engine().start(t.id);
        emitDl(id, true, "", dest.getAbsolutePath(), 0);
        return t.id;
    }

    /** 对已存在的本地文件做类型识别（不下载、不安装） */
    @JavascriptInterface public String artifactOf(String path) {
        try {
            File f = new File(path);
            com.dsh.modrepo.download.Artifact a =
                    com.dsh.modrepo.download.Artifact.inspect(f, f.getName(), "");
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("type", a.type);
            o.put("postAction", a.postAction);
            o.put("detail", a.detail);
            o.put("certain", a.certain);
            o.put("hint", com.dsh.modrepo.download.Artifact.actionHint(a.type));
            return o.toString();
        } catch (Throwable e) {
            return "{\"type\":\"generic\",\"postAction\":\"none\",\"detail\":\"识别失败\",\"certain\":false,\"hint\":\"仅保存\"}";
        }
    }

    /** 下载任务列表（全部） */
    @JavascriptInterface public String downloadList() {
        org.json.JSONArray arr = new org.json.JSONArray();
        for (com.dsh.modrepo.download.DownloadTask t : engine().getAll()) {
            arr.put(t.toJson());
        }
        return arr.toString();
    }

    @JavascriptInterface public void downloadPause(String taskId) { engine().pause(taskId); }
    @JavascriptInterface public void downloadResume(String taskId) { engine().resume(taskId); }
    @JavascriptInterface public void downloadCancel(String taskId) { engine().cancel(taskId); }
    @JavascriptInterface public void downloadThreads(int n) { engine().setThreads(n); }

    private void emitDl(String id, boolean ok, String err, String path, long size) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("ok", ok);
            if (ok) { o.put("path", path); o.put("size", size); }
            else o.put("err", err);
            host.emit("dl", o.toString());
        } catch (Exception ignored) {}
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; }
    }

    /* ================= 本地文件 / 应用 ================= */

    @JavascriptInterface public String installed() {
        JSONObject o = new JSONObject();
        String[] pkgs = { "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "me.weishu.kernelsu",
                "com.rifsxd.ksunext", "com.sukisu.ultra", "com.blink.apatch", "org.lsposed.manager",
                "moe.shizuku.privileged.api", "com.termux", "bin.mt.plus", "com.byyoung.setting",
                "com.omarea.vtools" };
        for (String p : pkgs) {
            try { o.put(p, host.getPackageManager().getPackageInfo(p, 0).versionName); }
            catch (Exception ignored) {}
        }
        return o.toString();
    }

    @JavascriptInterface public String localFiles() {
        JSONArray arr = new JSONArray();
        File[] fs = new File(DL_DIR).listFiles();
        if (fs != null) for (File f : fs) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase();
            if (!n.endsWith(".apk") && !n.endsWith(".zip")) continue;
            try {
                arr.put(new JSONObject().put("name", f.getName())
                        .put("size", f.length()).put("mtime", f.lastModified()));
            } catch (Exception ignored) {}
        }
        return arr.toString();
    }

    @JavascriptInterface public String pkgVer(String pkg) {
        try { return host.getPackageManager().getPackageInfo(pkg, 0).versionName; }
        catch (Exception e) { return ""; }
    }

    @JavascriptInterface public String pkgIcons(String csv) {
        return SysInfo.icons(host, csv == null ? "" : csv);
    }

    @JavascriptInterface public boolean exists(String path) {
        try { return new File(path).exists(); } catch (Exception e) { return false; }
    }

    @JavascriptInterface public long fileSize(String path) {
        try { return new File(path).length(); } catch (Exception e) { return 0; }
    }

    @JavascriptInterface public boolean deletePath(String path) {
        return delete(new File(path == null ? "" : path));
    }

    private boolean delete(File f) {
        try {
            if (!f.exists()) return true;
            if (f.isDirectory()) {
                File[] kids = f.listFiles();
                if (kids != null) for (File k : kids) delete(k);
            }
            return f.delete();
        } catch (Exception e) { return false; }
    }

    /* ================= 系统信息 ================= */

    @JavascriptInterface public void detail() {
        host.bg(new Runnable() { public void run() { pushSys("detail", SysInfo.detail(host)); } });
    }

    @JavascriptInterface public void apps() {
        host.bg(new Runnable() { public void run() {
            pushSys("apps", SysInfo.apps(host, true).toString());
        }});
    }

    @JavascriptInterface public void battery() {
        host.bg(new Runnable() { public void run() { pushSys("battery", SysInfo.battery(host)); } });
    }

    @JavascriptInterface public void parts() {
        host.bg(new Runnable() { public void run() { pushSys("parts", SysInfo.partitions().toString()); } });
    }

    @JavascriptInterface public void slot() {
        host.bg(new Runnable() { public void run() { pushSys("slot", SysInfo.slotInfo()); } });
    }

    /** Root 模块 + Xposed 模块合并推送 */
    /** 已装模块版本表，前端用来跟仓库索引比出「可更新」 */
    @JavascriptInterface public void installedVersions() {
        host.bg(new Runnable() { public void run() {
            pushSys("versions", Modules.installedVersions().toString());
        }});
    }

    @JavascriptInterface public void modules() {
        host.bg(new Runnable() { public void run() {
            JSONArray all = Modules.rootList();
            JSONArray xp = Modules.xposedList(host, false);
            for (int i = 0; i < xp.length(); i++) all.put(xp.optJSONObject(i));
            pushSys("modules", all.toString());
            // 顺带刷新版本表，模块页的「可更新」跟着一起更新
            pushSys("versions", Modules.installedVersions().toString());
        }});
    }

    private void pushSys(String id, String data) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("data", data.trim().startsWith("[") ? new JSONArray(data) : new JSONObject(data));
            host.emit("sys", o.toString());
        } catch (Exception e) {
            android.util.Log.w("Omnix", "pushSys " + id + " 失败: " + e.getMessage());
        }
    }

    /* ================= 模块操作 ================= */

    @JavascriptInterface public void setModuleEnabled(final String id, final boolean on) {
        host.bg(new Runnable() { public void run() {
            String r = Modules.setEnabled(host, id, on);
            JSONObject o = res(r);
            put(o, "kind", "toggle");
            put(o, "id", id);
            put(o, "enabled", on);
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void moduleAction(final String id) {
        host.bg(new Runnable() { public void run() {
            String r = Modules.action(host, id);
            JSONObject o = res(r);
            put(o, "kind", "action");
            put(o, "id", id);
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void uninstallModule(final String id, final String kind) {
        host.bg(new Runnable() { public void run() {
            String r = Modules.uninstall(host, id, kind);
            JSONObject o = res(r);
            put(o, "kind", "uninstall");
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void batchModules(final String csv, final boolean on) {
        host.bg(new Runnable() { public void run() {
            String r = Modules.batch(host, csv, on);
            JSONObject o = res(r);
            host.emit("batchdone", o.toString());
        }});
    }

    /** 刷模块：实时把安装脚本输出推给前端，支持音量键交互与取消 */
    @JavascriptInterface public void installZip(final String path) {
        startInstall(path);
    }

    /** 从文件管理器选一个 zip 直接刷 */
    @JavascriptInterface public void pickZip() {
        host.pickZip();
    }

    @JavascriptInterface public void pickFont() {
        host.pickFont();
    }

    /** 模拟音量键：24 = 音量上，25 = 音量下（安装脚本用 getevent 读） */
    @JavascriptInterface public void keyEvent(final int code) {
        if (code != 24 && code != 25) return;
        host.bg(new Runnable() { public void run() {
            Shell.su("input keyevent " + code, 8000);
        }});
    }

    @JavascriptInterface public void cancelInstall() { Shell.cancelActive(); }

    /** 安装主体：下载完成后和本地选包共用 */
    void startInstall(final String path) {
        if (path == null || path.isEmpty()) {
            emitDone(false, "文件路径为空", "", Res.INVALID);
            return;
        }
        host.bg(new Runnable() { public void run() {
            final LineBatcher batcher = new LineBatcher();
            String r;
            try {
                r = Modules.install(host, path, new Shell.Sink() {
                    public void line(String s) { batcher.add(s); }
                });
            } finally {
                batcher.flush();
            }
            String[] p = (r == null ? "" : r).split("\u0001", -1);
            boolean ok = "ok".equals(p[0]);
            String msg = p.length > 1 ? p[1] : "";
            String code = p.length > 3 ? p[3] : "";

            // 先结束安装态（关掉日志面板），再刷模块列表
            emitDone(ok, msg, code, path);
            try {
                JSONObject o = new JSONObject();
                o.put("kind", "zip");
                o.put("path", path);
                o.put("backend", Root.label(host));
                o.put("ok", ok);
                o.put("msg", msg);
                host.emit("installed", o.toString());
            } catch (Exception ignored) {}
        }});
    }

    private void emitDone(boolean ok, String msg, String code, String path) {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", ok);
            o.put("msg", msg);
            o.put("code", code);
            o.put("path", path);
            host.emit("idone", o.toString());
        } catch (Exception ignored) {}
    }

    /** 把安装输出按 120ms 合并成一条事件，避免几百行日志刷爆 JS */
    private final class LineBatcher {
        private final StringBuilder sb = new StringBuilder();
        private long last = 0;

        synchronized void add(String line) {
            sb.append(line).append('\n');
            long now = System.currentTimeMillis();
            if (now - last >= 120 || sb.length() > 8192) flush();
        }

        synchronized void flush() {
            if (sb.length() == 0) return;
            String text = sb.toString();
            sb.setLength(0);
            last = System.currentTimeMillis();
            try {
                JSONObject o = new JSONObject();
                o.put("text", text);
                host.emit("ilog", o.toString());
            } catch (Exception ignored) {}
        }
    }

    /**
     * 安装 APK —— 默认走图形安装器，不再用 Root 静默安装。
     *
     * 顺序：图形安装器 → PackageInstaller Session → 失败返回原因。
     * Root 静默安装单独暴露为 installApkRoot()，需要用户显式选择。
     */
    @JavascriptInterface public void installApk(final String path) {
        final File f = path == null ? null : new File(path);
        if (f == null || !f.isFile()) {
            emitInstalled(path, false, "文件不存在");
            return;
        }
        if (!f.getName().toLowerCase().endsWith(".apk")) {
            emitInstalled(path, false, "不是 APK 文件");
            return;
        }
        host.runOnUiThread(new Runnable() { public void run() {
            String err = com.dsh.modrepo.installer.ApkInstaller.openGraphic(host, f);
            if (err == null) {
                // 已弹安装器，结果由系统负责，这里只回报「已发起」
                emitInstalled(path, true, "已打开系统安装器");
                return;
            }
            // 图形安装器不可用，降级到 PackageInstaller
            com.dsh.modrepo.installer.ApkInstaller.installViaSession(host, f,
                    new com.dsh.modrepo.installer.ApkInstaller.Result() {
                        public void on(boolean ok, String msg) {
                            emitInstalled(path, ok, msg);
                        }
                    });
        }});
    }

    /** Root 静默安装（高级备选，需用户显式选择） */
    @JavascriptInterface public void installApkRoot(final String path) {
        if (path == null || !new File(path).isFile()) {
            emitInstalled(path, false, "文件不存在");
            return;
        }
        host.bg(new Runnable() { public void run() {
            String pkg = com.dsh.modrepo.installer.InstallVerifier.packageNameOf(host, new File(path));
            Shell.Run r = Shell.su("pm install -r " + Shell.q(path) + " 2>&1", 180000);
            if (!r.has("success")) {
                emitInstalled(path, false, "pm install 失败: " + r.out);
                return;
            }
            // shell 说 success 不算，得能查到包
            String v = com.dsh.modrepo.installer.InstallVerifier.verifyApk(host, pkg);
            emitInstalled(path, v == null, v == null ? "已安装 " + pkg : v);
        }});
    }

    /** 文件类型（apk/module/mtz/zip/other），给 UI 决定按钮文案 */
    @JavascriptInterface public String fileKind(String path) {
        if (path == null) return "other";
        return com.dsh.modrepo.installer.InstallerResolver.kind(new File(path));
    }

    /** 按类型分流：APK 走安装器，模块走 Root 安装，MTZ 走主题导入，其他走打开 */
    @JavascriptInterface public void openFile(final String path) {
        final File f = path == null ? null : new File(path);
        if (f == null || !f.isFile()) {
            emitInstalled(path, false, "文件不存在");
            return;
        }
        final String k = com.dsh.modrepo.installer.InstallerResolver.kind(f);
        if (com.dsh.modrepo.installer.InstallerResolver.KIND_APK.equals(k)) {
            installApk(path);
            return;
        }
        if (com.dsh.modrepo.installer.InstallerResolver.KIND_MODULE.equals(k)) {
            installZip(path);
            return;
        }
        host.runOnUiThread(new Runnable() { public void run() {
            String err = com.dsh.modrepo.installer.InstallerResolver.KIND_MTZ.equals(k)
                    ? com.dsh.modrepo.installer.InstallerResolver.importMtz(host, f)
                    : com.dsh.modrepo.installer.InstallerResolver.openWith(host, f);
            if (err != null) emitInstalled(path, false, err);
        }});
    }

    private void emitInstalled(String path, boolean ok, String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("kind", "apk");
            o.put("path", path);
            o.put("ok", ok);
            o.put("msg", msg);
            host.emit("installed", o.toString());
        } catch (Exception ignored) {}
    }

    /* ================= 冻结 ================= */

    @JavascriptInterface public void freezePkg(final String pkg, final boolean disable) {
        host.bg(new Runnable() { public void run() {
            String r = Rom.freeze(host, pkg, disable);
            JSONObject o = res(r);
            put(o, "pkg", pkg);
            put(o, "disable", disable);
            host.emit("frozen", o.toString());
            SysInfo.invalidateApps();
        }});
    }

    @JavascriptInterface public void freezeMany(final String csv, final boolean disable) {
        host.bg(new Runnable() { public void run() {
            String[] pkgs = (csv == null ? "" : csv).split(",");
            String r = Rom.freezeMany(host, pkgs, disable);
            JSONObject o = res(r);
            put(o, "batch", true);
            put(o, "disable", disable);
            put(o, "count", pkgs.length);
            host.emit("frozen", o.toString());
            SysInfo.invalidateApps();
        }});
    }

    /* ================= 分区 / 字库 ================= */

    @JavascriptInterface public void exportPart(final String name, final String dev) {
        host.bg(new Runnable() { public void run() {
            String r = SysInfo.exportPart(name, dev);
            JSONObject o = res(r);
            put(o, "kind", "export");
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void flashPart(final String name, final String dev) {
        host.pickImage(dev);
    }

    @JavascriptInterface public void fontBackup(final String mode) {
        host.bg(new Runnable() { public void run() {
            String r = SysInfo.fontBackup(mode == null ? "key" : mode);
            JSONObject o = res(r);
            put(o, "kind", "font");
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void fontEstimate(final String mode) {
        host.bg(new Runnable() { public void run() {
            try {
                JSONObject o = new JSONObject();
                o.put("id", "fontest");
                o.put("mode", mode);
                o.put("data", new JSONObject(SysInfo.fontEstimate(mode == null ? "key" : mode)));
                host.emit("sys", o.toString());
            } catch (Exception ignored) {}
        }});
    }

    /* ================= 机型伪装 ================= */

    @JavascriptInterface public void spoofProps() {
        host.bg(new Runnable() { public void run() {
            try {
                JSONObject o = new JSONObject();
                o.put("id", "spoofprops");
                o.put("masked", Spoof.masked());
                o.put("data", new JSONObject(Spoof.props()));
                host.emit("sys", o.toString());
            } catch (Exception ignored) {}
        }});
    }

    @JavascriptInterface public void spoofApply(final String json) {
        host.bg(new Runnable() { public void run() {
            String r = Spoof.apply(json);
            JSONObject o = res(r);
            put(o, "kind", "spoof");
            host.emit("opdone", o.toString());
        }});
    }

    @JavascriptInterface public void spoofRestore() {
        host.bg(new Runnable() { public void run() {
            String r = Spoof.restore();
            JSONObject o = res(r);
            put(o, "kind", "spoof");
            host.emit("opdone", o.toString());
        }});
    }

    /* ================= 内置 LSPosed ================= */

    @JavascriptInterface public void lspBundle() {
        host.bg(new Runnable() { public void run() {
            try {
                File out = new File(host.getFilesDir(), "lsposed-bundle.zip");
                InputStream in = host.getAssets().open("bundle/lsposed.zip");
                FileOutputStream fo = new FileOutputStream(out);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                fo.close();
                in.close();

                JSONObject o = new JSONObject();
                o.put("id", "lspbundle");
                o.put("path", out.getAbsolutePath());
                o.put("size", out.length());
                java.util.zip.ZipFile zf = new java.util.zip.ZipFile(out);
                java.util.zip.ZipEntry en = zf.getEntry("module.prop");
                String ver = "", name = "LSPosed", vc = "";
                if (en != null) {
                    java.io.BufferedReader br = new java.io.BufferedReader(
                            new java.io.InputStreamReader(zf.getInputStream(en)));
                    String line;
                    while ((line = br.readLine()) != null) {
                        line = line.trim();
                        if (line.startsWith("version=")) ver = line.substring(8);
                        else if (line.startsWith("versionCode=")) vc = line.substring(12);
                        else if (line.startsWith("name=")) name = line.substring(5);
                    }
                    br.close();
                }
                zf.close();
                o.put("ver", ver);
                o.put("verCode", vc);
                o.put("name", name);
                host.emit("sys", o.toString());
            } catch (Exception e) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", "lspbundle");
                    o.put("error", String.valueOf(e.getMessage()));
                    host.emit("sys", o.toString());
                } catch (Exception ignored) {}
            }
        }});
    }

    /* ================= 导出 ================= */

    @JavascriptInterface public void exportApks(final String csv) {
        host.bg(new Runnable() { public void run() {
            String r = SysInfo.exportApks(host, csv == null ? "" : csv);
            JSONObject o = res(r);
            put(o, "kind", "appbackup");
            host.emit("opdone", o.toString());
        }});
    }

    /** 诊断报告：采集要跑多条 root 命令，放后台线程，结果按 opdone 回推 */
    @JavascriptInterface public void exportDiag() {
        host.bg(new Runnable() { public void run() {
            String path = "";
            try {
                File dir = new File("/storage/emulated/0/Download/Omnix");
                dir.mkdirs();
                File f = new File(dir, "omnix-diag-" + SysInfo.stamp() + ".txt");
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(SysInfo.diag(host).getBytes(StandardCharsets.UTF_8));
                fo.close();
                path = f.getAbsolutePath();
            } catch (Exception ignored) {}
            try {
                JSONObject o = new JSONObject();
                o.put("kind", "diag");
                o.put("ok", !path.isEmpty());
                o.put("path", path);
                host.emit("opdone", o.toString());
            } catch (Exception ignored) {}
        }});
    }

    /** 配置导出（主题 / 订阅 / 开关，纯 JSON，不含设备数据） */
    @JavascriptInterface public String exportConfig(String json) {
        try {
            File dir = new File("/storage/emulated/0/Download/Omnix");
            dir.mkdirs();
            File f = new File(dir, "omnix-config-" + SysInfo.stamp() + ".json");
            FileOutputStream out = new FileOutputStream(f);
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.close();
            return "ok\u0001" + f.getAbsolutePath();
        } catch (Exception e) { return "fail\u0001" + e.getMessage(); }
    }

    @JavascriptInterface public void importConfig() { host.pickConfig(); }

    /* ================= 权限 ================= */

    @JavascriptInterface public String permStatus() {
        JSONObject o = new JSONObject();
        try {
            o.put("storage", host.hasStorage());
            o.put("root", Env.hasRoot());
            o.put("su", Env.suExists());
            o.put("allFiles", hasAllFiles());
            o.put("install", canInstallPackages());
            o.put("notify", canNotify());
            o.put("battery", ignoresBattery());
            o.put("autostart", autoStartState());
            o.put("overlay", canDrawOverlays());
        } catch (Throwable ignored) {}
        return o.toString();
    }

    /* 以下状态查询都按 Android 版本降级，查不到返回 null（JS 侧显示"未知"） */

    private Object hasAllFiles() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 30) return Boolean.TRUE;   // 11 以下无限制
            return android.os.Environment.isExternalStorageManager();
        } catch (Throwable e) { return null; }
    }

    private Object canInstallPackages() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) return Boolean.TRUE;
            return ctx.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable e) { return null; }
    }

    private Object canNotify() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 24) return Boolean.TRUE;
            return androidx_like_notify();
        } catch (Throwable e) { return null; }
    }

    private boolean androidx_like_notify() {
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) ctx.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            return nm.areNotificationsEnabled();
        } catch (Throwable e) { return true; }
    }

    private Object ignoresBattery() {
        try {
            android.os.PowerManager pm =
                    (android.os.PowerManager) ctx.getSystemService(android.content.Context.POWER_SERVICE);
            if (pm == null) return null;
            return pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable e) { return null; }
    }

    /** 小米/OPPO 等自启动是私有 op，能读就读，读不到返回 null */
    private Object autoStartState() {
        try {
            Class<?> c = Class.forName("android.app.AppOpsManager");
            Object ops = ctx.getSystemService("appops");
            if (ops == null) return null;
            // OP_AUTO_START = 10008（小米）
            java.lang.reflect.Method m = c.getMethod("checkOpNoThrow", int.class, int.class, String.class);
            Object r = m.invoke(ops, 10008, android.os.Process.myUid(), ctx.getPackageName());
            if (!(r instanceof Integer)) return null;
            int v = (Integer) r;
            if (v == 0) return Boolean.TRUE;     // MODE_ALLOWED
            if (v == 1) return Boolean.FALSE;    // MODE_IGNORED
            return null;                          // 其他 = 未知
        } catch (Throwable e) { return null; }
    }

    private Object canDrawOverlays() {
        try {
            if (android.os.Build.VERSION.SDK_INT < 23) return Boolean.TRUE;
            return android.provider.Settings.canDrawOverlays(ctx);
        } catch (Throwable e) { return null; }
    }

    @JavascriptInterface public void openPerm(String kind) { host.openPermission(kind); }

    /* ================= 探测 ================= */

    @JavascriptInterface public void rootReset() {
        host.bg(new Runnable() { public void run() {
            Env.resetRoot();
            Root.reset(host);
            Rom.resetPm(host);
            Modules.invalidateXposed();
            SysInfo.invalidateApps();
            host.emit("env", Env.snapshot(host));
        }});
    }

    /** 机型 / 管理器适配总览 */
    @JavascriptInterface public String adaptReport() { return Adapt.report(host); }

    /** 手动指定冻结通道：auto / pm / cmd / window / tool */
    @JavascriptInterface public void setFreezeChannel(String ch) {
        Adapt.setOverride(host, ch);
        Rom.resetPm(host);
        host.emit("toast", "冻结方式已设为 " + Adapt.channelLabel(ch == null ? "auto" : ch));
    }

    @JavascriptInterface public String rootInfo() { return Root.report(host); }

    @JavascriptInterface public String romInfo() { return Rom.report(host).toString(); }

    /* ================= 结果打包 ================= */

    /** 把 "状态\u0001信息\u0001细节\u0001错误码" 拆进 JSON，兼容只有两段的旧返回 */
    private static JSONObject res(String raw) {
        JSONObject o = new JSONObject();
        String[] p = (raw == null ? "" : raw).split("\u0001", -1);
        try {
            o.put("ok", "ok".equals(p[0]));
            o.put("msg", p.length > 1 ? p[1] : "");
            o.put("detail", p.length > 2 ? p[2] : "");
            o.put("code", p.length > 3 ? p[3] : "");
        } catch (Exception ignored) {}
        return o;
    }

    private static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (Exception ignored) {}
    }

    /** 读取配置导入文件时用 */
    String readText(Uri uri) {
        try {
            InputStream in = host.getContentResolver().openInputStream(uri);
            if (in == null) return "";
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    /* ================= 字体 / MTZ ================= */

    /** 读字体元数据 */
    @JavascriptInterface public String inspectFont(String path) {
        if (path == null) return "{}";
        try {
            com.dsh.modrepo.font.FontInspector.Meta m =
                    com.dsh.modrepo.font.FontInspector.inspect(new File(path));
            JSONObject o = new JSONObject();
            o.put("ok", m.ok());
            o.put("error", m.error == null ? "" : m.error);
            o.put("family", m.family == null ? "" : m.family);
            o.put("subfamily", m.subfamily == null ? "" : m.subfamily);
            o.put("postScript", m.postScript == null ? "" : m.postScript);
            o.put("version", m.version == null ? "" : m.version);
            o.put("unitsPerEm", m.unitsPerEm);
            o.put("glyphs", m.glyphCount);
            o.put("cmap", m.cmapEntries);
            o.put("ascii", m.asciiCoverage);
            o.put("cjk", m.cjkCoverage);
            o.put("variable", m.variable);
            return o.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    /** 生成 MTZ 字体主题包 */
    @JavascriptInterface public String buildMtz(String fontPath, String title,
                                                String author, String desc, String outPath) {
        try {
            File out = outPath == null || outPath.length() == 0
                    ? new File(DL_DIR, (title == null ? "font" : title) + ".mtz")
                    : new File(outPath);
            com.dsh.modrepo.font.MtzBuilder.Spec sp = new com.dsh.modrepo.font.MtzBuilder.Spec();
            sp.title = title;
            sp.author = author == null ? "" : author;
            sp.designer = sp.author;
            sp.description = desc == null ? "" : desc;
            sp.font = new File(fontPath);
            com.dsh.modrepo.font.MtzBuilder.Result r =
                    com.dsh.modrepo.font.MtzBuilder.build(sp, out);
            JSONObject o = new JSONObject();
            o.put("ok", r.ok());
            o.put("error", r.error == null ? "" : r.error);
            o.put("path", r.path == null ? "" : r.path);
            if (r.ok()) {
                String v = com.dsh.modrepo.font.MtzBuilder.validate(out);
                o.put("valid", v == null);
                o.put("vError", v == null ? "" : v);
            }
            return o.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    /** 校验已有 MTZ */
    @JavascriptInterface public String validateMtz(String path) {
        try {
            String v = com.dsh.modrepo.font.MtzBuilder.validate(new File(path));
            JSONObject o = new JSONObject();
            o.put("ok", v == null);
            o.put("error", v == null ? "" : v);
            return o.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}";
        }
    }

    // ---- ROM / OTA 分区提取（只读，不刷写）----

    private com.dsh.modrepo.payload.PayloadEngine payEng;
    private volatile boolean payCancel;
    private com.dsh.modrepo.payload.PayloadEngine.CancelCheck payCheck = new com.dsh.modrepo.payload.PayloadEngine.CancelCheck() {
        public boolean isCancelled() { return payCancel; }
    };

    private com.dsh.modrepo.payload.PayloadEngine pe() {
        if (payEng == null) payEng = new com.dsh.modrepo.payload.PayloadEngine(ctx);
        return payEng;
    }

    @JavascriptInterface public void payloadPick() { host.pickOta(); }

    @JavascriptInterface public void fwPick() { host.pickFirmware(); }

    /** 解析 payload 或 OTA zip，返回分区表 JSON。 */
    @JavascriptInterface public void payloadList(final String uriStr) {
        payloadList(uriStr, "");
    }

    @JavascriptInterface public void payloadList(final String uriStr, final String reqId) {
        try {
            host.emit("pay_list_start", uriStr);
            // http(s) 直链：交给引擎自己按 Range 读远程 OTA，不落整包
            // content:// 或路径：先流式复制到 cache
            final String local;
            if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                local = uriStr;
            } else {
                local = pe().localize(android.net.Uri.parse(uriStr), ctx.getCacheDir(), null);
            }
            pe().list(local, new com.dsh.modrepo.payload.PayloadEngine.ListCb() {
                public void onList(java.util.List<com.dsh.modrepo.payload.PayloadEngine.Partition> parts,
                                   String device, String version, String err) {
                    try {
                        org.json.JSONObject o = new org.json.JSONObject();
                        o.put("ok", err == null);
                        o.put("error", err == null ? "" : err);
                        org.json.JSONArray arr = new org.json.JSONArray();
                        if (parts != null) {
                            for (com.dsh.modrepo.payload.PayloadEngine.Partition p : parts) {
                                org.json.JSONObject po = new org.json.JSONObject();
                                po.put("name", p.name);
                                po.put("size", p.size);
                                po.put("op", p.op);
                                po.put("needsOld", p.needsOld);
                                po.put("supported", p.supported);
                                arr.put(po);
                            }
                        }
                        o.put("partitions", arr);
                        o.put("device", device == null ? "" : device);
                        o.put("version", version == null ? "" : version);
                        o.put("local", local);
                        o.put("reqId", reqId == null ? "" : reqId);
                        host.emit("pay_list", o.toString());
                    } catch (Exception e) {
                        host.emit("pay_list", "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}");
                    }
                }
            });
        } catch (Exception e) {
            host.emit("pay_list", "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}");
        }
    }

    /** 提取选中分区（csv 为空表示全量，由 UI 二次确认后传入全部）。 */
    @JavascriptInterface public void payloadExtract(final String localPath, final String csv,
                                                    final String outDir, final int concurrency) {
        payloadExtract(localPath, csv, outDir, concurrency, "");
    }

    @JavascriptInterface public void payloadExtract(final String localPath, final String csv,
                                                    final String outDir, final int concurrency,
                                                    final String reqId) {
        payCancel = false;
        final java.io.File out = new java.io.File(outDir);
        final java.util.List<String> parts = new java.util.ArrayList<String>();
        if (csv != null) {
            for (String x : csv.split(",")) {
                String t = x.trim();
                if (t.length() > 0) parts.add(t);
            }
        }
        emitPayState(reqId, "queued", 0, "");
        pe().extract(localPath, parts, out, concurrency,
                new com.dsh.modrepo.payload.PayloadEngine.ProgressCb() {
                    private boolean started = false;
                    public void onProgress(String phase, int percent, String partition, String line) {
                        if (!started) { started = true; emitPayState(reqId, "running", 0, ""); }
                        host.emit("pay_progress", phase + "|" + percent + "|" + partition + "|" + reqId);
                    }
                },
                new com.dsh.modrepo.payload.PayloadEngine.ExtractCb() {
                    public void onDone(boolean ok, String dir, String err) {
                        String st = ok ? "completed" : (err != null && (err.contains("取消") || err.contains("已取消")) ? "cancelled" : "failed");
                        emitPayState(reqId, st, ok ? 100 : -1, err == null ? "" : err);
                        try {
                            org.json.JSONObject o = new org.json.JSONObject();
                            o.put("ok", ok);
                            o.put("error", err == null ? "" : err);
                            o.put("dir", dir == null ? "" : dir);
                            o.put("files", listFiles(dir));
                            o.put("reqId", reqId == null ? "" : reqId);
                            host.emit("pay_done", o.toString());
                        } catch (Exception e) {
                            host.emit("pay_done", "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}");
                        }
                    }
                }, payCheck);
    }

    /** 统一的 payload 任务状态事件（交接单 3.2） */
    private void emitPayState(String reqId, String state, int percent, String error) {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("reqId", reqId == null ? "" : reqId);
            o.put("state", state);
            o.put("percent", percent);
            o.put("error", error == null ? "" : error);
            host.emit("pay_state", o.toString());
        } catch (Throwable ignored) { }
    }

    /** 导出资产列表（文件名|大小|路径），供 UI 展示结果。 */
    private String listFiles(String dir) {
        try {
            if (dir == null) return "[]";
            java.io.File d = new java.io.File(dir);
            java.io.File[] fs = d.listFiles();
            if (fs == null) return "[]";
            org.json.JSONArray arr = new org.json.JSONArray();
            for (java.io.File f : fs) {
                if (!f.isFile()) continue;
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("name", f.getName());
                o.put("size", f.length());
                o.put("path", f.getAbsolutePath());
                String sha = null;
                try {
                    java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                    java.io.FileInputStream in = new java.io.FileInputStream(f);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
                    in.close();
                    StringBuilder sb = new StringBuilder();
                    for (byte b : md.digest()) sb.append(String.format("%02x", b));
                    sha = sb.toString();
                } catch (Throwable ignored) { }
                o.put("sha256", sha == null ? "" : sha);
                arr.put(o);
            }
            return arr.toString();
        } catch (Exception e) {
            return "[]";
        }
    }

    @JavascriptInterface public void payloadCancel() { payCancel = true; }

    /** 查询引擎是否可用（解压 + 执行探测）。 */
    @JavascriptInterface public String payloadReady() {
        try {
            boolean ok = pe().ensureBinary();
            return "{\"ok\":" + ok + "}";
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"" + e.getMessage() + "\"}";
        }
    }


    @JavascriptInterface public long cacheSize() {
        return dirSize(ctx.getCacheDir());
    }

    @JavascriptInterface public long clearCache() {
        long before = dirSize(ctx.getCacheDir());
        deleteChildren(ctx.getCacheDir());
        return before - dirSize(ctx.getCacheDir());
    }

    private static long dirSize(java.io.File d) {
        if (d == null || !d.exists()) return 0;
        if (d.isFile()) return d.length();
        java.io.File[] fs = d.listFiles();
        if (fs == null) return 0;
        long t = 0;
        for (java.io.File f : fs) t += dirSize(f);
        return t;
    }

    private static void deleteChildren(java.io.File d) {
        if (d == null || !d.exists()) return;
        java.io.File[] fs = d.listFiles();
        if (fs == null) return;
        for (java.io.File f : fs) {
            if (f.isDirectory()) deleteChildren(f);
            f.delete();
        }
    }

    // ---- 链接探测（不下载内容）----

    private final java.util.concurrent.ExecutorService probePool =
            java.util.concurrent.Executors.newFixedThreadPool(2);

    /** 探测 URL：类型、大小、Range 支持、重定向后的真实地址。异步，走事件 probe_done。 */
    @JavascriptInterface public void probeUrl(final String url, final String reqId) {
        probePool.execute(new Runnable() {
            public void run() {
                com.dsh.modrepo.download.FirmwareProbe p =
                        com.dsh.modrepo.download.FirmwareProbe.probe(url);
                try {
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("reqId", reqId == null ? "" : reqId);
                    o.put("url", url);
                    o.put("finalUrl", p.finalUrl);
                    o.put("status", p.status);
                    o.put("contentType", p.contentType);
                    o.put("length", p.length);
                    o.put("fileName", p.fileName);
                    o.put("range", p.rangeSupported);
                    o.put("type", p.type);
                    o.put("hint", p.hint);
                    o.put("error", p.error == null ? "" : p.error);
                    o.put("ok", p.error == null || p.error.isEmpty());
                    host.emit("probe_done", o.toString());
                } catch (Throwable e) {
                    host.emit("probe_done", "{\"ok\":false,\"error\":\"组装结果失败\",\"reqId\":\"" + (reqId == null ? "" : reqId) + "\"}");
                }
            }
        });
    }

    /** Root 管理器能力矩阵（每次调用都重新探测，结果带证据） */
    @JavascriptInterface public String rootCaps() {
        try {
            return RootCaps.json(host);
        } catch (Throwable e) {
            return "{\"manager\":\"探测失败\",\"unsupported\":[\"" + e.getClass().getSimpleName() + "\"]}";
        }
    }

    // ---- Fastboot / Factory 镜像提取 ----

    private final java.util.concurrent.ExecutorService fwPool =
            java.util.concurrent.Executors.newFixedThreadPool(2);

    /** 列出 Fastboot ROM（tgz/tar）或 Factory ZIP 内的镜像条目 */
    @JavascriptInterface public void fwList(final String path, final String reqId) {
        fwPool.execute(new Runnable() {
            public void run() {
                try {
                    final String local;
                    if (path.startsWith("content://")) {
                        local = pe().localize(android.net.Uri.parse(path), ctx.getCacheDir(), null);
                    } else {
                        local = path;
                    }
                    File f = new File(local);
                    java.util.List<com.dsh.modrepo.firmware.FirmwareExtractor.Item> items =
                            com.dsh.modrepo.firmware.FirmwareExtractor.list(f);
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (com.dsh.modrepo.firmware.FirmwareExtractor.Item it : items) {
                        org.json.JSONObject o = new org.json.JSONObject();
                        o.put("path", it.path);
                        o.put("size", it.size);
                        o.put("image", it.image);
                        arr.put(o);
                    }
                    org.json.JSONObject res = new org.json.JSONObject();
                    res.put("ok", true);
                    res.put("reqId", reqId == null ? "" : reqId);
                    res.put("local", local);
                    res.put("items", arr);
                    host.emit("fw_list", res.toString());
                } catch (Throwable e) {
                    host.emit("fw_list", "{\"ok\":false,\"reqId\":\"" + (reqId == null ? "" : reqId)
                            + "\",\"error\":\"" + escJson(e.getMessage()) + "\"}");
                }
            }
        });
    }

    /** 提取选中的镜像条目 */
    @JavascriptInterface public void fwExtract(final String path, final String csv,
                                               final String outDir, final String reqId) {
        fwPool.execute(new Runnable() {
            public void run() {
                try {
                    java.util.List<String> names = new java.util.ArrayList<String>();
                    if (csv != null) {
                        for (String x : csv.split(",")) {
                            String t = x.trim();
                            if (!t.isEmpty()) names.add(t);
                        }
                    }
                    final String local = path.startsWith("content://")
                            ? pe().localize(android.net.Uri.parse(path), ctx.getCacheDir(), null)
                            : path;
                    java.util.List<com.dsh.modrepo.firmware.FirmwareExtractor.Result> rs =
                            com.dsh.modrepo.firmware.FirmwareExtractor.extract(
                                    new File(local), names, new File(outDir));
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (com.dsh.modrepo.firmware.FirmwareExtractor.Result r : rs) {
                        org.json.JSONObject o = new org.json.JSONObject();
                        o.put("path", r.path);
                        o.put("file", r.file == null ? "" : r.file.getAbsolutePath());
                        o.put("bytes", r.bytes);
                        o.put("error", r.error == null ? "" : r.error);
                        arr.put(o);
                    }
                    org.json.JSONObject res = new org.json.JSONObject();
                    res.put("ok", true);
                    res.put("reqId", reqId == null ? "" : reqId);
                    res.put("results", arr);
                    host.emit("fw_done", res.toString());
                } catch (Throwable e) {
                    host.emit("fw_done", "{\"ok\":false,\"reqId\":\"" + (reqId == null ? "" : reqId)
                            + "\",\"error\":\"" + escJson(e.getMessage()) + "\"}");
                }
            }
        });
    }

    private static String escJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}
