package com.dsh.modrepo;

import java.io.File;

/**
 * 应用数据备份 / 恢复。
 *
 * 关键点：Android 的 SELinux 不允许普通 root 域读 app_data_file，
 * 所以打包与解包都必须在 SELinux 窗口内完成（与冻结同一套机制）。
 *
 * 备份产物：/storage/emulated/0/Download/Omnix/appdata/<pkg>-<时间>.tar.gz
 */
class AppData {

    static final String DIR = "/storage/emulated/0/Download/Omnix/appdata";

    /** 重命名备份包（同时改 .meta） */
    static String rename(String name, String newName) {
        if (name == null || !name.endsWith(".tar.gz") && !name.endsWith(".tar.zst") && !name.endsWith(".tar"))
            return Res.err(Res.INVALID, "文件名非法");
        if (newName == null || newName.trim().isEmpty() || newName.contains("/") || newName.contains(".."))
            return Res.err(Res.INVALID, "新名字非法");
        String nn = newName.trim();
        if (!(nn.endsWith(".tar.gz") || nn.endsWith(".tar.zst") || nn.endsWith(".tar"))) nn += ".tar.gz";
        String r = Root.su("cd '" + DIR + "' && mv -f '" + name + "' '" + nn + "' 2>&1; "
                + "[ -f '" + name + ".meta' ] && mv -f '" + name + ".meta' '" + nn + ".meta' 2>/dev/null; echo \"__RC=$?\"");
        return r.contains("__RC=0") ? Res.ok("已重命名为 " + nn) : Res.err(Res.NO_PERM, "重命名失败", r);
    }

    /** 导出备份包到指定目录（默认 Download） */
    static String exportTo(String name, String destDir) {
        if (name == null || name.contains("/") || name.contains("..")) return Res.err(Res.INVALID, "文件名非法");
        String dst = (destDir == null || destDir.trim().isEmpty()) ? "/storage/emulated/0/Download" : destDir.trim();
        String r = Root.su("mkdir -p '" + dst + "' && cp -f '" + DIR + "/" + name + "' '" + dst + "/' 2>&1; echo \"__RC=$?\"");
        if (!r.contains("__RC=0")) return Res.err(Res.NO_PERM, "导出失败", r);
        return Res.ok("已导出到\n" + dst + "/" + name);
    }

    /** 把内置 zstd 解压到 files/bin 并赋可执行权限，返回路径 */
    static String ensureZstd() {
        try {
            android.app.Activity a = MainActivity.self;
            if (a == null) return "";
            File dir = new File(a.getFilesDir(), "bin");
            File bin = new File(dir, "zstd");
            if (!bin.exists() || bin.length() < 100000) {
                dir.mkdirs();
                java.io.InputStream in = a.getAssets().open("bin/zstd");
                java.io.FileOutputStream fo = new java.io.FileOutputStream(bin);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                fo.close(); in.close();
            }
            Root.su("chmod 755 '" + bin.getAbsolutePath() + "'");
            return bin.getAbsolutePath();
        } catch (Exception e) { return ""; }
    }

    /** 备份一个应用的数据 */
    static String backup(String pkg) {
        if (!Root.safeId(pkg)) return Res.err(Res.INVALID, "包名非法");
        if (!Root.su("id -u").trim().equals("0")) return Res.err(Res.NO_ROOT, "需要 Root 授权");

        String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date());
        final String out = DIR + "/" + pkg + "-" + ts + ".tar.gz";

        // 记录版本信息，恢复时能提示版本差异
        String ver = Root.su("dumpsys package " + pkg + " 2>/dev/null | grep -m1 versionName | cut -d= -f2").trim();
        String sizeBefore = Root.su("du -sh /data/data/" + pkg + " 2>/dev/null | cut -f1").trim();

        String cmd = "O=$(getenforce); setenforce 0 2>/dev/null; "
                + "mkdir -p '" + DIR + "'; "
                + "am force-stop " + pkg + " 2>/dev/null; sleep 0.5; "
                + "tar -czf '" + out + "' -C /data/data --exclude=cache --exclude=code_cache --exclude=lib " + pkg + " 2>/dev/null; "
                + "RC=$?; setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__RC=$RC\"; echo \"__SE=$(getenforce)\"; ls -l '" + out + "' 2>/dev/null";

        String r = Root.su(cmd, 180000);
        boolean made = r.contains(out) && r.contains("__RC=0");
        String se = r.contains("__SE=Permissive") ? "\n警告：SELinux 未恢复，请检查" : "";
        if (!made) {
            // tar 读个别文件失败会返回非 0，但只要产物存在且非空就算成功
            String sz = Root.su("wc -c < '" + out + "' 2>/dev/null").trim();
            try { made = Long.parseLong(sz.replaceAll("[^0-9]", "")) > 1024; } catch (Exception ignored) {}
        }
        if (!made) return Res.err(Res.TIMEOUT, "备份失败，可能被 SELinux 拦截或磁盘空间不足", r);

        // 记一份元信息，恢复时用
        Root.su("echo '" + ("pkg=" + pkg + "\nver=" + ver + "\nsize=" + sizeBefore + "\ntime=" + ts)
                + "' > '" + out + ".meta' 2>/dev/null");

        String sz = Root.su("du -h '" + out + "' 2>/dev/null | cut -f1").trim();
        return Res.ok("已备份 " + pkg + "\n版本 " + (ver.isEmpty() ? "未知" : ver)
                + " · 原始 " + (sizeBefore.isEmpty() ? "?" : sizeBefore)
                + " → 压缩包 " + (sz.isEmpty() ? "?" : sz)
                + "\n" + out + se);
    }

    /** 从备份包恢复 */
    static String restore(String pkg, String file) {
        if (!Root.safeId(pkg)) return Res.err(Res.INVALID, "包名非法");
        if (file == null || file.isEmpty() || file.contains("'")) return Res.err(Res.INVALID, "备份文件非法");
        if (!Root.su("[ -f '" + file + "' ] && echo yes").contains("yes"))
            return Res.err(Res.NOT_FOUND, "备份文件不存在");

        // 恢复前先给当前数据做一份保险备份
        String safety = DIR + "/" + pkg + "-before-restore-"
                + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(new java.util.Date())
                + ".tar.gz";
        String uid = Root.su("stat -c %u /data/data/" + pkg + " 2>/dev/null").trim();
        String user = Root.su("stat -c %U /data/data/" + pkg + " 2>/dev/null").trim();

        String cmd = "O=$(getenforce); setenforce 0 2>/dev/null; "
                + "am force-stop " + pkg + " 2>/dev/null; sleep 0.5; "
                + "mkdir -p '" + DIR + "'; "
                + "tar -czf '" + safety + "' -C /data/data " + pkg + " 2>/dev/null; "
                + "tar -xzf '" + file + "' -C /data/data 2>/dev/null; XRC=$?; "
                + (uid.isEmpty() ? "" : "chown -R " + uid + ":" + uid + " /data/data/" + pkg + " 2>/dev/null; ")
                + "restorecon -R /data/data/" + pkg + " 2>/dev/null; "
                + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__XRC=$XRC\"; echo \"__SE=$(getenforce)\"";

        String r = Root.su(cmd, 180000);
        boolean ok = r.contains("__XRC=0");
        String se = r.contains("__SE=Permissive") ? "\n警告：SELinux 未恢复，请检查" : "";
        if (!ok) return Res.err(Res.TIMEOUT, "解包失败", r);

        return Res.ok("已恢复 " + pkg + "\n所有者已校正为 " + (user.isEmpty() ? uid : user)
                + "，SELinux 标签已重建\n恢复前数据已另存：" + safety + se);
    }

    /**
     * 批量备份多个应用的数据。
     * exclude=true 时按「排除名单」处理（传进来的包名不备份）。
     */
    static String backupMany(String[] pkgs, boolean exclude) {
        if (pkgs == null || pkgs.length == 0) return Res.err(Res.INVALID, "没有选中应用");

        java.util.List<String> targets = new java.util.ArrayList<String>();
        if (exclude) {
            java.util.Set<String> skip = new java.util.HashSet<String>();
            for (String p : pkgs) if (p != null) skip.add(p.trim());
            String all = Root.su("ls -1 /data/data 2>/dev/null");
            for (String l : all.split("\n")) {
                l = l.trim();
                if (l.isEmpty() || skip.contains(l)) continue;
                if (l.startsWith("com.android.providers")) continue;
                targets.add(l);
            }
        } else {
            for (String p : pkgs) if (p != null && !p.trim().isEmpty()) targets.add(p.trim());
        }
        if (targets.isEmpty()) return Res.err(Res.INVALID, "没有可备份的应用");
        if (targets.size() > 60) targets = targets.subList(0, 60);   // 防止一次跑太久

        String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date());
        StringBuilder list = new StringBuilder();
        for (String p : targets) if (Root.safeId(p)) list.append(' ').append(p);

        String cmd = "O=$(getenforce); setenforce 0 2>/dev/null; mkdir -p '" + DIR + "'; "
                + "ok=0; fail=0; "
                + "for p in" + list + "; do "
                + "  tar -czf '" + DIR + "'/\"$p-" + ts + ".tar.gz' -C /data/data --exclude=cache --exclude=code_cache --exclude=lib \"$p\" 2>/dev/null; "
                + "  s=$(wc -c < '" + DIR + "'/\"$p-" + ts + ".tar.gz' 2>/dev/null); "
                + "  if [ \"${s:-0}\" -gt 1024 ]; then ok=$((ok+1)); else fail=$((fail+1)); rm -f '" + DIR + "'/\"$p-" + ts + ".tar.gz'; fi; "
                + "done; "
                + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__OK=$ok\"; echo \"__FAIL=$fail\"; echo \"__SE=$(getenforce)\"";
        String r = Root.su(cmd, 600000);

        String okN = grab(r, "__OK="), failN = grab(r, "__FAIL=");
        boolean any = !"0".equals(okN) && !okN.isEmpty();
        String se = r.contains("__SE=Permissive") ? "\n警告：SELinux 未恢复" : "";
        return (any ? "ok" : "err") + "\u0001成功 " + okN + " 个，跳过/失败 " + failN + " 个"
                + (exclude ? "（排除模式，共扫到 " + targets.size() + " 个）" : "")
                + se + "\u0001\u0001" + (any ? Res.OK : Res.TIMEOUT);
    }

    private static String grab(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) return "";
        int j = i + key.length(), k = j;
        while (k < s.length() && (Character.isDigit(s.charAt(k)))) k++;
        return s.substring(j, k);
    }

    /** 备份短信 / 通话记录 / 联系人数据库（含 -wal、-shm，保证一致） */
    static String backupTelephony(String mode) {
        String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date());
        final String out = DIR + "/telephony-" + ts + ".tar.gz";
        String files = "/data/data/com.android.providers.telephony/databases/mmssms.db "
                     + "/data/data/com.android.providers.telephony/databases/mmssms.db-wal "
                     + "/data/data/com.android.providers.telephony/databases/mmssms.db-shm "
                     + "/data/data/com.android.providers.contacts/databases/contacts2.db "
                     + "/data/data/com.android.providers.contacts/databases/calllog.db "
                     + "/data/data/com.android.providers.contacts/databases/calllog.db-wal "
                     + "/data/data/com.android.providers.contacts/databases/calllog.db-shm";

        String cmd = "O=$(getenforce); setenforce 0 2>/dev/null; mkdir -p '" + DIR + "'; "
                + "cd /; tar -czf '" + out + "' " + files + " 2>/dev/null; "
                + "RC=$?; setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__RC=$RC\"; echo \"__SE=$(getenforce)\"; "
                + "ls -l '" + out + "' 2>/dev/null; du -h '" + out + "' 2>/dev/null | cut -f1";
        String r = Root.su(cmd, 120000);
        String sz = Root.su("du -h '" + out + "' 2>/dev/null | cut -f1").trim();
        boolean ok = r.contains(out);
        if (!ok) return Res.err(Res.NOT_FOUND, "短信/通话数据库不可读（该 ROM 可能改了路径）", r);
        return Res.ok("已备份短信 / 通话 / 联系人\n压缩包 " + (sz.isEmpty() ? "?" : sz) + "\n" + out
                + (r.contains("__SE=Permissive") ? "\n警告：SELinux 未恢复" : ""));
    }

    /** 备份自定义文件夹（可以多个路径，逐个打包后合成一个包） */
    static String backupPaths(String pathsCsv, String mode) {
        if (pathsCsv == null || pathsCsv.trim().isEmpty()) return Res.err(Res.INVALID, "没有指定路径");
        java.util.List<String> ok = new java.util.ArrayList<String>();
        for (String p : pathsCsv.split(",")) {
            p = p.trim();
            if (!p.startsWith("/") || p.contains("'") || p.contains("..")) continue;
            if (Root.su("[ -e '" + p + "' ] && echo yes").contains("yes")) ok.add(p);
        }
        if (ok.isEmpty()) return Res.err(Res.NOT_FOUND, "这些路径都不存在或不可访问");

        StringBuilder list = new StringBuilder();
        for (String p : ok) list.append(" '").append(p).append("'");

        String ts = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date());
        boolean useZstd = "zstd".equalsIgnoreCase(mode);
        boolean useNone = "none".equalsIgnoreCase(mode);
        final String out = DIR + "/custom-" + ts + (useZstd ? ".tar.zst" : useNone ? ".tar" : ".tar.gz");

        String packCmd;
        if (useZstd) {
            String z = ensureZstd();
            if (z.isEmpty()) return Res.err(Res.UNSUPPORTED, "zstd 组件不可用，请改用 gzip");
            packCmd = "tar -cf - -P" + list + " 2>/dev/null | '" + z + "' -q -6 -T0 -o '" + out + "' 2>/dev/null";
        } else if (useNone) {
            packCmd = "tar -cf '" + out + "' -P" + list + " 2>/dev/null";
        } else {
            packCmd = "tar -czf '" + out + "' -P" + list + " 2>/dev/null";
        }

        String cmd = "O=$(getenforce); setenforce 0 2>/dev/null; mkdir -p '" + DIR + "'; "
                + packCmd + "; RC=$?; "
                + "setenforce $([ \"$O\" = \"Permissive\" ] && echo 0 || echo 1) 2>/dev/null; "
                + "echo \"__RC=$RC\"; echo \"__SE=$(getenforce)\"";
        String r = Root.su(cmd, 300000);
        String sz = Root.su("du -h '" + out + "' 2>/dev/null | cut -f1").trim();
        if (!r.contains(out) && sz.isEmpty()) return Res.err(Res.TIMEOUT, "打包失败", r);
        String modeLabel = useZstd ? "zstd" : useNone ? "不压缩" : "gzip";
        return Res.ok("已备份 " + ok.size() + " 个路径（" + modeLabel + "）\n"
                + "压缩包 " + (sz.isEmpty() ? "?" : sz) + "\n" + out
                + (r.contains("__SE=Permissive") ? "\n警告：SELinux 未恢复" : ""));
    }

    /** 列出已有数据备份（一次 shell 调用取全，避免逐条 su） */
    static String list() {
        org.json.JSONArray arr = new org.json.JSONArray();
        String out = Root.su("cd '" + DIR + "' 2>/dev/null && for f in *.tar.gz; do "
                + "[ -f \"$f\" ] || continue; "
                + "s=$(du -h \"$f\" 2>/dev/null | cut -f1); "
                + "t=$(stat -c %Y \"$f\" 2>/dev/null); "
                + "v=$(sed -n 's/^ver=//p' \"$f.meta\" 2>/dev/null | head -1); "
                + "p=$(sed -n 's/^pkg=//p' \"$f.meta\" 2>/dev/null | head -1); "
                + "echo \"$f|$s|$t|$v|$p\"; done", 30000);
        for (String line : out.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || !line.contains("|")) continue;
            String[] f = line.split("\\|", -1);
            try {
                String name = f[0];
                String pkg = f.length > 4 && !f[4].isEmpty() ? f[4]
                        : name.replaceAll("-\\d{8}-\\d{6}.*$", "").replace(".tar.gz", "");
                arr.put(new org.json.JSONObject()
                        .put("name", name)
                        .put("pkg", pkg)
                        .put("path", DIR + "/" + name)
                        .put("size", f.length > 1 ? f[1] : "")
                        .put("time", f.length > 2 ? f[2] : "")
                        .put("ver", f.length > 3 ? f[3] : ""));
            } catch (Exception ignored) {}
        }
        return arr.toString();
    }

    /** 删除一个数据备份（连同 meta） */
    static String delete(String name) {
        if (name == null || name.contains("/") || name.contains("..") || !name.endsWith(".tar.gz"))
            return Res.err(Res.INVALID, "文件名非法");
        String r = Root.su("rm -f '" + DIR + "/" + name + "' '" + DIR + "/" + name + ".meta' 2>&1; echo \"__RC=$?\"");
        return r.contains("__RC=0") ? Res.ok("已删除 " + name) : Res.err(Res.NO_PERM, "删除失败", r);
    }
}
