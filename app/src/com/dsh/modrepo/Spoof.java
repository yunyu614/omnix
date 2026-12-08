package com.dsh.modrepo;

import org.json.JSONObject;

/**
 * 机型伪装：读写系统属性（resetprop），首次修改前备份原值，可一键还原。
 *
 * 读值走 `printf '%s\t%s\n'`，不用 `echo key=$(...)`：
 * 后者在分号之后 command substitution 的输出会被丢掉，读回来全是空值。
 */
final class Spoof {

    private static final String DIR = "/data/adb/omnix";
    private static final String BAK = DIR + "/spoof-backup.json";

    static final String[] KEYS = {
        "ro.product.brand", "ro.product.model", "ro.product.device",
        "ro.product.manufacturer", "ro.product.name", "ro.product.board",
        "ro.build.fingerprint", "ro.build.display.id", "ro.build.description",
        "ro.build.version.incremental", "ro.system.build.version.incremental",
        "ro.board.platform", "ro.soc.model", "ro.product.marketname"
    };

    /** resetprop 调用前缀：KSU 自带一份，Magisk 走 PATH */
    private static final String RP =
            "P=/data/adb/ksu/bin/resetprop; [ -x \"$P\" ] || P=/data/adb/magisk/resetprop; "
          + "[ -x \"$P\" ] || P=resetprop; ";

    private Spoof() {}

    /* ---------------- 读 ---------------- */

    /** 当前属性值（一条 shell 取全部） */
    static String props() {
        JSONObject o = new JSONObject();
        StringBuilder cmd = new StringBuilder(RP);
        for (String k : KEYS) {
            cmd.append("printf '%s\\t%s\\n' ").append(Shell.q(k))
               .append(" \"$($P ").append(k).append(" 2>/dev/null)\"; ");
        }
        for (String line : Shell.su(cmd.toString(), 25000).out.split("\n")) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String key = line.substring(0, t).trim();
            String val = line.substring(t + 1).trim();
            if (key.isEmpty()) continue;
            try { o.put(key, val); } catch (Exception ignored) {}
        }
        return o.toString();
    }

    static boolean masked() {
        return Shell.su("[ -f " + BAK + " ] && echo 1", 8000).has("1");
    }

    /** resetprop 是否可用（决定伪装能不能做） */
    static boolean toolAvailable() {
        return Shell.su(RP + "command -v \"$P\" >/dev/null 2>&1 && echo 1 || "
                + "([ -x \"$P\" ] && echo 1)", 8000).has("1");
    }

    /* ---------------- 写 ---------------- */

    /** 写入伪装属性；第一次写入前把原始值存到备份文件 */
    static String apply(String json) {
        try {
            JSONObject want = new JSONObject(json);
            if (!toolAvailable())
                return Res.err(Res.UNSUPPORTED, "找不到 resetprop，无法写系统属性\n"
                        + "请确认 root 后端完整（Magisk / KernelSU 自带 resetprop）");

            boolean first = !masked();
            if (first) {
                String bak = props();
                Shell.Run w = Shell.su("mkdir -p " + DIR + " && printf '%s' " + Shell.q(bak)
                        + " > " + BAK + " && chmod 600 " + BAK, 20000);
                if (!w.ok()) return Res.err(Res.NO_PERM, "无法保存原值备份，已中止（避免还原不了）", w.out);
            }

            StringBuilder cmd = new StringBuilder(RP);
            int n = 0;
            for (String k : KEYS) {
                if (!want.has(k)) continue;
                String v = want.optString(k, "").trim();
                if (v.isEmpty()) continue;
                cmd.append("$P ").append(k).append(' ').append(Shell.q(v)).append("; ");
                n++;
            }
            if (n == 0) return Res.err(Res.INVALID, "没有填任何参数");

            Shell.Run r = Shell.su(cmd.toString(), 30000);
            String low = r.out == null ? "" : r.out.toLowerCase();
            if (low.contains("not found") || low.contains("inaccessible"))
                return Res.err(Res.UNSUPPORTED, "resetprop 执行失败", r.out);

            // 回读校验：按实际值比对，而不是只看命令是否返回 0
            JSONObject now = new JSONObject(props());
            int ok = 0, total = 0;
            StringBuilder miss = new StringBuilder();
            for (String k : KEYS) {
                if (!want.has(k) || want.optString(k, "").trim().isEmpty()) continue;
                total++;
                if (want.optString(k).trim().equals(now.optString(k))) ok++;
                else miss.append(k.replace("ro.", "")).append(' ');
            }
            if (ok == 0) {
                return Res.err(Res.UNSUPPORTED,
                        "写入未生效：属性值没有变化\n"
                        + "部分 ROM 会拦截 ro.* 属性写入，或该属性被 bootloader 锁定",
                        r.out);
            }
            return Res.ok("已写入 " + ok + "/" + total + " 项属性"
                    + (miss.length() > 0 ? "\n未生效：" + miss.toString().trim() : "")
                    + "\n重启后由模块决定是否保留");
        } catch (Exception e) {
            return Res.err(Res.INVALID, "参数解析失败：" + e.getMessage());
        }
    }

    /** 还原为备份的原始值 */
    static String restore() {
        String raw = Shell.su("cat " + BAK + " 2>/dev/null", 15000).out.trim();
        if (raw.isEmpty()) return Res.err(Res.NOT_FOUND, "没有找到伪装备份");
        try {
            JSONObject bak = new JSONObject(raw);
            StringBuilder cmd = new StringBuilder(RP);
            for (String k : KEYS) {
                String v = bak.optString(k, "");
                if (v.isEmpty()) cmd.append("$P --delete ").append(k).append(" 2>/dev/null; ");
                else cmd.append("$P ").append(k).append(' ').append(Shell.q(v)).append("; ");
            }
            Shell.Run r = Shell.su(cmd.toString(), 30000);
            if (!r.ok()) return Res.err(Res.NO_PERM, "还原时出错", r.out);
            Shell.su("rm -f " + BAK, 8000);
            return Res.ok("已还原原始属性", r.out);
        } catch (Exception e) {
            return Res.err(Res.INVALID, "备份文件解析失败");
        }
    }
}
