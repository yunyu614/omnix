package com.dsh.modrepo;

import android.app.Activity;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 机型 / 管理器适配策略。
 *
 * 前面几层各自只知道自己那点事：Rom 认厂商、Root 认后端。真到要动手时，
 * 「这台机该用哪条命令」是两者相乘的结果——比如 HyperOS + KernelSU 要走
 * SELinux 窗口，而 Samsung + Magisk 只要加 --user 0 就行。
 *
 * 这里把这份组合收成一张策略表，操作层只问策略要命令，不再各自 if-else；
 * 同时记住本机踩过的坑（quirks），在界面上直接说清楚为什么这么走。
 */
final class Adapt {

    /* ---------------- 冻结通道 ---------------- */

    static final String CH_PM = "pm";
    static final String CH_CMD = "cmd";
    static final String CH_WINDOW = "window";
    static final String CH_TOOL = "tool";      // 系统层面禁止，只能靠第三方工具

    static final String CFG_OVERRIDE = "freeze.channel";

    private Adapt() {}

    /* ---------------- 冻结 ---------------- */

    /**
     * 本机冻结的尝试顺序。
     * override 非空时只走这一条（设置里手动指定），用于自动判断不准的 ROM。
     */
    static List<String> freezeChannels(Activity a) {
        Rom.detect();
        List<String> order = new ArrayList<String>();

        String override = a == null ? "" : Cfg.get(a, CFG_OVERRIDE, "auto");
        if (!"auto".equals(override) && !override.isEmpty()) {
            order.add(override);
            return order;
        }

        boolean blocked = Rom.pmBlocked(a);
        String v = Rom.vendor;

        if (Rom.V_HUAWEI.equals(v)) {
            // EMUI / HarmonyOS 的 package 服务对 root 域整体关闭
            order.add(CH_TOOL);
            return order;
        }
        if (!blocked) {
            order.add(CH_PM);
            order.add(CH_CMD);
            order.add(CH_WINDOW);
            return order;
        }
        // 已知会拦的厂商：直接进窗口，少两次必然失败的尝试
        if (Rom.V_XIAOMI.equals(v) || Rom.V_OPPO.equals(v) || Rom.V_VIVO.equals(v)
                || Rom.V_HONOR.equals(v)) {
            order.add(CH_WINDOW);
            order.add(CH_CMD);
            return order;
        }
        order.add(CH_CMD);
        order.add(CH_WINDOW);
        return order;
    }

    /** 单条通道对应的 shell 片段；返回 null 表示该通道不能用命令完成 */
    static String freezeCmd(String channel, String pkg, boolean disable) {
        String action = disable ? "disable-user" : "enable";
        if (CH_PM.equals(channel)) return "pm " + action + " --user 0 " + pkg + " 2>&1";
        if (CH_CMD.equals(channel))
            return "cmd package set-enabled-setting " + pkg + " "
                    + (disable ? "disabled-user" : "default") + " --user 0 2>&1";
        if (CH_WINDOW.equals(channel))
            return "O=$(getenforce); setenforce 0 2>/dev/null; "
                    + "pm " + action + " --user 0 " + pkg + " 2>&1; "
                    + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null";
        return null;
    }

    static String channelLabel(String ch) {
        if (CH_PM.equals(ch)) return "pm 直连";
        if (CH_CMD.equals(ch)) return "cmd package";
        if (CH_WINDOW.equals(ch)) return "SELinux 窗口";
        if (CH_TOOL.equals(ch)) return "第三方工具";
        return ch;
    }

    /* ---------------- 管理器命令 ---------------- */

    /** 装模块命令（按后端挑 CLI，缺失时返回 null 由调用方兜底） */
    static String installCmd(Activity a, String quotedZip) {
        Root.detect(a);
        if (Root.kind == Root.MAGISK && !Root.magisk.isEmpty())
            return Root.magisk + " --install-module " + quotedZip;
        if (Root.kind == Root.KSU && !Root.ksud.isEmpty())
            return Root.ksud + " module install " + quotedZip;
        if (Root.kind == Root.APATCH && !Root.apd.isEmpty())
            return Root.apd + " module install " + quotedZip;
        return null;
    }

    static String uninstallCmd(Activity a, String quotedId) {
        Root.detect(a);
        if (Root.kind == Root.KSU && !Root.ksud.isEmpty())
            return Root.ksud + " module uninstall " + quotedId + " 2>&1";
        if (Root.kind == Root.MAGISK && !Root.magisk.isEmpty())
            return Root.magisk + " --remove-modules -n " + quotedId + " 2>&1";
        if (Root.kind == Root.APATCH && !Root.apd.isEmpty())
            return Root.apd + " module uninstall " + quotedId + " 2>&1";
        return null;
    }

    /**
     * ksud 3.x 起移除了 `module action` 子命令，action 只能直接跑 action.sh。
     * 这里只回答「能不能用 ksud action 兜底」。
     */
    static boolean ksudActionAvailable(Activity a) {
        Root.detect(a);
        if (Root.kind != Root.KSU || Root.ksud.isEmpty()) return false;
        String ver = Root.version == null ? "" : Root.version.replaceAll("[^0-9.]", "");
        if (ver.isEmpty()) return false;
        try {
            String[] p = ver.split("\\.");
            int major = Integer.parseInt(p[0]);
            return major < 3;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------------- 机型特征 ---------------- */

    /** 本机命中的适配项（给界面看的说明，不是配置） */
    static JSONArray quirks(Activity a) {
        Rom.detect();
        Root.detect(a);
        JSONArray arr = new JSONArray();
        String v = Rom.vendor;

        add(arr, Rom.V_XIAOMI.equals(v),
                "HyperOS / MIUI：pm 被挡在 ksu 域外，冻结走 SELinux 窗口");
        add(arr, Rom.V_OPPO.equals(v), "ColorOS / OPPO 系：package 服务拦截 root 调用");
        add(arr, Rom.V_VIVO.equals(v), "OriginOS / vivo 系：package 服务拦截 root 调用");
        add(arr, Rom.V_HONOR.equals(v), "MagicOS：package 服务拦截 root 调用");
        add(arr, Rom.V_HUAWEI.equals(v), "EMUI / HarmonyOS：系统禁止冻结，建议用 NoActive");
        add(arr, Rom.V_SAMSUNG.equals(v), "One UI：pm 需带 --user 0");
        add(arr, Rom.V_MEIZU.equals(v), "Flyme：pm 直连可用");

        add(arr, Rom.pmBlocked(a), "本机 pm 直连不可用，已自动降级");
        add(arr, !Rom.blockBy.startsWith("/dev/block/by-name"),
                "分区节点不在标准路径：" + Rom.blockBy);

        String slot = Shell.sh("getprop ro.boot.slot_suffix").out.trim();
        add(arr, !slot.isEmpty(), "A/B 设备（当前槽 " + slot.replace("_", "").toUpperCase() + "）");
        add(arr, slot.isEmpty(), "单槽设备（无 A/B）");

        add(arr, Root.kind == Root.KSU, "KernelSU 系：模块操作用 ksud");
        add(arr, Root.kind == Root.MAGISK, "Magisk：模块操作用 magisk --install-module");
        add(arr, Root.kind == Root.APATCH, "APatch：模块操作用 apd");
        add(arr, Root.kind == Root.KSU && Root.ksud.isEmpty(),
                "找到 KernelSU 目录但缺少 ksud，装模块将走解压兜底");

        String sdk = String.valueOf(Build.VERSION.SDK_INT);
        add(arr, Build.VERSION.SDK_INT >= 33, "Android " + sdk + "：通知与存储权限按新模型处理");

        return arr;
    }

    private static void add(JSONArray arr, boolean hit, String text) {
        if (!hit) return;
        try { arr.put(text); } catch (Exception ignored) {}
    }

    /* ---------------- 总览 ---------------- */

    static String report(Activity a) {
        Rom.detect();
        Root.detect(a);
        JSONObject o = new JSONObject();
        try {
            o.put("vendor", Rom.vendor);
            o.put("vendorLabel", Rom.vendorLabel);
            o.put("rom", Rom.romName);
            o.put("backend", Root.name);
            o.put("backendKind", Root.kind == Root.MAGISK ? "magisk"
                    : Root.kind == Root.KSU ? "ksu"
                    : Root.kind == Root.APATCH ? "apatch" : "none");
            o.put("cli", Root.cliList());
            o.put("managerPkg", Root.mgrPkg);

            List<String> ch = freezeChannels(a);
            JSONArray chArr = new JSONArray();
            for (String c : ch) chArr.put(channelLabel(c));
            o.put("freezeOrder", chArr);
            o.put("freezeOverride", a == null ? "auto" : Cfg.get(a, CFG_OVERRIDE, "auto"));

            o.put("install", installCmd(a, "<zip>") == null ? "解压到 /data/adb/modules"
                    : installCmd(a, "<zip>").replace("'<zip>'", "<zip>").replace("<zip>", "<zip>"));
            o.put("uninstall", uninstallCmd(a, "<id>") == null ? "删除模块目录"
                    : uninstallCmd(a, "<id>").replace("'<id>'", "<id>").replace("<id>", "<id>"));
            o.put("ksudAction", ksudActionAvailable(a));
            o.put("partitionDir", Rom.blockBy);
            o.put("slot", slotName());
            o.put("ab", !slotName().isEmpty());
            o.put("pmBlocked", Rom.pmBlocked(a));
            o.put("quirks", quirks(a));
        } catch (Exception ignored) {}
        return o.toString();
    }

    private static String slotName() {
        return Shell.sh("getprop ro.boot.slot_suffix").out.trim().replace("_", "");
    }

    /* ---------------- 设置 ---------------- */

    static void setOverride(Activity a, String channel) {
        if (a == null) return;
        Cfg.set(a, CFG_OVERRIDE, channel == null || channel.isEmpty() ? "auto" : channel);
    }
}
