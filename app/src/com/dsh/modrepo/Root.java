package com.dsh.modrepo;

import android.app.Activity;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Root 后端抽象层。
 *
 * 把「当前设备用的是哪套 root、可执行文件在哪、模块怎么装/怎么卸/怎么开关」统一到这里，
 * 上层只需要调 Root.su() 与 Root.installModule() 等方法，不再各自 which ksud。
 *
 * 覆盖：Magisk / Magisk Alpha / Kitsune Mask / KernelSU / KernelSU-Next /
 *      SukiSU Ultra / ReSukiSU / MKSU / APatch / APatch Next
 */
class Root {

    /* ---------- 后端类型 ---------- */
    static final int NONE = 0, MAGISK = 1, KSU = 2, APATCH = 3;

    static int kind = -1;          // 未探测
    static String kindName = "";   // "Magisk" / "KernelSU" ...
    static String binPath = "";    // 找到的可执行文件
    static String version = "";
    static String installBackend = ""; // module install 用的后端
    static boolean ready = false;

    /** 管理器包名 → 后端类型（包名会随 fork 变化，这里尽量全） */
    static final String[][] MGRS = {
        // name,                 pkg,                          kind
        {"KernelSU",            "me.weishu.kernelsu",           "ksu"},
        {"KernelSU-Next",       "com.rifsxd.ksunext",           "ksu"},
        {"SukiSU Ultra",        "com.sukisu.ultra",             "ksu"},
        {"SukiSU",              "com.sukisu.sukisu",            "ksu"},
        {"ReSukiSU",            "com.resukisu.resukisu",        "ksu"},
        {"MKSU",                "com.zhuo.mksu",                "ksu"},
        {"Magisk",              "com.topjohnwu.magisk",         "magisk"},
        {"Magisk Alpha",        "io.github.vvb2060.magisk",     "magisk"},
        {"Kitsune Mask",        "io.github.huskydg.magisk",     "magisk"},
        {"APatch",              "me.bmax.apatch",               "apatch"},
        {"APatch",              "com.blink.apatch",             "apatch"},
    };

    /* ---------- 能力位（探测一次，全程复用） ---------- */
    static boolean CAN_INSTALL_MODULE = false;
    static boolean CAN_TOGGLE_MODULE = false;
    static boolean CAN_ACTION = false;
    static boolean CAN_UNINSTALL = false;
    static long detectedAt = 0;

    /* ---------- 基础执行 ---------- */

    /** su 调用统一串行：避免 KernelSU 授权弹窗风暴与 /data/adb 并发抖动 */
    private static final java.util.concurrent.ExecutorService SUQ =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.atomic.AtomicLong LAST_SU = new java.util.concurrent.atomic.AtomicLong();
    private static final ThreadLocal<Boolean> IN_QUEUE = new ThreadLocal<Boolean>();

    static String sh(String cmd) {
        return exec(new String[]{"sh", "-c", cmd}, 8000);
    }

    /** root 执行；超时返回空串，避免管理器弹窗卡死 UI */
    static String su(String cmd) {
        return su(cmd, 15000);
    }

    static String su(final String cmd, final int timeoutMs) {
        // 队列内部再次调用（理论上不该发生）直接执行，防止自锁
        if (Boolean.TRUE.equals(IN_QUEUE.get())) return exec(new String[]{"su", "-c", cmd}, timeoutMs);
        java.util.concurrent.Future<String> f = SUQ.submit(new java.util.concurrent.Callable<String>() {
            public String call() {
                long gap = 50 - (System.currentTimeMillis() - LAST_SU.get());
                if (gap > 0) try { Thread.sleep(gap); } catch (InterruptedException ignored) {}
                LAST_SU.set(System.currentTimeMillis());
                IN_QUEUE.set(Boolean.TRUE);
                try { return exec(new String[]{"su", "-c", cmd}, timeoutMs); }
                finally { IN_QUEUE.set(Boolean.FALSE); }
            }
        });
        try {
            return f.get(timeoutMs + 3000, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            f.cancel(true);
            return "";
        }
    }

    private static String exec(String[] argv, int timeoutMs) {
        Process p = null;
        try {
            p = new ProcessBuilder(argv).redirectErrorStream(true).start();
            final Process fp = p;
            final StringBuilder sb = new StringBuilder();
            Thread reader = new Thread(new Runnable() {
                public void run() {
                    try {
                        BufferedReader r = new BufferedReader(new InputStreamReader(fp.getInputStream()));
                        String l;
                        while ((l = r.readLine()) != null) {
                            sb.append(l).append('\n');
                            if (sb.length() > 200000) break;
                        }
                        r.close();
                    } catch (Exception ignored) {}
                }
            });
            reader.setDaemon(true);
            reader.start();
            final Process wp = p;
            Thread killer = new Thread(new Runnable() {
                public void run() {
                    try { Thread.sleep(timeoutMs); } catch (InterruptedException ignored) {}
                    try { wp.destroy(); } catch (Exception ignored) {}
                }
            });
            killer.setDaemon(true);
            killer.start();
            reader.join(timeoutMs + 500);
            p.waitFor();
            return sb.toString().trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (p != null) try { p.destroy(); } catch (Exception ignored) {}
        }
    }

    /* ---------- 探测 ---------- */

    static synchronized void detect() {
        if (ready) return;
        // 先尝试读上次探测结果（30 分钟内有效）
        if (loadCache()) { ready = true; return; }
        ready = true;

        // 普通应用域读不了 /data/adb（untrusted_app 被拒），所以路径探测必须走 su
        boolean rooted = "0".equals(su("id -u").trim());
        String ksud = "", magisk = "", apd = "";
        if (rooted) {
            String probe = su("for p in /data/adb/ksud /data/adb/ksu/bin/ksud /system/bin/ksud "
                    + "/data/adb/magisk/magisk /debug_ramdisk/magisk /sbin/magisk /system/bin/magisk "
                    + "/data/adb/apd /data/adb/ap/bin/apd; do [ -e \"$p\" ] && echo \"$p\"; done");
            for (String l : probe.split("\n")) {
                l = l.trim();
                if (l.isEmpty()) continue;
                if (l.endsWith("/ksud")) ksud = l;
                else if (l.endsWith("/magisk")) magisk = l;
                else if (l.endsWith("/apd")) apd = l;
            }
        } else {
            // 没 root 时只能看系统路径，且本次结果不写缓存
            ksud = firstExisting("/system/bin/ksud");
            magisk = firstExisting("/system/bin/magisk", "/sbin/magisk");
            apd = firstExisting("/system/bin/apd");
        }
        String uid = rooted ? "0" : "";

        if (!ksud.isEmpty()) {
            kind = KSU; kindName = "KernelSU"; binPath = ksud;
            version = su(ksud + " --version 2>/dev/null | head -1");
            if (version.isEmpty()) version = su("cat /data/adb/ksu/version 2>/dev/null");
            installBackend = ksud;
        } else if (!apd.isEmpty()) {
            kind = APATCH; kindName = "APatch"; binPath = apd;
            version = su(apd + " --version 2>/dev/null | head -1");
            installBackend = apd;
        } else if (!magisk.isEmpty()) {
            kind = MAGISK; kindName = "Magisk"; binPath = magisk;
            version = su(magisk + " -v 2>/dev/null");
            installBackend = magisk;
        } else {
            // 2) 只能靠目录猜
            if (existsDir("/data/adb/ksu")) { kind = KSU; kindName = "KernelSU"; }
            else if (existsDir("/data/adb/ap")) { kind = APATCH; kindName = "APatch"; }
            else if (existsDir("/data/adb/magisk")) { kind = MAGISK; kindName = "Magisk"; }
            else kind = NONE;
            installBackend = "";
            if (uid.isEmpty() && kind == NONE) kindName = "";
        }

        // 3) 管理器 App 名字更准（KSU fork 都叫 ksud，靠包名区分）
        Activity a = MainActivity.self;
        if (a != null) {
            for (String[] m : MGRS) {
                if (!Env.ver(a, m[1]).isEmpty()) { kindName = m[0]; break; }
            }
        }
        if (kindName.isEmpty() && kind != NONE) {
            kindName = kind == MAGISK ? "Magisk" : kind == KSU ? "KernelSU" : "APatch";
        }

        // 能力位：不同后端支持的操作不一样
        CAN_INSTALL_MODULE = !installBackend.isEmpty();
        CAN_TOGGLE_MODULE = true;                     // disable 标记文件所有后端通用
        CAN_ACTION = true;                            // action.sh 直接执行
        CAN_UNINSTALL = kind != NONE;
        detectedAt = System.currentTimeMillis();
        if (rooted) saveCache();      // 未授权时不要缓存「不可用」，否则授权后仍显示不可用
    }

    /* ---------- 探测结果持久化（避免每次冷启动重跑三条探测链） ---------- */
    private static android.content.SharedPreferences prefs() {
        try {
            android.app.Activity a = MainActivity.self;
            if (a == null) return null;
            return a.getSharedPreferences("omnix_root", android.content.Context.MODE_PRIVATE);
        } catch (Exception e) { return null; }
    }

    private static boolean loadCache() {
        try {
            android.content.SharedPreferences p = prefs();
            if (p == null) return false;
            long t = p.getLong("at", 0);
            if (t <= 0 || System.currentTimeMillis() - t > 30 * 60 * 1000L) return false;
            kind = p.getInt("kind", NONE);
            kindName = p.getString("name", "");
            binPath = p.getString("bin", "");
            version = p.getString("ver", "");
            installBackend = p.getString("backend", "");
            CAN_INSTALL_MODULE = p.getBoolean("c_install", false);
            CAN_TOGGLE_MODULE = p.getBoolean("c_toggle", false);
            CAN_ACTION = p.getBoolean("c_action", false);
            CAN_UNINSTALL = p.getBoolean("c_uninstall", false);
            detectedAt = t;
            return kind != NONE || !kindName.isEmpty();
        } catch (Exception e) { return false; }
    }

    private static void saveCache() {
        try {
            android.content.SharedPreferences p = prefs();
            if (p == null) return;
            p.edit()
             .putInt("kind", kind)
             .putString("name", kindName)
             .putString("bin", binPath)
             .putString("ver", version)
             .putString("backend", installBackend)
             .putBoolean("c_install", CAN_INSTALL_MODULE)
             .putBoolean("c_toggle", CAN_TOGGLE_MODULE)
             .putBoolean("c_action", CAN_ACTION)
             .putBoolean("c_uninstall", CAN_UNINSTALL)
             .putLong("at", detectedAt)
             .apply();
        } catch (Exception ignored) {}
    }

    /** 强制重新探测（设置 → 诊断里用） */
    static synchronized void reset() {
        ready = false;
        detectedAt = 0;
        android.content.SharedPreferences p = prefs();
        if (p != null) p.edit().clear().apply();
        detect();
    }

    private static String firstExisting(String... paths) {
        for (String p : paths) {
            File f = new File(p);
            if (f.exists()) return p;
        }
        return "";
    }

    private static boolean existsDir(String p) {
        try { return new File(p).isDirectory(); } catch (Exception e) { return false; }
    }

    static boolean hasRoot() {
        String id = su("id -u");
        return id.trim().startsWith("0");
    }

    static String label() {
        detect();
        if (kindName.isEmpty()) return hasRoot() ? "Root" : "未 Root";
        return version.isEmpty() ? kindName : kindName + " " + version;
    }

    /* ---------- 模块操作（统一入口） ---------- */

    /** 装模块 zip：KSU/magisk/apd 各自的命令，失败回退到 magisk 兼容路径 */
    static String installModule(String zipPath) {
        detect();
        if (zipPath == null || !new File(zipPath).exists()) return err("文件不存在");
        String q = quote(zipPath);
        List<String> tries = new ArrayList<String>();

        if (kind == KSU && !installBackend.isEmpty()) {
            tries.add(installBackend + " module install " + q);
            tries.add(installBackend + " module install --verbose " + q);
        }
        if (kind == MAGISK && !installBackend.isEmpty()) {
            tries.add(installBackend + " --install-module " + q);
        }
        if (kind == APATCH && !installBackend.isEmpty()) {
            tries.add(installBackend + " module install " + q);
        }
        // 兜底：任意可用的工具都试一遍
        if (installBackend.isEmpty()) {
            tries.add("ksud module install " + q);
            tries.add("magisk --install-module " + q);
            tries.add("apd module install " + q);
        }

        String log = "";
        for (String c : tries) {
            String out = su(c + " 2>&1; echo \"__RC=$?\"", 120000);
            log = out;
            String rc = tailRc(out);
            if ("0".equals(rc)) return ok(out);
            if (looksInstalled(out)) return ok(out);
        }
        // 最后兜底：解压到 /data/adb/modules（仅当 zip 里有 module.prop）
        String manual = manualInstall(zipPath);
        if (manual != null) return ok(manual);
        return Res.err(Res.UNSUPPORTED, log.isEmpty() ? "没有可用的模块安装后端" : log);
    }

    /** 手工安装：解压到临时目录、读 module.prop 的 id、搬到 /data/adb/modules/<id> */
    private static String manualInstall(String zipPath) {
        String q = quote(zipPath);
        String out = su("set -e; TMP=/data/local/tmp/omnix_inst; rm -rf $TMP; mkdir -p $TMP; " +
                "unzip -o " + q + " -d $TMP >/dev/null 2>&1 || exit 9; " +
                "ID=$(grep -m1 '^id=' $TMP/module.prop 2>/dev/null | cut -d= -f2); " +
                "[ -z \"$ID\" ] && exit 8; " +
                "rm -rf /data/adb/modules/$ID; mkdir -p /data/adb/modules/$ID; " +
                "cp -af $TMP/. /data/adb/modules/$ID/; " +
                "echo \"MANUAL_OK $ID\"; rm -rf $TMP", 60000);
        if (out.contains("MANUAL_OK")) return out;
        return null;
    }

    static String uninstallModule(String id) {
        detect();
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        String out;
        if (kind == KSU && !installBackend.isEmpty())
            out = su(installBackend + " module uninstall " + id + " 2>&1; echo \"__RC=$?\"");
        else if (kind == MAGISK && !installBackend.isEmpty())
            out = su(installBackend + " --remove-modules -n " + id + " 2>&1; echo \"__RC=$?\"");
        else if (kind == APATCH && !installBackend.isEmpty())
            out = su(installBackend + " module uninstall " + id + " 2>&1; echo \"__RC=$?\"");
        else
            out = su("rm -rf '/data/adb/modules/" + id + "' 2>&1; echo \"__RC=$?\"");

        if (!"0".equals(tailRc(out))) {
            String fb = su("rm -rf '/data/adb/modules/" + id + "' && echo \"__RC=0\"");
            if ("0".equals(tailRc(fb))) return ok(fb);
            return err(out);
        }
        return ok(out);
    }

    static String setModuleEnabled(String id, boolean enabled) {
        detect();
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        String dir = "/data/adb/modules/" + id;
        String f = dir + "/disable";

        // 标记文件是 Magisk / KernelSU 系共同认可的开关，优先级最高
        if (su("[ -d '" + dir + "' ] && echo yes").contains("yes")) {
            String out = su((enabled ? "rm -f '" + f + "'" : "touch '" + f + "'") + " 2>&1; echo \"__RC=$?\"");
            if ("0".equals(tailRc(out))) return ok(out);
            return err(out);
        }

        // 目录不存在：只能靠 CLI（APatch 部分版本）
        if (!installBackend.isEmpty() && kind == APATCH) {
            String out2 = su(installBackend + " module " + (enabled ? "enable " : "disable ") + id
                    + " 2>&1; echo \"__RC=$?\"");
            if ("0".equals(tailRc(out2))) return ok(out2);
            return err(out2);
        }
        return err("模块目录不存在");
    }

    static String moduleAction(String id) {
        detect();
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        String sh = "/data/adb/modules/" + id + "/action.sh";
        // KSU/Magisk 都认 action.sh；KSU 的 ksud 3.x 已移除 module action 子命令
        String out = su("[ -f '" + sh + "' ] && (cd '/data/adb/modules/" + id + "' && sh '" + sh
                + "' 2>&1 | head -60; echo \"__RC=0\") || echo \"__RC=4\"", 90000);
        String rc = tailRc(out);
        if ("0".equals(rc)) return ok(out);
        if ("4".equals(rc)) return Res.err(Res.NOT_FOUND, "该模块没有 action.sh");
        // 兜底：老版本 ksud 仍有 action 子命令
        if (kind == KSU && !installBackend.isEmpty()) {
            String out2 = su(installBackend + " module action " + id + " 2>&1; echo \"__RC=$?\"", 90000);
            if ("0".equals(tailRc(out2))) return ok(out2);
        }
        return err(out);
    }

    /* ---------- 小工具 ---------- */

    static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    static boolean safeId(String id) {
        return id != null && id.length() > 0 && id.length() < 96
                && !id.contains("..") && !id.contains("/") && !id.contains(" ")
                && !id.contains("'") && !id.contains("\"");
    }

    private static String tailRc(String out) {
        int i = out.lastIndexOf("__RC=");
        if (i < 0) return "";
        String s = out.substring(i + 5).trim();
        int j = 0;
        while (j < s.length() && Character.isDigit(s.charAt(j))) j++;
        return j == 0 ? "" : s.substring(0, j);
    }

    private static boolean looksInstalled(String out) {
        String l = out.toLowerCase();
        return l.contains("installed") || l.contains("success");
    }

    private static String ok(String out) { return "ok\u0001" + clean(out) + "\u0001\u0001OK"; }
    private static String err(String out) { return "err\u0001" + clean(out) + "\u0001\u0001" + Res.guess(out); }

    private static String clean(String out) {
        int i = out.lastIndexOf("__RC=");
        String s = i > 0 ? out.substring(0, i) : out;
        return s.trim();
    }

    /** 首页展示用：root 后端全部信息 */
    static String report() {
        detect();
        JSONObject o = new JSONObject();
        try {
            o.put("kind", kind == MAGISK ? "magisk" : kind == KSU ? "ksu" : kind == APATCH ? "apatch" : "none");
            o.put("name", kindName);
            o.put("version", version);
            o.put("bin", binPath);
            o.put("root", hasRoot());
            o.put("selinux", sh("getenforce"));
            o.put("magiskBin", magiskState());
            o.put("canInstall", CAN_INSTALL_MODULE);
            o.put("canToggle", CAN_TOGGLE_MODULE);
            o.put("canAction", CAN_ACTION);
            o.put("canUninstall", CAN_UNINSTALL);
            o.put("ksuDir", existsDir("/data/adb/ksu"));
            o.put("apatchDir", existsDir("/data/adb/ap"));
        } catch (Exception ignored) {}
        return o.toString();
    }

    private static String magiskState() {
        String m = firstExisting("/data/adb/magisk/magisk", "/debug_ramdisk/magisk", "/sbin/magisk");
        return m;
    }

    /** 已装模块目录列表（不依赖任何管理器 CLI） */
    static JSONArray moduleDirs() {
        JSONArray arr = new JSONArray();
        File[] fs = new File("/data/adb/modules").listFiles();
        if (fs == null) return arr;
        for (File f : fs) {
            if (!f.isDirectory()) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("id", f.getName());
                o.put("disable", new File(f, "disable").exists());
                o.put("remove", new File(f, "remove").exists());
                arr.put(o);
            } catch (Exception ignored) {}
        }
        return arr;
    }
}
