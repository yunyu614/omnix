package com.dsh.modrepo;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * WebView 宿主：只负责窗口、返回、文件选择器、状态栏配色与事件派发。
 * 业务逻辑在 {@link Bridge}，这里保持薄。
 */
public class MainActivity extends Activity {

    private static final int REQ_FLASH = 1001;
    private static final int REQ_CONFIG = 1002;
    private static final int REQ_ZIP = 1004;
    private static final int REQ_FONT = 1005;
    private static final int REQ_OTA = 1006;
    private static final int REQ_FW = 1007;
    private static final int REQ_NOTIFY = 1008;
    private static final int REQ_STORAGE = 1003;

    static MainActivity self = null;

    private WebView web;
    private Bridge bridge;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String pendingDev = null;

    /** JS 上报的页面层级：0 = 顶层 */
    volatile int depth = 0;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        self = this;

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setTextZoom(100);
        s.setBlockNetworkImage(false);
        WebView.setWebContentsDebuggingEnabled(Cfg.flag(this, "debug"));
        web.setBackgroundColor(0xFF081720);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                android.util.Log.i("OmnixJS", m.message() + " @" + m.lineNumber());
                return true;
            }
        });

        bridge = new Bridge(this);
        web.addJavascriptInterface(bridge, "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/www/index.html");

        if (Build.VERSION.SDK_INT >= 23 && !hasStorage()) {
            requestPermissions(new String[]{
                    "android.permission.WRITE_EXTERNAL_STORAGE",
                    "android.permission.READ_EXTERNAL_STORAGE"}, REQ_STORAGE);
        }
    }

    /* ================= 线程与事件 ================= */

    void ui(Runnable r) { ui.post(r); }

    void bg(Runnable r) {
        Thread t = new Thread(r, "omnix-bg");
        t.setDaemon(true);
        t.start();
    }

    /** 推事件给前端：payload 作为字符串传入，由 JS 侧自行 JSON.parse */
    void emit(final String ev, final String payload) {
        final String js = "window.onNativeEvent&&window.onNativeEvent("
                + JSONObject.quote(ev) + "," + JSONObject.quote(payload == null ? "" : payload) + ")";
        ui(new Runnable() {
            public void run() {
                if (web != null) web.evaluateJavascript(js, null);
            }
        });
    }

    /* ================= 返回 ================= */

    @Override public void onBackPressed() {
        if (depth > 0 && web != null) {
            web.evaluateJavascript("window.__back&&window.__back()", null);
            return;
        }
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    /* ================= 文件选择 ================= */

    /** 刷入分区：先选镜像，再交给 SysInfo 做四道闸校验与写入 */
    void pickImage(String dev) {
        pendingDev = dev;
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_FLASH); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    /** 选本地 zip 直接刷模块 */
    void pickZip() {
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_ZIP); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    void pickConfig() {
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_CONFIG); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    /** 选 OTA ZIP / payload.bin，回传 URI 给 JS 解析 */
    void pickOta() {
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_OTA); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    /** 选固件包（tgz/tar/zip），回传 URI */
    void pickFirmware() {
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_FW); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    /** 选字体文件（ttf/otf），复制到 cache 后回传路径 */
    void pickFont() {
        ui(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(i, REQ_FONT); }
            catch (Exception e) { emit("toast", "无法打开文件选择器"); }
        }});
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (data == null || data.getData() == null) return;

        if (req == REQ_FLASH) {
            final String dev = pendingDev;
            pendingDev = null;
            if (res != RESULT_OK || dev == null) return;
            final Uri uri = data.getData();
            bg(new Runnable() { public void run() {
                String path = copyToCache(uri, "flash.img");
                String r = path.isEmpty()
                        ? Res.err(Res.INVALID, "读取镜像失败")
                        : SysInfo.flashPart(dev, path);
                String[] p = r.split("\u0001", -1);
                try {
                    JSONObject o = new JSONObject();
                    o.put("kind", "flash");
                    o.put("path", dev);
                    o.put("ok", "ok".equals(p[0]));
                    o.put("msg", p.length > 1 ? p[1] : "");
                    o.put("code", p.length > 3 ? p[3] : "");
                    emit("opdone", o.toString());
                } catch (Exception ignored) {}
            }});
            return;
        }

        if (req == REQ_ZIP && res == RESULT_OK) {
            final Uri uri = data.getData();
            bg(new Runnable() { public void run() {
                String path = copyToCache(uri, "local-module.zip");
                if (path.isEmpty()) {
                    emit("toast", "读取 zip 失败");
                    return;
                }
                bridge.startInstall(path);
            }});
            return;
        }

        if (req == REQ_CONFIG && res == RESULT_OK) {
            String txt = bridge.readText(data.getData());
            emit("config", txt);
            return;
        }

        if (req == REQ_FW && res == RESULT_OK) {
            try {
                JSONObject o = new JSONObject();
                o.put("uri", data.getData().toString());
                emit("fwpicked", o.toString());
            } catch (Exception e) {
                emit("toast", "读取文件路径失败");
            }
            return;
        }
        if (req == REQ_OTA && res == RESULT_OK) {
            try {
                String u = data.getData().toString();
                JSONObject o = new JSONObject();
                o.put("uri", u);
                emit("otapicked", o.toString());
            } catch (Exception e) {
                emit("toast", "读取文件路径失败");
            }
            return;
        }
        if (req == REQ_FONT && res == RESULT_OK) {
            final Uri uri = data.getData();
            bg(new Runnable() { public void run() {
                String path = copyToCache(uri, "picked-font.ttf");
                try {
                    JSONObject o = new JSONObject();
                    o.put("path", path);
                    o.put("ok", path.length() > 0);
                    emit("fontpicked", o.toString());
                } catch (Exception ignored) {}
            }});
        }
    }

    private String copyToCache(Uri uri, String name) {
        InputStream in = null;
        FileOutputStream out = null;
        try {
            File f = new File(getCacheDir(), name);
            in = getContentResolver().openInputStream(uri);
            if (in == null) return "";
            out = new FileOutputStream(f);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return f.getAbsolutePath();
        } catch (Exception e) {
            return "";
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (in != null) in.close(); } catch (Exception ignored) {}
        }
    }

    /* ================= 外观 ================= */

    /** 状态栏 / 导航栏 / WebView 底色跟随主题，避免顶部出现黑条 */
    void applyBars(final String bgHex, final boolean darkIcons) {
        ui(new Runnable() { public void run() {
            try {
                int c = android.graphics.Color.parseColor(bgHex);
                getWindow().setStatusBarColor(c);
                getWindow().setNavigationBarColor(c);
                int f = getWindow().getDecorView().getSystemUiVisibility();
                int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10;   // 0x10 = LIGHT_NAVIGATION_BAR (API 26)
                f = darkIcons ? (f | mask) : (f & ~mask);
                getWindow().getDecorView().setSystemUiVisibility(f);
                web.setBackgroundColor(c);
                getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(c));
            } catch (Exception ignored) {}
        }});
    }

    /** 跟随主题切换桌面图标（activity-alias） */
    void applyIcon(final String theme) {
        if (theme == null || theme.isEmpty()) return;
        ui(new Runnable() { public void run() {
            if (theme.equals(Cfg.get(MainActivity.this, "iconTheme", ""))) return;
            PackageManager pm = getPackageManager();
            String[] all = { "mist", "celadon", "violet", "sakura", "amber", "mocha", "graphite", "ocean" };
            for (String t : all) {
                String alias = getPackageName() + ".Icon"
                        + t.substring(0, 1).toUpperCase() + t.substring(1);
                int state = t.equals(theme)
                        ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                try {
                    pm.setComponentEnabledSetting(new android.content.ComponentName(MainActivity.this, alias),
                            state, PackageManager.DONT_KILL_APP);
                } catch (Exception ignored) {}
            }
            Cfg.set(MainActivity.this, "iconTheme", theme);
        }});
    }

    /* ================= 权限 ================= */

    /**
     * 存储权限。
     * targetSdk 28 走的是旧存储模型，Android 11+ 依然要靠 WRITE_EXTERNAL_STORAGE
     * 才能写 /sdcard/Download，所以这里按真实授权状态判断，不按版本放行。
     */
    boolean hasStorage() {
        if (Build.VERSION.SDK_INT < 23) return true;       // 6.0 之前安装即授予
        try {
            return checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) { return true; }
    }

    void openPermission(final String kind) {
        ui(new Runnable() { public void run() {
            try {
                if ("storage".equals(kind)) {
                    if (Build.VERSION.SDK_INT >= 23) {
                        requestPermissions(new String[]{
                                "android.permission.WRITE_EXTERNAL_STORAGE",
                                "android.permission.READ_EXTERNAL_STORAGE"}, REQ_STORAGE);
                    }
                    return;
                }
                if ("notify".equals(kind)) {
                    // targetSdk 28 时 POST_NOTIFICATIONS 不会弹运行时授权框，
                    // 必须直接跳到通知设置页；否则用户点了"去授权"毫无反应
                    Intent n = null;
                    int nsdk = Build.VERSION.SDK_INT;
                    if (nsdk >= 26) {
                        n = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        n.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    } else if (nsdk >= 21) {
                        n = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        n.putExtra("app_package", getPackageName());
                        n.putExtra("app_uid", getApplicationInfo().uid);
                    }
                    if (n != null && getPackageManager().resolveActivity(n, 0) != null) {
                        n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(n);
                        return;
                    }
                    // 兜底：应用详情页
                    Intent d = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    d.setData(Uri.parse("package:" + getPackageName()));
                    d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(d);
                    return;
                }
                if ("root".equals(kind)) {
                    bg(new Runnable() { public void run() {
                        boolean ok = Shell.isRoot();
                        emit("toast", ok ? "已获得 root 授权" : "请在管理器里允许 Omnix 的 root 请求");
                    }});
                    return;
                }
                Intent i = null;
                int sdk = Build.VERSION.SDK_INT;
                if ("allFiles".equals(kind)) {
                    if (sdk >= 30) {
                        i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                        i.setData(Uri.parse("package:" + getPackageName()));
                    }
                } else if ("install".equals(kind)) {
                    if (sdk >= 26) {
                        i = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                        i.setData(Uri.parse("package:" + getPackageName()));
                    }
                } else if ("notify".equals(kind)) {
                    if (sdk >= 26) {
                        i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    } else if (sdk >= 21) {
                        i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra("app_package", getPackageName());
                        i.putExtra("app_uid", getApplicationInfo().uid);
                    }
                } else if ("battery".equals(kind)) {
                    if (sdk >= 23) {
                        i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        i.setData(Uri.parse("package:" + getPackageName()));
                    }
                } else if ("autostart".equals(kind)) {
                    // 各家 ROM 的自启动页；找不到就退回应用详情
                    String[][] cand = {
                            {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                            {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                            {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                            {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                            {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"}
                    };
                    for (String[] c : cand) {
                        try {
                            Intent t = new Intent();
                            t.setClassName(c[0], c[1]);
                            t.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            if (getPackageManager().resolveActivity(t, 0) != null) { i = t; break; }
                        } catch (Throwable ignored) { }
                    }
                } else if ("overlay".equals(kind)) {
                    if (sdk >= 23) {
                        Intent withPkg = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                        withPkg.setData(Uri.parse("package:" + getPackageName()));
                        if (getPackageManager().resolveActivity(withPkg, 0) != null) {
                            i = withPkg;
                        } else {
                            // 部分 ROM 只认不带 package 的总列表，带包名会找不到本项目
                            Intent list = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
                            if (getPackageManager().resolveActivity(list, 0) != null) i = list;
                        }
                    }
                }
                if (i == null || getPackageManager().resolveActivity(i, 0) == null) {
                    i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {}
        }});
    }

    /* ================= 生命周期 ================= */

    @Override protected void onDestroy() {
        try {
            if (web != null) {
                web.removeJavascriptInterface("Android");
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
        } catch (Exception ignored) {}
        if (self == this) self = null;
        super.onDestroy();
    }
}
