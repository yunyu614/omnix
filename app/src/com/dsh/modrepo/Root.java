package com.dsh.modrepo;

import android.app.Activity;
import org.json.JSONObject;

/**
 * Root 后端探测。
 *
 * 只负责回答「这台机用的是哪套 root、CLI 在哪、能做哪些事」，
 * 具体的模块操作在 {@link Modules}，ROM 差异在 {@link Rom}。
 *
 * 覆盖：Magisk / Magisk Alpha / Kitsune Mask / KernelSU / KernelSU-Next /
 *      SukiSU Ultra / ReSukiSU / MKSU / APatch / APatch Next
 */
final class Root {

    static final int NONE = 0, MAGISK = 1, KSU = 2, APATCH = 3;

    /** 管理器包名 → 展示名（fork 的 CLI 都叫 ksud，只能靠包名区分） */
    static final String[][] MANAGERS = {
        {"KernelSU",      "me.weishu.kernelsu"},
        {"KernelSU-Next", "com.rifsxd.ksunext"},
        {"SukiSU Ultra",  "com.sukisu.ultra"},
        {"SukiSU Nova",   "com.sukisu.nova"},
        {"SukiSU",        "com.sukisu.sukisu"},
        {"ReSukiSU",      "com.resukisu.resukisu"},
        {"KernelSU Next", "com.rifsxd.ksunext"},
        {"MKSU",          "com.zhuo.mksu"},
        {"Magisk",        "com.topjohnwu.magisk"},
        {"Magisk Alpha",  "io.github.vvb2060.magisk"},
        {"Kitsune Mask",  "io.github.huskydg.magisk"},
        {"APatch",        "me.bmax.apatch"},
        {"APatch",        "com.blink.apatch"},
    };

    /** 探测用的一次性脚本：把存在的 CLI 全列出来，避免多次 su */
    private static final String PROBE =
            "for p in /data/adb/ksud /data/adb/ksu/bin/ksud /system/bin/ksud "
          + "/data/adb/magisk/magisk /debug_ramdisk/magisk /sbin/magisk /system/bin/magisk "
          + "/data/adb/apd /data/adb/ap/bin/apd; do [ -e \"$p\" ] && echo \"$p\"; done";

    private static final long TTL = 30 * 60 * 1000L;   // 探测结果 30 分钟内复用

    static int kind = -1;
    static String name = "";
    static String bin = "";
    static String version = "";
    /** 本机找到的全部 CLI：装模块时按顺序兜底，不只看当前后端 */
    static String ksud = "";
    static String magisk = "";
    static String apd = "";
    /** 命中的管理器包名（KSU 各 fork 的 CLI 都叫 ksud，只能靠它区分） */
    static String mgrPkg = "";
    static boolean canInstall = false;
    static boolean canToggle = false;
    static boolean canAction = false;
    static boolean canUninstall = false;
    static long at = 0;

    private Root() {}

    /* ---------------- 探测 ---------------- */

    static synchronized void detect(Activity a) {
        if (kind >= 0 && System.currentTimeMillis() - at < TTL) return;
        if (a != null && load(a)) return;

        boolean rooted = Shell.isRoot();
        kind = NONE;
        name = "";
        bin = "";
        version = "";
        ksud = "";
        magisk = "";
        apd = "";
        mgrPkg = "";

        if (rooted) {
            for (String line : Shell.su(PROBE, 8000).out.split("\n")) {
                String l = line.trim();
                if (l.isEmpty()) continue;
                if (l.endsWith("/ksud")) ksud = l;
                else if (l.endsWith("/magisk")) magisk = l;
                else if (l.endsWith("/apd")) apd = l;
            }
            if (!ksud.isEmpty()) {
                kind = KSU; bin = ksud; name = "KernelSU";
                version = firstLine(Shell.su(ksud + " --version 2>/dev/null", 6000).out);
                if (version.isEmpty()) version = Shell.suOut("cat /data/adb/ksu/version 2>/dev/null");
                // 各 fork 的 CLI 都叫 ksud，版本串里才带实现名
                name = flavorFromVersion(version, name);
            } else if (!apd.isEmpty()) {
                kind = APATCH; bin = apd; name = "APatch";
                version = firstLine(Shell.su(apd + " --version 2>/dev/null", 6000).out);
            } else if (!magisk.isEmpty()) {
                kind = MAGISK; bin = magisk; name = "Magisk";
                version = firstLine(Shell.su(magisk + " -v 2>/dev/null", 6000).out);
            } else {
                // 没有 CLI：按目录猜后端
                if (Shell.su("[ -d /data/adb/ksu ] && echo 1").has("1")) { kind = KSU; name = "KernelSU"; }
                else if (Shell.su("[ -d /data/adb/ap ] && echo 1").has("1")) { kind = APATCH; name = "APatch"; }
                else if (Shell.su("[ -d /data/adb/magisk ] && echo 1").has("1")) { kind = MAGISK; name = "Magisk"; }
            }
        }

        // 管理器 App 的名字最准（KSU 各 fork 的 CLI 都叫 ksud）
        if (a != null) {
            for (String[] m : MANAGERS) {
                if (!Env.version(a, m[1]).isEmpty()) {
                    name = m[0];
                    mgrPkg = m[1];
                    break;
                }
            }
        }
        if (name.isEmpty() && kind != NONE) {
            name = kind == MAGISK ? "Magisk" : kind == KSU ? "KernelSU" : "APatch";
        }

        // 能力位：不同后端支持的操作不一样
        // 装模块只要本机有任一 CLI 或后端已知（还能解压兜底）就算可用
        canInstall = !ksud.isEmpty() || !magisk.isEmpty() || !apd.isEmpty() || kind != NONE;
        canToggle = true;               // disable 标记文件所有后端通用
        canAction = true;               // action.sh 直接执行
        canUninstall = kind != NONE;
        at = System.currentTimeMillis();
        if (rooted && a != null) save(a);   // 未授权时不缓存，否则授权后仍显示不可用
    }

    /** 强制重测（设置 → 诊断 / 首页重测） */
    static synchronized void reset(Activity a) {
        kind = -1;
        at = 0;
        if (a != null) Cfg.del(a, "root.cache");
        detect(a);
    }

    static String label(Activity a) {
        detect(a);
        if (name.isEmpty()) return Shell.isRoot() ? "Root" : "未 Root";
        return version.isEmpty() ? name : name + " " + version;
    }

    /* ---------------- 缓存 ---------------- */

    private static boolean load(Activity a) {
        try {
            String raw = Cfg.get(a, "root.cache", "");
            if (raw.isEmpty()) return false;
            JSONObject o = new JSONObject(raw);
            if (System.currentTimeMillis() - o.optLong("at") > TTL) return false;
            kind = o.optInt("kind", NONE);
            name = o.optString("name", "");
            bin = o.optString("bin", "");
            version = o.optString("ver", "");
            ksud = o.optString("ksud", "");
            magisk = o.optString("magisk", "");
            apd = o.optString("apd", "");
            mgrPkg = o.optString("mgr", "");
            canInstall = o.optBoolean("ci", false);
            canToggle = o.optBoolean("ct", false);
            canAction = o.optBoolean("ca", false);
            canUninstall = o.optBoolean("cu", false);
            at = o.optLong("at");
            return kind != NONE || !name.isEmpty();
        } catch (Exception e) { return false; }
    }

    private static void save(Activity a) {
        try {
            JSONObject o = new JSONObject();
            o.put("kind", kind);
            o.put("name", name);
            o.put("bin", bin);
            o.put("ver", version);
            o.put("ksud", ksud);
            o.put("magisk", magisk);
            o.put("apd", apd);
            o.put("mgr", mgrPkg);
            o.put("ci", canInstall);
            o.put("ct", canToggle);
            o.put("ca", canAction);
            o.put("cu", canUninstall);
            o.put("at", at);
            Cfg.set(a, "root.cache", o.toString());
        } catch (Exception ignored) {}
    }

    /* ---------------- 报告 ---------------- */

    static String report(Activity a) {
        detect(a);
        JSONObject o = new JSONObject();
        try {
            o.put("kind", kind == MAGISK ? "magisk" : kind == KSU ? "ksu" : kind == APATCH ? "apatch" : "none");
            o.put("name", name);
            o.put("version", version);
            o.put("bin", bin);
            o.put("root", Shell.isRoot());
            o.put("selinux", selinux());
            o.put("canInstall", canInstall);
            o.put("canToggle", canToggle);
            o.put("canAction", canAction);
            o.put("canUninstall", canUninstall);
            o.put("mgr", mgrPkg);
            o.put("cli", cliList());
        } catch (Exception ignored) {}
        return o.toString();
    }

    /** SELinux 状态（普通应用域读不到，走 su；30s 缓存） */
    private static String cachedSelinux = null;
    private static long selinuxAt = 0;

    static String selinux() {
        if (cachedSelinux != null && System.currentTimeMillis() - selinuxAt < 30000) return cachedSelinux;
        String v = Shell.su("cat /sys/fs/selinux/enforce 2>/dev/null").out.trim();
        if (v.isEmpty()) v = Shell.su("getenforce 2>/dev/null").out.trim();
        cachedSelinux = "1".equals(v) ? "Enforcing" : "0".equals(v) ? "Permissive" : (v.isEmpty() ? "未知" : v);
        selinuxAt = System.currentTimeMillis();
        return cachedSelinux;
    }

    /** 本机可用的 CLI 列表（用于安装兜底与适配信息展示） */
    static String cliList() {
        StringBuilder sb = new StringBuilder();
        if (!ksud.isEmpty()) sb.append("ksud ");
        if (!magisk.isEmpty()) sb.append("magisk ");
        if (!apd.isEmpty()) sb.append("apd ");
        return sb.toString().trim();
    }

    /** 当前后端对应的「安装 / 开关 / 动作 / 卸载」实际做法，给适配信息卡用 */
    static String adapt(Activity a) {
        detect(a);
        JSONObject o = new JSONObject();
        try {
            o.put("backend", kind == MAGISK ? "magisk" : kind == KSU ? "ksu" : kind == APATCH ? "apatch" : "none");
            o.put("backendName", name);
            o.put("manager", mgrPkg.isEmpty() ? name : name);
            o.put("managerPkg", mgrPkg);
            o.put("cli", cliList());
            o.put("install", kind == MAGISK ? "magisk --install-module"
                    : kind == KSU ? "ksud module install"
                    : kind == APATCH ? "apd module install" : "解压到 /data/adb/modules");
            o.put("toggle", "disable 标记文件（各后端通用）");
            o.put("action", "action.sh");
            o.put("uninstall", kind == MAGISK ? "magisk --remove-modules"
                    : kind == KSU ? "ksud module uninstall"
                    : kind == APATCH ? "apd module uninstall" : "删除模块目录");
            o.put("partitionDir", Rom.blockBy);
            String slot = Shell.sh("getprop ro.boot.slot_suffix").out.trim();
            o.put("slot", slot.replace("_", ""));
            o.put("ab", !slot.isEmpty());
            o.put("pmBlocked", Rom.pmBlocked(a));
        } catch (Exception ignored) {}
        return o.toString();
    }

    /** 从 ksud -V 的输出里认出具体实现，识别不出来就保留原值 */
    static String flavorFromVersion(String ver, String fallback) {
        if (ver == null) return fallback;
        String v = ver.toLowerCase();
        if (v.contains("resukisu") || v.contains("re-sukisu")) return "ReSukiSU";
        if (v.contains("sukisu") && v.contains("nova")) return "SukiSU Nova";
        if (v.contains("sukisu") && v.contains("ultra")) return "SukiSU Ultra";
        if (v.contains("sukisu")) return "SukiSU";
        if (v.contains("kernelsu") && v.contains("next")) return "KernelSU-Next";
        if (v.contains("mksu")) return "MKSU";
        return fallback;
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        return (i < 0 ? s : s.substring(0, i)).trim();
    }
}
