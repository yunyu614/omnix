package com.dsh.modrepo;

import android.app.Activity;
import android.os.Build;
import org.json.JSONArray;
import java.util.List;
import org.json.JSONObject;

/**
 * ROM / 厂商适配层。
 *
 * 两件事：
 * 1. 认出跑的是哪家 ROM（HyperOS / ColorOS / OriginOS / MagicOS / OneUI / Flyme / AOSP…），
 *    后面的系统操作按厂商走不同路径；
 * 2. 把差异收口：pm 是否被拦、分区节点在哪、冻结用哪条通道。
 */
final class Rom {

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

    static String vendor = null;
    static String vendorLabel = "";
    static String romName = "";
    static String romVersion = "";
    static String blockBy = "/dev/block/by-name";

    private static boolean pmBlocked = false;
    private static boolean pmChecked = false;

    private Rom() {}

    /* ---------------- 识别 ---------------- */

    /**
     * 一次 getprop 取全部键。
     * 旧实现每个键起一个 shell，光识别 ROM 就要 15 个进程，冷启动能占掉几百毫秒。
     */
    private static String[] props(String... keys) {
        StringBuilder cmd = new StringBuilder();
        for (String k : keys) cmd.append("getprop ").append(k).append("; ");
        String out = Shell.sh(cmd.toString()).out;
        String[] lines = out.split("\n", -1);
        String[] vals = new String[keys.length];
        for (int i = 0; i < keys.length; i++) vals[i] = i < lines.length ? lines[i].trim() : "";
        return vals;
    }

    static synchronized void detect() {
        if (vendor != null) return;

        String[] p = props(
                "ro.miui.ui.version.name", "ro.mi.os.version.name", "ro.mi.os.version.incremental",
                "ro.build.version.oplusrom", "ro.build.version.opporom", "ro.build.version.realmeui",
                "ro.vivo.os.version", "ro.vivo.os.name", "ro.iqoo.os.version",
                "ro.build.version.magic", "ro.build.version.emui", "hw_sc.build.platform.version",
                "ro.build.version.oneui", "ro.build.version.sem", "ro.flyme.version",
                "ro.build.nubia.rom.name");
        String miui = p[0], hyper = p[1], hyperInc = p[2];
        String oplus = p[3], coloros = p[4], realme = p[5];
        String vivoOs = p[6], vivoName = p[7], iqoo = p[8];
        String magic = p[9], emui = p[10], harmony = p[11];
        String oneui = p[12], sem = p[13], flyme = p[14], nubia = p[15];

        String brand = lower(Build.BRAND);
        String mfr = lower(Build.MANUFACTURER);

        if (!hyper.isEmpty() || contains(brand, "xiaomi") || contains(brand, "redmi")
                || contains(brand, "poco") || contains(mfr, "xiaomi")) {
            vendor = V_XIAOMI; vendorLabel = "小米";
            if (!hyper.isEmpty()) {
                romVersion = hyper;
                String num = hyper.startsWith("OS") ? hyper.substring(2) : hyper;
                romName = "HyperOS " + num + (hyperInc.isEmpty() ? "" : " (" + hyperInc + ")");
            } else if (!miui.isEmpty()) {
                romVersion = miui; romName = "MIUI " + miui;
            } else romName = "MIUI/HyperOS";
        } else if (!coloros.isEmpty() || !oplus.isEmpty() || !realme.isEmpty()
                || contains(brand, "oppo") || contains(brand, "oneplus") || contains(brand, "realme")
                || contains(mfr, "oppo") || contains(mfr, "oneplus") || contains(mfr, "realme")) {
            vendor = V_OPPO;
            vendorLabel = contains(brand, "oneplus") ? "一加" : contains(brand, "realme") ? "真我" : "OPPO";
            romVersion = !coloros.isEmpty() ? coloros : !realme.isEmpty() ? realme : oplus;
            romName = (!coloros.isEmpty() ? "ColorOS " : !realme.isEmpty() ? "realme UI " : "OPlus ROM ") + romVersion;
        } else if (!vivoOs.isEmpty() || !iqoo.isEmpty() || contains(brand, "vivo") || contains(brand, "iqoo")) {
            vendor = V_VIVO;
            vendorLabel = contains(brand, "iqoo") ? "iQOO" : "vivo";
            romVersion = !iqoo.isEmpty() ? iqoo : vivoOs;
            romName = (vivoName.isEmpty() ? "OriginOS" : vivoName) + (romVersion.isEmpty() ? "" : " " + romVersion);
        } else if (!magic.isEmpty() || contains(brand, "honor")) {
            vendor = V_HONOR; vendorLabel = "荣耀";
            romVersion = magic; romName = "MagicOS " + magic;
        } else if (!emui.isEmpty() || !harmony.isEmpty() || contains(brand, "huawei")) {
            vendor = V_HUAWEI; vendorLabel = "华为";
            romVersion = !emui.isEmpty() ? emui : harmony;
            romName = (!harmony.isEmpty() ? "HarmonyOS " : "EMUI ") + romVersion;
        } else if (!oneui.isEmpty() || !sem.isEmpty() || contains(brand, "samsung")) {
            vendor = V_SAMSUNG; vendorLabel = "三星";
            romVersion = !oneui.isEmpty() ? oneui : sem;
            romName = "One UI " + romVersion;
        } else if (!flyme.isEmpty() || contains(brand, "meizu")) {
            vendor = V_MEIZU; vendorLabel = "魅族";
            romVersion = flyme; romName = "Flyme " + flyme;
        } else if (contains(brand, "motorola") || contains(mfr, "motorola")) {
            vendor = V_MOTO; vendorLabel = "摩托罗拉"; romName = "MyUX";
        } else if (contains(brand, "nothing")) {
            vendor = V_NOTHING; vendorLabel = "Nothing"; romName = "Nothing OS";
        } else if (!nubia.isEmpty() || contains(brand, "nubia") || contains(brand, "zte")) {
            vendor = V_NUBIA; vendorLabel = "努比亚"; romVersion = nubia; romName = nubia;
        } else if (contains(brand, "google")) {
            vendor = V_GOOGLE; vendorLabel = "Google"; romName = "Pixel UI";
        } else {
            vendor = V_AOSP; vendorLabel = "原生"; romName = "AOSP";
        }

        // 分区节点目录由 SysInfo.blockDir() 在 root 下解析后回填（普通应用域看不到 /dev/block）
    }

    /* ---------------- pm 拦截检测 ---------------- */

    /** 24 小时缓存：ColorOS / HyperOS 上 root 跑 pm 会返回 Failed transaction */
    static synchronized boolean pmBlocked(Activity a) {
        if (pmChecked) return pmBlocked;
        pmChecked = true;
        if (a != null) {
            long at = Cfg.num(a, "pm.at", 0);
            if (System.currentTimeMillis() - at < 24 * 3600 * 1000L) {
                pmBlocked = Cfg.flag(a, "pm.blocked");
                return pmBlocked;
            }
        }
        Shell.Run r = Shell.su("pm list packages 2>&1 | head -3", 10000);
        String out = r.out;
        pmBlocked = out.contains("Failed transaction") || out.contains("Error:")
                || out.contains("Unknown command") || out.trim().isEmpty();
        if (a != null) {
            Cfg.setFlag(a, "pm.blocked", pmBlocked);
            Cfg.setNum(a, "pm.at", System.currentTimeMillis());
        }
        return pmBlocked;
    }

    static synchronized void resetPm(Activity a) {
        pmChecked = false;
        if (a != null) {
            Cfg.del(a, "pm.blocked");
            Cfg.setNum(a, "pm.at", 0);
        }
    }

    /* ---------------- 冻结 ---------------- */

    /** 本机已装的第三方冻结工具（pm 被拦时给用户指路） */
    static final String[][] FREEZE_TOOLS = {
        {"NoActive", "cn.myflv.noactive"},
        {"冰箱 IceBox", "com.catchingnow.icebox"},
        {"小黑屋", "web1n.stopapp"},
        {"Shizuku", "moe.shizuku.privileged.api"},
    };

    static JSONArray installedTools(Activity a) {
        JSONArray arr = new JSONArray();
        if (a == null) return arr;
        for (String[] t : FREEZE_TOOLS) {
            String v = Env.version(a, t[1]);
            if (!v.isEmpty()) {
                try { arr.put(new JSONObject().put("name", t[0]).put("pkg", t[1]).put("ver", v)); }
                catch (Exception ignored) {}
            }
        }
        return arr;
    }

    static boolean validPkg(String pkg) {
        return pkg != null && !pkg.isEmpty() && pkg.length() < 128
                && !pkg.contains(" ") && !pkg.contains("/") && !pkg.contains("'")
                && !pkg.contains(";") && !pkg.contains("..");
    }

    /**
     * 冻结 / 启用单个应用。
     *
     * 顺序：pm → cmd package → SELinux 窗口 → 报告真实原因并给出本机可用工具。
     * HyperOS / ColorOS 把 package 服务的 binder 调用挡在 root 域外，
     * 这两条都会失败，此时不假装成功。
     */
    static String freeze(Activity a, String pkg, boolean disable) {
        detect();
        if (!validPkg(pkg)) return Res.err(Res.INVALID, "包名非法");

        // 按本机策略逐条尝试（HyperOS/KSU 直接进窗口，Samsung 带 --user 0…）
        StringBuilder tried = new StringBuilder();
        for (String ch : Adapt.freezeChannels(a)) {
            String cmd = Adapt.freezeCmd(ch, pkg, disable);
            if (cmd == null) continue;
            Shell.Run r = Shell.su(cmd, 30000);
            tried.append(Adapt.channelLabel(ch)).append(": ").append(r.out.trim()).append('\n');
            if (isFreezeOk(r.out, disable)) {
                boolean permissive = "Permissive".equalsIgnoreCase(Shell.sh("getenforce").out.trim());
                String how = Adapt.channelLabel(ch);
                if (Adapt.CH_WINDOW.equals(ch) && permissive)
                    return Res.ok("SELinux 窗口内完成（警告：SELinux 未恢复，请检查）");
                return Res.ok(Adapt.CH_PM.equals(ch) ? r.out.trim() : how + " 生效");
            }
        }

        // 全失败：说清楚原因，并给出本机可用的替代工具
        JSONArray tools = installedTools(a);
        StringBuilder tip = new StringBuilder();
        tip.append(vendorLabel).append(" 把 package 服务挡住了（root 域无法调用）");
        if (tools.length() > 0) {
            tip.append("，本机可用：");
            for (int i = 0; i < tools.length(); i++) {
                if (i > 0) tip.append(" / ");
                tip.append(tools.optJSONObject(i).optString("name"));
            }
        } else {
            tip.append("，建议装 NoActive 或冰箱（用它们冻结才有持久效果）");
        }
        return Res.err(Res.ROM_BLOCKED, tip.toString(), tried.toString().trim());
    }

    private static boolean isFreezeOk(String out, boolean disable) {
        String l = lower(out);
        if (l.contains("failed transaction") || l.contains("error") || l.contains("exception")
                || l.contains("unknown command") || l.contains("not found")) return false;
        if (disable) return l.contains("new state") || l.contains("disabled-user");
        return l.contains("new state") || (l.contains("enabled") && !l.contains("failure"));
    }

    /**
     * 批量冻结：能 pm 就一条命令做完；被拦则只开一次 SELinux 窗口，
     * 把暴露时间从 N×0.25s 压到 0.25s。
     */
    static String freezeMany(Activity a, String[] pkgs, boolean disable) {
        detect();
        if (pkgs == null || pkgs.length == 0) return Res.err(Res.INVALID, "没有选中应用");
        StringBuilder list = new StringBuilder();
        int n = 0;
        for (String p : pkgs) {
            if (p == null) continue;
            p = p.trim();
            if (!validPkg(p)) continue;
            list.append(' ').append(p);
            n++;
        }
        if (n == 0) return Res.err(Res.INVALID, "包名非法");
        String action = disable ? "disable-user" : "enable";
        String loop = "for p in" + list + "; do echo \"@$p\"; pm " + action + " --user 0 $p 2>&1; done";

        // 批量只走一条通道：按策略取第一条能用的，避免 N 个应用 × M 条通道
        List<String> channels = Adapt.freezeChannels(a);
        String channel = channels.isEmpty() ? Adapt.CH_PM : channels.get(0);

        if (Adapt.CH_WINDOW.equals(channel)) {
            Shell.Run r = Shell.su("O=$(getenforce); setenforce 0 2>/dev/null; "
                    + loop + "; "
                    + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                    + "echo \"@__SE=$(getenforce)\"", 60000);
            String out = r.out;
            boolean escaped = out.contains("__SE=Permissive");
            return batchResult(out.replaceAll("@__SE=\\w+", ""), n, disable,
                    "SELinux 窗口" + (escaped ? "（警告：SELinux 未恢复）" : ""));
        }
        if (Adapt.CH_CMD.equals(channel)) {
            StringBuilder c = new StringBuilder("for p in" + list + "; do echo \"@$p\"; "
                    + "cmd package set-enabled-setting $p "
                    + (disable ? "disabled-user" : "default") + " --user 0 2>&1; done");
            Shell.Run r = Shell.su(c.toString(), 40000);
            return batchResult(r.out, n, disable, "cmd package");
        }
        Shell.Run r = Shell.su(loop, 40000);
        return batchResult(r.out, n, disable, "pm 直连");
    }

    private static String batchResult(String out, int n, boolean disable, String channel) {
        int ok = 0;
        for (String line : out.split("\n")) {
            String l = lower(line);
            if (l.contains("new state") || l.contains("disabled-user")
                    || (l.contains("enabled") && !l.contains("failure"))) ok++;
        }
        if (ok > n) ok = n;
        String head = "批量" + (disable ? "冻结" : "启用") + " " + n + " 个（" + channel + "），成功 " + ok;
        return (ok > 0 ? "ok" : "err") + "\u0001" + head + "\n" + out.replaceAll("(?m)^@.*$", "").trim()
                + "\u0001\u0001" + (ok > 0 ? Res.OK : Res.ROM_BLOCKED);
    }

    /* ---------------- 报告 ---------------- */

    static JSONObject report(Activity a) {
        detect();
        JSONObject o = new JSONObject();
        try {
            o.put("vendor", vendor);
            o.put("vendorLabel", vendorLabel);
            o.put("rom", romName);
            o.put("romVersion", romVersion);
            o.put("blockBy", blockBy);
            o.put("pmBlocked", pmBlocked(a));
            o.put("ab", !Shell.sh("getprop ro.boot.slot_suffix").out.trim().isEmpty());
            o.put("sdk", Build.VERSION.SDK_INT);
        } catch (Exception ignored) {}
        return o;
    }

    /* ---------------- 小工具 ---------------- */

    private static String lower(String s) { return s == null ? "" : s.toLowerCase(); }

    private static boolean contains(String s, String sub) { return s != null && s.contains(sub); }
}
