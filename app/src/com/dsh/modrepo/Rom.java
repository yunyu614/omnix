package com.dsh.modrepo;

import android.os.Build;
import java.io.File;
import org.json.JSONObject;

/**
 * ROM / 厂商抽象层。
 *
 * 解决两件事：
 * 1. 认出设备跑的是哪家 ROM（HyperOS、ColorOS、OriginOS、MagicOS、OneUI、Flyme、AOSP...），
 *    这里决定后面所有系统操作该走哪条路。
 * 2. 把厂商之间的差异收口：pm 命令是否被拦、分区节点在哪、冻结要不要额外开关。
 */
class Rom {

    static final String V_XIAOMI = "xiaomi";
    static final String V_OPPO = "oppo";       // OPPO / 一加 / realme 同源
    static final String V_VIVO = "vivo";       // vivo / iQOO 同源
    static final String V_HONOR = "honor";
    static final String V_HUAWEI = "huawei";
    static final String V_SAMSUNG = "samsung";
    static final String V_MEIZU = "meizu";
    static final String V_MOTO = "motorola";
    static final String V_NOTHING = "nothing";
    static final String V_NUBIA = "nubia";
    static final String V_GOOGLE = "google";
    static final String V_AOSP = "aosp";

    static String vendor = null;      // 厂商代码
    static String vendorLabel = "";   // 中文名
    static String romName = "";       // "HyperOS 2.0" / "ColorOS 15"
    static String romVersion = "";
    static boolean pmRestricted = false;   // pm 命令被 ROM 拦截（ColorOS/vivo 常见）
    static boolean checkedPm = false;
    static String blockBy = "/dev/block/by-name";

    static String get(String prop) {
        return Root.sh("getprop " + prop).trim();
    }

    static synchronized void detect() {
        if (vendor != null) return;

        String brand = (Build.BRAND == null ? "" : Build.BRAND).toLowerCase();
        String mfr = (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase();

        String miui = get("ro.miui.ui.version.name");
        String hyper = get("ro.mi.os.version.name");
        String hyperInc = get("ro.mi.os.version.incremental");
        String oppo = get("ro.build.version.oplusrom");
        String coloros = get("ro.build.version.opporom");
        String realme = get("ro.build.version.realmeui");
        String vivoOs = get("ro.vivo.os.version");
        String vivoName = get("ro.vivo.os.name");
        String iqoo = get("ro.iqoo.os.version");
        String magic = get("ro.build.version.magic");
        String emui = get("ro.build.version.emui");
        String harmony = get("hw_sc.build.platform.version");
        String oneui = get("ro.build.version.oneui");
        String sem = get("ro.build.version.sem");
        String flyme = get("ro.flyme.version");
        String nubia = get("ro.build.nubia.rom.name");

        if (!hyper.isEmpty() || brand.contains("xiaomi") || brand.contains("redmi")
                || brand.contains("poco") || mfr.contains("xiaomi")) {
            vendor = V_XIAOMI; vendorLabel = "小米";
            if (!hyper.isEmpty()) {
                romVersion = hyper;
                String hnum = hyper.startsWith("OS") ? hyper.substring(2) : hyper;   // HyperOS 上报 "OS4.0"
                romName = "HyperOS " + hnum + (hyperInc.isEmpty() ? "" : " (" + hyperInc + ")");
            } else if (!miui.isEmpty()) {
                romVersion = miui;
                romName = "MIUI " + miui;
            } else romName = "MIUI/HyperOS";
        } else if (!coloros.isEmpty() || !oppo.isEmpty() || !realme.isEmpty()
                || brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme")
                || mfr.contains("oppo") || mfr.contains("oneplus") || mfr.contains("realme")) {
            vendor = V_OPPO;
            vendorLabel = brand.contains("oneplus") ? "一加" : brand.contains("realme") ? "真我" : "OPPO";
            romVersion = !coloros.isEmpty() ? coloros : !realme.isEmpty() ? realme : oppo;
            String base = !coloros.isEmpty() ? "ColorOS " : !realme.isEmpty() ? "realme UI " : "OPlus ROM ";
            romName = base + romVersion;
        } else if (!vivoOs.isEmpty() || !iqoo.isEmpty() || brand.contains("vivo") || brand.contains("iqoo")) {
            vendor = V_VIVO;
            vendorLabel = brand.contains("iqoo") ? "iQOO" : "vivo";
            romVersion = !iqoo.isEmpty() ? iqoo : vivoOs;
            romName = (vivoName.isEmpty() ? "OriginOS/FuntouchOS" : vivoName) + " " + romVersion;
        } else if (!magic.isEmpty() || brand.contains("honor")) {
            vendor = V_HONOR; vendorLabel = "荣耀";
            romVersion = magic; romName = "MagicOS " + magic;
        } else if (!emui.isEmpty() || !harmony.isEmpty() || brand.contains("huawei")) {
            vendor = V_HUAWEI; vendorLabel = "华为";
            romVersion = !emui.isEmpty() ? emui : harmony;
            romName = (!harmony.isEmpty() ? "HarmonyOS " : "EMUI ") + romVersion;
        } else if (!oneui.isEmpty() || !sem.isEmpty() || brand.contains("samsung")) {
            vendor = V_SAMSUNG; vendorLabel = "三星";
            romVersion = !oneui.isEmpty() ? oneui : sem;
            romName = "One UI " + romVersion;
        } else if (!flyme.isEmpty() || brand.contains("meizu")) {
            vendor = V_MEIZU; vendorLabel = "魅族";
            romVersion = flyme; romName = "Flyme " + flyme;
        } else if (brand.contains("motorola") || mfr.contains("motorola")) {
            vendor = V_MOTO; vendorLabel = "摩托罗拉"; romName = "MyUX";
        } else if (brand.contains("nothing")) {
            vendor = V_NOTHING; vendorLabel = "Nothing"; romName = "Nothing OS";
        } else if (!nubia.isEmpty() || brand.contains("nubia") || brand.contains("zte")) {
            vendor = V_NUBIA; vendorLabel = "努比亚"; romVersion = nubia; romName = nubia;
        } else if (brand.contains("google")) {
            vendor = V_GOOGLE; vendorLabel = "Google"; romName = "Pixel UI";
        } else {
            vendor = V_AOSP; vendorLabel = "原生"; romName = "AOSP";
        }

        // 分区节点：部分 MTK/三星机型不走 /dev/block/by-name
        if (!new File("/dev/block/by-name").exists()) {
            String[] alts = {
                "/dev/block/platform/bootdevice/by-name",
                "/dev/block/platform/soc/1d84000.ufshc/by-name",
                "/dev/block/platform/11270000.ufs/by-name",
                "/dev/block/platform/mtk-msdc.0/by-name",
            };
            for (String p : alts) if (new File(p).isDirectory()) { blockBy = p; break; }
        }
    }

    /* ---------- 厂商策略矩阵：不同 ROM 的可用路径 ---------- */
    static final class Strategy {
        final String vendor, label, freezePath, note;
        Strategy(String v, String l, String f, String n){ vendor=v; label=l; freezePath=f; note=n; }
    }

    static Strategy strategy(){
        detect();
        if (V_XIAOMI.equals(vendor))
            return new Strategy(vendor, vendorLabel, "selinux-window",
                    romName.startsWith("HyperOS") ? "HyperOS 把 package 服务挡在 ksu 域外，走 SELinux 窗口" : "MIUI 部分版本可直接 pm");
        if (V_OPPO.equals(vendor))
            return new Strategy(vendor, vendorLabel, "selinux-window", "ColorOS 拦截 pm，走 SELinux 窗口或 NoActive");
        if (V_VIVO.equals(vendor))
            return new Strategy(vendor, vendorLabel, "selinux-window", "OriginOS 拦截 pm，走 SELinux 窗口或 NoActive");
        if (V_HONOR.equals(vendor))
            return new Strategy(vendor, vendorLabel, "selinux-window", "MagicOS 拦截 pm，走 SELinux 窗口");
        if (V_HUAWEI.equals(vendor))
            return new Strategy(vendor, vendorLabel, "tool-only", "EMUI/HarmonyOS 建议直接用 NoActive");
        return new Strategy(vendor, vendorLabel, "pm", "pm 直连可用");
    }

    /** pm 是否被 ROM 拦（ColorOS / vivo 上 root 跑 pm 会返回 Failed transaction） */
    static synchronized boolean pmBlocked() {
        if (checkedPm) return pmRestricted;
        checkedPm = true;
        // 先读缓存（24 小时内有效），避免每次启动都跑一次 pm 探测
        try {
            android.content.SharedPreferences p = prefs();
            if (p != null && System.currentTimeMillis() - p.getLong("pm_at", 0) < 24 * 3600 * 1000L) {
                pmRestricted = p.getBoolean("pm_blocked", false);
                return pmRestricted;
            }
        } catch (Exception ignored) {}
        String out = Root.su("pm list packages 2>&1 | head -3");
        pmRestricted = out.contains("Failed transaction") || out.contains("Error:")
                || out.contains("Unknown command") || out.trim().isEmpty();
        try {
            android.content.SharedPreferences p = prefs();
            if (p != null) p.edit().putBoolean("pm_blocked", pmRestricted)
                    .putLong("pm_at", System.currentTimeMillis()).apply();
        } catch (Exception ignored) {}
        return pmRestricted;
    }

    private static android.content.SharedPreferences prefs() {
        try {
            android.app.Activity a = MainActivity.self;
            if (a == null) return null;
            return a.getSharedPreferences("omnix_rom", android.content.Context.MODE_PRIVATE);
        } catch (Exception e) { return null; }
    }

    /**
     * 批量冻结/解冻：能 pm 就一条命令批量做；被拦则只开一次 SELinux 窗口处理全部，
     * 把窗口暴露时间从 N×0.25s 压到 0.25s。
     */
    static String freezeMany(String[] pkgs, boolean disable) {
        detect();
        if (pkgs == null || pkgs.length == 0) return Res.err(Res.INVALID, "没有选中应用");
        StringBuilder list = new StringBuilder();
        int n = 0;
        for (String p : pkgs) {
            if (p == null) continue;
            p = p.trim();
            if (p.isEmpty() || p.contains(" ") || p.contains("/") || p.contains("'") || p.contains(";")) continue;
            list.append(' ').append(p);
            n++;
        }
        if (n == 0) return Res.err(Res.INVALID, "包名非法");
        String action = disable ? "disable-user" : "enable";

        if (!pmBlocked()) {
            String out = Root.su("for p in" + list + "; do pm " + action + " --user 0 $p 2>&1 | tail -1; done; echo \"__RC=0\"", 30000);
            return (out.contains("__RC=0") ? "ok" : "err") + "\u0001批量" + (disable ? "冻结" : "启用")
                    + " " + n + " 个（pm 直连）\n" + out.replace("__RC=0", "").trim();
        }

        String win = Root.su("O=$(getenforce); setenforce 0 2>/dev/null; "
                + "for p in" + list + "; do pm " + action + " --user 0 $p 2>&1 | tail -1; done; "
                + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__SE=$(getenforce)\"", 40000);
        int okCount = countOccurrences(win, "new state");
        boolean escaped = win.contains("__SE=Permissive");
        String clean = win.replaceAll("__SE=\\w+", "").trim();
        return (okCount > 0 ? "ok" : "err") + "\u0001SELinux 窗口内处理 " + n + " 个，成功 " + okCount
                + (escaped ? "（警告：SELinux 未恢复）" : "") + "\n" + clean;
    }

    private static int countOccurrences(String s, String sub) {
        int c = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { c++; i += sub.length(); }
        return c;
    }

    /** 各家可用的冻结工具（本 ROM 拦 pm 时给用户指明路） */
    static final String[][] FREEZE_TOOLS = {
        {"NoActive", "cn.myflv.noactive"},
        {"冰箱 IceBox", "com.catchingnow.icebox"},
        {"小黑屋", "web1n.stopapp"},
        {"Shizuku", "moe.shizuku.privileged.api"},
    };

    /** 已安装的第三方冻结工具 */
    static org.json.JSONArray installedFreezeTools() {
        org.json.JSONArray arr = new org.json.JSONArray();
        android.app.Activity a = MainActivity.self;
        if (a == null) return arr;
        for (String[] t : FREEZE_TOOLS) {
            String v = Env.ver(a, t[1]);
            if (v != null && !v.isEmpty()) {
                try {
                    arr.put(new org.json.JSONObject().put("name", t[0]).put("pkg", t[1]).put("ver", v));
                } catch (Exception ignored) {}
            }
        }
        return arr;
    }

    /**
     * 冻结 / 解冻应用。
     *
     * 顺序：pm → cmd package → 报告真实原因并给出本 ROM 可用的工具。
     * HyperOS / ColorOS 把 package 服务的 binder 调用挡在 root 域之外，
     * 这两条路都会失败，此时不假装成功，而是告诉用户该用什么。
     */
    static String freeze(String pkg, boolean disable) {
        detect();
        if (pkg == null || pkg.isEmpty() || pkg.contains(" ") || pkg.contains("/"))
            return Res.err(Res.INVALID, "包名非法");

        String action = disable ? "disable-user" : "enable";
        String out = Root.su("pm " + action + " --user 0 " + pkg + " 2>&1");
        String low = out.toLowerCase();
        if (low.contains("new state") || low.contains("disabled-user")
                || (low.contains("enabled") && !low.contains("error"))) {
            return "ok\u0001" + out.trim();
        }

        // 降级 1：cmd package（部分 ROM 只拦 pm）
        String out2 = Root.su("cmd package set-enabled-setting " + pkg + " "
                + (disable ? "disabled-user" : "default") + " --user 0 2>&1");
        String low2 = out2.toLowerCase();
        if (!low2.contains("failed") && !low2.contains("error") && !low2.contains("exception")) {
            return "ok\u0001cmd package 生效";
        }

        // 降级 2：SELinux 窗口。
        // 实测：u:r:ksu:s0 调 package 服务被 SELinux 拒，permissive 下 pm 立刻可用。
        // 整个动作放在同一条 su 命令里，无论 pm 成败都一定会把 SELinux 恢复原状。
        String win = Root.su(
                "O=$(getenforce); setenforce 0 2>/dev/null; "
              + "R=$(pm " + action + " --user 0 " + pkg + " 2>&1); "
              + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
              + "echo \"__OUT=$R\"; echo \"__SE=$(getenforce)\"", 25000);
        String wl = win.toLowerCase();
        if (wl.contains("new state") || wl.contains("disabled-user")
                || (wl.contains("enabled") && !wl.contains("failure") && !wl.contains("error"))) {
            boolean stillPer = win.contains("__SE=Permissive");
            return "ok\u0001SELinux 窗口内完成" + (stillPer ? "（警告：SELinux 未恢复，请检查）" : "");
        }

        // 都失败：给出可执行建议
        org.json.JSONArray tools = installedFreezeTools();
        StringBuilder tip = new StringBuilder();
        tip.append(vendorLabel).append(" 把 package 服务挡住了（root 域无法调用）");
        if (tools.length() > 0) {
            tip.append("，本机可用：");
            for (int i = 0; i < tools.length(); i++) {
                try {
                    if (i > 0) tip.append(" / ");
                    tip.append(tools.optJSONObject(i).optString("name"));
                } catch (Exception ignored) {}
            }
        } else {
            tip.append("，建议装 NoActive 或冰箱（用它们冻结才有持久效果）");
        }
        return Res.err(Res.ROM_BLOCKED, tip.toString(), "pm 与 cmd package 均返回失败");
    }

    /** 强制重测 pm 拦截状态（清掉 24 小时缓存） */
    static synchronized void reset() {
        checkedPm = false;
        pmRestricted = false;
        android.content.SharedPreferences p = prefs();
        if (p != null) p.edit().remove("pm_blocked").remove("pm_at").apply();
    }

    static JSONObject report() {
        detect();
        JSONObject o = new JSONObject();
        try {
            o.put("vendor", vendor);
            o.put("vendorLabel", vendorLabel);
            o.put("rom", romName);
            o.put("romVersion", romVersion);
            o.put("blockBy", blockBy);
            o.put("pmBlocked", pmBlocked());
            o.put("ab", !Root.sh("getprop ro.boot.slot_suffix").trim().isEmpty());
            o.put("sdk", Build.VERSION.SDK_INT);
        } catch (Exception ignored) {}
        return o;
    }
}
