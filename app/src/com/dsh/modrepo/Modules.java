package com.dsh.modrepo;

import android.app.Activity;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 已安装模块：列表 / 开关 / action / 安装 / 卸载 / 批量。
 *
 * 与后端无关的部分（/data/adb/modules 目录、disable 标记）优先，
 * 各管理器的 CLI 只在必要时兜底，这样 KSU 的 fork 换名字也不影响主流程。
 */
final class Modules {

    static final String DIR = "/data/adb/modules";

    private Modules() {}

    /* ---------------- 列表 ---------------- */

    /** Root 模块（一次 su 取全，避免逐模块调用） */
    static JSONArray rootList() {
        JSONArray arr = new JSONArray();
        String cmd = "for d in " + DIR + "/*/; do "
                + "[ -d \"$d\" ] || continue; "
                + "id=${d%/}; id=${id##*/}; p=\"$d/module.prop\"; "
                + "n=$(sed -n 's/^name=//p' \"$p\" 2>/dev/null | head -1); "
                + "v=$(sed -n 's/^version=//p' \"$p\" 2>/dev/null | head -1); "
                + "vc=$(sed -n 's/^versionCode=//p' \"$p\" 2>/dev/null | head -1); "
                + "a=$(sed -n 's/^author=//p' \"$p\" 2>/dev/null | head -1); "
                + "ds=$(sed -n 's/^description=//p' \"$p\" 2>/dev/null | head -1); "
                + "sz=$(du -sk \"$d\" 2>/dev/null | cut -f1); "
                + "e=1; [ -f \"$d/disable\" ] && e=0; "
                + "r=0; [ -f \"$d/remove\" ] && r=1; "
                + "u=0; [ -d /data/adb/modules_update/$id ] && u=1; "
                + "w=0; [ -f \"$d/webroot/index.html\" ] && w=1; "
                + "ac=0; [ -f \"$d/action.sh\" ] && ac=1; "
                + "printf '%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\t%s\\n' "
                + "\"$id\" \"$n\" \"$v\" \"$vc\" \"$a\" \"$e\" \"$sz\" \"$r\" \"$w\" \"$ac\" \"$ds\" \"$u\"; "
                + "done 2>/dev/null";
        for (String line : Shell.su(cmd, 25000).out.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 10) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("kind", "root");
                o.put("id", f[0]);
                o.put("name", f[1].isEmpty() ? f[0] : f[1]);
                o.put("ver", f[2]);
                o.put("verCode", f[3]);
                o.put("author", f[4]);
                o.put("enabled", "1".equals(f[5]));
                o.put("size", f[6].isEmpty() ? "" : f[6] + " KB");
                // pending：已标记删除，或有新版被暂存在 modules_update 等重启
                o.put("pending", "1".equals(f[7]) || "1".equals(f.length > 11 ? f[11] : ""));
                o.put("webroot", "1".equals(f[8]));
                o.put("action", "1".equals(f[9]));
                o.put("desc", f.length > 10 ? f[10] : "");
                o.put("dir", DIR + "/" + f[0]);
                arr.put(o);
            } catch (Exception ignored) {}
        }
        return arr;
    }

    /**
     * Xposed / LSPosed 模块。
     *
     * 以 lspd 数据库里记录的 APK 路径为准；数据库读不到时退回
     * 「APK 自带 xposed 元数据」的判断。结果缓存 60 秒，列表刷新不至于每次都扫包。
     */
    private static JSONArray xpCache = null;
    private static long xpAt = 0;

    static synchronized JSONArray xposedList(Activity a, boolean force) {
        if (!force && xpCache != null && System.currentTimeMillis() - xpAt < 60000) return xpCache;
        JSONArray arr = new JSONArray();
        try {
            java.util.Set<String> paths = new java.util.HashSet<String>();
            // 直接对 sqlite 做二进制 grep：容器和部分 ROM 没有 strings，
            // 而且 LSPosed 不同版本的配置路径不一样，全部试一遍
            String dump = Shell.su(
                    "for f in /data/adb/lspd/config/modules_config.db "
                  + "/data/adb/modules/zygisk_lsposed/config/modules_config.db "
                  + "/data/adb/lspd/config/modules.db; do "
                  + "[ -f \"$f\" ] && grep -a -oE '/data/(app|priv-app)/[^ ]*\\.apk' \"$f\"; "
                  + "done | sort -u", 15000).out;
            for (String l : dump.split("\n")) {
                l = l.trim();
                if (!l.isEmpty()) paths.add(l);
            }

            android.content.pm.PackageManager pm = a.getPackageManager();
            for (android.content.pm.PackageInfo pi : pm.getInstalledPackages(0)) {
                android.content.pm.ApplicationInfo ai = pi.applicationInfo;
                if (ai == null || ai.sourceDir == null) continue;
                boolean hit = paths.contains(ai.sourceDir);
                if (!hit && ai.metaData != null) {
                    for (String k : ai.metaData.keySet()) {
                        if (k.toLowerCase().contains("xposed")) { hit = true; break; }
                    }
                }
                if (!hit) continue;
                JSONObject o = new JSONObject();
                o.put("kind", "xposed");
                o.put("id", pi.packageName);
                o.put("name", String.valueOf(pm.getApplicationLabel(ai)));
                o.put("ver", pi.versionName == null ? "" : pi.versionName);
                o.put("verCode", pi.versionCode);
                o.put("author", "");
                o.put("enabled", true);
                long sz = new File(ai.sourceDir).length();
                o.put("size", sz > 0 ? (sz / 1024) + " KB" : "");
                o.put("pending", false);
                o.put("webroot", false);
                o.put("action", false);
                o.put("desc", ai.metaData != null && ai.metaData.containsKey("xposeddescription")
                        ? String.valueOf(ai.metaData.get("xposeddescription")) : "");
                o.put("dir", ai.sourceDir);
                arr.put(o);
            }
        } catch (Exception ignored) {}
        xpCache = arr;
        xpAt = System.currentTimeMillis();
        return arr;
    }

    static void invalidateXposed() { xpCache = null; xpAt = 0; }

    /* ---------------- 开关 ---------------- */

    static String setEnabled(Activity a, String id, boolean on) {
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        Root.detect(a);
        String dir = DIR + "/" + id;
        String flag = dir + "/disable";

        // 普通应用域看不到 /data/adb，存在性判断必须走 su
        if (!Shell.su("[ -d " + Shell.q(dir) + " ] && echo 1", 8000).has("1")) {
            // APatch 部分版本只有 CLI
            if (Root.kind == Root.APATCH && !Root.bin.isEmpty()) {
                Shell.Run r = Shell.su(Root.bin + " module " + (on ? "enable " : "disable ") + Shell.q(id), 15000);
                return r.ok() ? Res.ok("已" + (on ? "启用" : "停用") + " " + id, r.out)
                              : Res.err(Res.guess(r.out), "操作失败", r.out);
            }
            return Res.err(Res.NOT_FOUND, "模块目录不存在");
        }
        Shell.Run r = on
                ? Shell.su("rm -f " + Shell.q(flag))
                : Shell.su("touch " + Shell.q(flag) + " && chmod 644 " + Shell.q(flag));
        if (!r.ok()) return Res.err(Res.NO_PERM, "写入标记失败", r.out);
        return Res.ok((on ? "已启用 " : "已停用 ") + id + "\n重启后完全生效");
    }

    static String batch(Activity a, String csv, boolean on) {
        if (csv == null || csv.trim().isEmpty()) return Res.err(Res.INVALID, "没有可操作的模块");
        int ok = 0, fail = 0;
        StringBuilder log = new StringBuilder();
        for (String id : csv.split(",")) {
            id = id.trim();
            if (id.isEmpty()) continue;
            String r = setEnabled(a, id, on);
            if (r.startsWith("ok")) ok++;
            else {
                fail++;
                int i = r.indexOf('\u0001');
                log.append(id).append(": ").append(i > 0 ? r.substring(i + 1) : r).append('\n');
            }
        }
        String head = (on ? "启用" : "停用") + " 成功 " + ok + " 个" + (fail > 0 ? "，失败 " + fail + " 个" : "");
        return (fail == 0 ? "ok" : "err") + "\u0001" + head + (log.length() > 0 ? "\n" + log : "")
                + "\u0001\u0001" + (fail == 0 ? Res.OK : Res.NO_PERM);
    }

    /* ---------------- action ---------------- */

    static String action(Activity a, String id) {
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        Root.detect(a);
        String dir = DIR + "/" + id;
        if (!Shell.su("[ -f " + Shell.q(dir + "/action.sh") + " ] && echo 1", 8000).has("1")) {
            // ksud 3 以前的版本还有 action 子命令
            if (Adapt.ksudActionAvailable(a)) {
                Shell.Run r = Shell.su(Root.ksud + " module action " + Shell.q(id), 90000);
                if (r.ok()) return Res.ok("动作已执行", r.out);
            }
            return Res.err(Res.NOT_FOUND, "该模块没有 action.sh");
        }
        Shell.Run r = Shell.su("cd " + Shell.q(dir) + " && sh action.sh 2>&1 | head -80", 90000);
        return r.ok() ? Res.ok("动作已执行", r.out)
                      : Res.err(Res.TIMEOUT, "执行失败", r.out);
    }

    /* ---------------- 安装 / 卸载 ---------------- */

    static String install(Activity a, String zip) {
        return install(a, zip, null);
    }

    /**
     * 装模块。sink 非空时实时把安装脚本的输出吐出去——有些模块会用音量键
     * 让用户选模式，界面要能跟着提示走。
     */
    static String install(Activity a, String zip, Shell.Sink sink) {
        if (zip == null || !new File(zip).isFile()) return Res.err(Res.NOT_FOUND, "文件不存在");
        Root.detect(a);
        String q = Shell.q(zip);
        java.util.List<String> tries = new java.util.ArrayList<String>();

        // 先按策略来，再把本机其它 CLI 也试一遍（双 root / 换过管理器的机器很常见）
        String primary = Adapt.installCmd(a, q);
        if (primary != null) tries.add(primary);

        if (!Root.ksud.isEmpty()) tries.add(Root.ksud + " module install " + q);
        if (!Root.magisk.isEmpty()) tries.add(Root.magisk + " --install-module " + q);
        if (!Root.apd.isEmpty()) tries.add(Root.apd + " module install " + q);
        if (tries.isEmpty()) {
            tries.add("ksud module install " + q);
            tries.add("magisk --install-module " + q);
            tries.add("apd module install " + q);
        }

        String log = "";
        for (String c : tries) {
            Shell.Run r = sink == null
                    ? Shell.su(c + " 2>&1", 180000)
                    : Shell.suStream(c + " 2>&1", 600000, sink);
            if (sink != null && Shell.consumeCancelled())
                return Res.err(Res.TIMEOUT, "已取消安装");
            log = r.out;
            if (r.ok() || r.has("installed") || r.has("success")) {
                return Res.ok("已刷入模块\n重启后生效", r.out);
            }
        }
        // 兜底：直接解压到 /data/adb/modules/<id>
        String manual = manualInstall(zip);
        if (manual != null) return Res.ok("已解压安装（管理器 CLI 不可用）\n重启后生效", manual);
        return Res.err(Res.UNSUPPORTED, log.isEmpty() ? "没有可用的模块安装后端" : "刷入失败", log);
    }

    private static String manualInstall(String zip) {
        Shell.Run r = Shell.su(
                "TMP=/data/local/tmp/omnix-inst; rm -rf $TMP; mkdir -p $TMP; "
              + "unzip -o " + Shell.q(zip) + " -d $TMP >/dev/null 2>&1 || exit 9; "
              + "ID=$(sed -n 's/^id=//p' $TMP/module.prop 2>/dev/null | head -1); "
              + "[ -z \"$ID\" ] && exit 8; "
              + "rm -rf " + DIR + "/$ID; mkdir -p " + DIR + "/$ID; "
              + "cp -af $TMP/. " + DIR + "/$ID/; "
              + "rm -rf $TMP; echo \"MANUAL_OK $ID\"", 90000);
        return r.has("MANUAL_OK") ? r.out : null;
    }

    static String uninstall(Activity a, String id, String kind) {
        if ("xposed".equals(kind)) {
            if (!safeId(id)) return Res.err(Res.INVALID, "包名非法");
            Shell.Run r = Shell.su("pm uninstall --user 0 " + Shell.q(id) + " 2>&1", 60000);
            boolean ok = r.has("success") || (r.ok() && !r.has("failure"));
            invalidateXposed();
            return ok ? Res.ok("已卸载 " + id, r.out) : Res.err(Res.ROM_BLOCKED, "卸载失败", r.out);
        }
        if (!safeId(id)) return Res.err(Res.INVALID, "模块 ID 非法");
        Root.detect(a);
        String cmd = Adapt.uninstallCmd(a, Shell.q(id));
        Shell.Run r = cmd != null
                ? Shell.su(cmd, 60000)
                : Shell.su("rm -rf " + Shell.q(DIR + "/" + id), 30000);

        if (!r.ok() && !Root.magisk.isEmpty() && Root.kind != Root.MAGISK) {
            Shell.Run m = Shell.su(Root.magisk + " --remove-modules -n " + Shell.q(id) + " 2>&1", 60000);
            if (m.ok()) return Res.ok("已卸载 " + id + "（magisk 兜底）", m.out);
        }

        if (r.ok()) return Res.ok("已卸载 " + id, r.out);
        Shell.Run fb = Shell.su("rm -rf " + Shell.q(DIR + "/" + id), 30000);
        if (fb.ok()) return Res.ok("已删除模块目录 " + id, fb.out);
        return Res.err(Res.NO_PERM, "卸载失败", r.out);
    }

    /* ---------------- 版本比对 ---------------- */

    /** 已装模块 id → versionCode（一条 su 取全，供更新检测） */
    static JSONObject installedVersions() {
        JSONObject o = new JSONObject();
        String cmd = "for d in " + DIR + "/*/; do "
                + "[ -d \"$d\" ] || continue; "
                + "id=${d%/}; id=${id##*/}; "
                + "vc=$(sed -n 's/^versionCode=//p' \"$d/module.prop\" 2>/dev/null | head -1); "
                + "v=$(sed -n 's/^version=//p' \"$d/module.prop\" 2>/dev/null | head -1); "
                + "[ -n \"$vc\" ] || [ -n \"$v\" ] || continue; "
                + "printf '%s\\t%s\\t%s\\n' \"$id\" \"$vc\" \"$v\"; "
                + "done 2>/dev/null";
        for (String line : Shell.su(cmd, 20000).out.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 2 || f[0].isEmpty()) continue;
            try {
                long code = 0;
                try { code = Long.parseLong(f[1].trim()); } catch (Exception ignored) {}
                JSONObject item = new JSONObject();
                item.put("code", code);
                item.put("ver", f.length > 2 ? f[2].trim() : "");
                o.put(f[0], item);
            } catch (Exception ignored) {}
        }
        return o;
    }

    /* ---------------- 工具 ---------------- */

    static boolean safeId(String id) {
        return id != null && id.length() > 0 && id.length() < 96
                && !id.contains("..") && !id.contains("/") && !id.contains(" ")
                && !id.contains("'") && !id.contains("\"");
    }
}
