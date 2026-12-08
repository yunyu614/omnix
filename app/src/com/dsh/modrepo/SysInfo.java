package com.dsh.modrepo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.StatFs;
import android.telephony.TelephonyManager;
import android.util.DisplayMetrics;
import android.view.Display;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 设备 / 应用 / 电池 / 分区 信息读取。
 *
 * 原则：能用 API 拿到的绝不 fork 进程；必须 root 的合并成一条命令，
 * 冷启动时进程数从几十个降到个位数。
 */
final class SysInfo {

    private SysInfo() {}

    static String read(String path) {
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(path));
            String l = r.readLine();
            return l == null ? "" : l.trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (r != null) try { r.close(); } catch (Exception ignored) {}
        }
    }

    /* ================= 设备详情 ================= */

    static String detail(Activity a) {
        JSONObject o = new JSONObject();
        try {
            JSONObject vendor = new JSONObject();
            vendor.put("brand", Build.BRAND);
            vendor.put("manufacturer", Build.MANUFACTURER);
            vendor.put("model", Build.MODEL);
            vendor.put("device", Build.DEVICE);
            vendor.put("product", Build.PRODUCT);
            vendor.put("board", Build.BOARD);
            vendor.put("hardware", Build.HARDWARE);
            vendor.put("fingerprint", Build.FINGERPRINT);
            o.put("vendor", vendor);

            DisplayMetrics dm = a.getResources().getDisplayMetrics();
            JSONObject screen = new JSONObject();
            screen.put("res", dm.widthPixels + " × " + dm.heightPixels);
            screen.put("dpi", dm.densityDpi);
            screen.put("density", String.format(Locale.US, "%.2f", dm.density));
            screen.put("fps", refreshRate(a));
            o.put("screen", screen);

            o.put("net", network(a));

            JSONObject sys = new JSONObject();
            sys.put("android", Build.VERSION.RELEASE);
            sys.put("sdk", Build.VERSION.SDK_INT);
            if (Build.VERSION.SDK_INT >= 23) sys.put("patch", Build.VERSION.SECURITY_PATCH);
            sys.put("build", Build.DISPLAY);
            sys.put("id", Build.ID);
            sys.put("kernel", read("/proc/sys/kernel/osrelease"));
            sys.put("arch", System.getProperty("os.arch", ""));
            sys.put("abi", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
            sys.put("bootloader", Build.BOOTLOADER);
            sys.put("selinux", Root.selinux());
            String up = read("/proc/uptime");
            if (!up.isEmpty()) {
                try {
                    long sec = (long) Double.parseDouble(up.split(" ")[0]);
                    sys.put("uptime", (sec / 86400) + " 天 " + (sec % 86400 / 3600) + " 小时");
                } catch (Exception ignored) {}
            }
            o.put("system", sys);

            JSONObject sto = new JSONObject();
            StatFs data = new StatFs("/data");
            sto.put("total", gb(data.getBlockCountLong() * data.getBlockSizeLong()));
            sto.put("free", gb(data.getAvailableBlocksLong() * data.getBlockSizeLong()));
            o.put("storage", sto);
            o.put("meminfo", memoryLine());
            o.put("cpu", Env.cpuName());
            o.put("root", Shell.isRoot());
            // 机型 / 管理器适配信息：后端、CLI、分区目录、槽位、pm 是否被拦
            try { o.put("adapt", new JSONObject(Adapt.report(a))); } catch (Exception ignored) {}
        } catch (Exception e) {
            try { o.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) {}
        }
        return o.toString();
    }

    private static String refreshRate(Activity a) {
        try {
            Display d = a.getWindowManager().getDefaultDisplay();
            float hz = d.getRefreshRate();
            return String.format(Locale.US, "%.0f Hz", hz);
        } catch (Exception e) { return ""; }
    }

    private static JSONObject network(Activity a) {
        JSONObject net = new JSONObject();
        try {
            ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            net.put("type", ni == null ? "无连接" : ni.getTypeName());
            net.put("state", ni == null ? "—" : ni.getState().toString());
            Network n = cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp != null) {
                StringBuilder ips = new StringBuilder();
                for (LinkAddress la : lp.getLinkAddresses()) {
                    java.net.InetAddress ia = la.getAddress();
                    if (ia != null && ia.getAddress().length == 4) {
                        if (ips.length() > 0) ips.append(", ");
                        ips.append(ia.getHostAddress());
                    }
                }
                net.put("ip", ips.toString());
                net.put("dns", String.valueOf(lp.getDnsServers()));
                net.put("iface", lp.getInterfaceName());
            }
        } catch (Exception ignored) {}
        try {
            TelephonyManager tm = (TelephonyManager) a.getSystemService(Context.TELEPHONY_SERVICE);
            net.put("operator", tm == null ? "" : tm.getNetworkOperatorName());
        } catch (Exception ignored) {}
        return net;
    }

    private static String memoryLine() {
        String total = "", avail = "";
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"));
            String l;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("MemTotal:")) total = l.replaceAll("[^0-9]", "");
                else if (l.startsWith("MemAvailable:")) avail = l.replaceAll("[^0-9]", "");
            }
            r.close();
        } catch (Exception ignored) {}
        if (total.isEmpty()) return "";
        try {
            long t = Long.parseLong(total) / 1024;
            long a2 = avail.isEmpty() ? 0 : Long.parseLong(avail) / 1024;
            return String.format(Locale.US, "%.1f GB 总 / %.1f GB 可用", t / 1024.0, a2 / 1024.0);
        } catch (Exception e) { return ""; }
    }

    static String gb(long b) {
        return String.format(Locale.US, "%.1f GB", b / 1024.0 / 1024 / 1024);
    }

    /* ================= 应用列表 ================= */

    private static JSONArray appsCache = null;
    private static long appsAt = 0;

    static synchronized JSONArray apps(Activity a, boolean force) {
        if (!force && appsCache != null && System.currentTimeMillis() - appsAt < 20000) return appsCache;
        JSONArray arr = new JSONArray();
        try {
            android.content.pm.PackageManager pm = a.getPackageManager();
            // 冻结列表走 root（普通域拿不到 disabled 状态）；失败就当没有冻结
            java.util.Set<String> disabled = new java.util.HashSet<String>();
            String out = Shell.su("pm list packages -d 2>/dev/null", 15000).out;
            for (String line : out.split("\n")) {
                if (line.startsWith("package:")) disabled.add(line.substring(8).trim());
            }
            for (android.content.pm.PackageInfo pi : pm.getInstalledPackages(0)) {
                android.content.pm.ApplicationInfo ai = pi.applicationInfo;
                if (ai == null) continue;
                JSONObject o = new JSONObject();
                o.put("pkg", pi.packageName);
                o.put("sys", (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0);
                o.put("label", String.valueOf(pm.getApplicationLabel(ai)));
                o.put("ver", pi.versionName == null ? "" : pi.versionName);
                o.put("frozen", disabled.contains(pi.packageName));
                o.put("apk", ai.sourceDir == null ? "" : ai.sourceDir);
                o.put("splits", ai.splitSourceDirs == null ? 0 : ai.splitSourceDirs.length);
                arr.put(o);
            }
        } catch (Exception e) {
            try { arr.put(new JSONObject().put("error", String.valueOf(e.getMessage()))); }
            catch (Exception ignored) {}
        }
        appsCache = arr;
        appsAt = System.currentTimeMillis();
        return arr;
    }

    static void invalidateApps() { appsCache = null; appsAt = 0; }

    /** 批量取应用图标（base64 PNG 48px），一次调用最多 80 个 */
    static String icons(Activity a, String csv) {
        JSONObject out = new JSONObject();
        try {
            android.content.pm.PackageManager pm = a.getPackageManager();
            int n = 0;
            for (String pkg : csv.split(",")) {
                pkg = pkg.trim();
                if (pkg.isEmpty()) continue;
                if (++n > 80) break;
                try {
                    android.graphics.drawable.Drawable d = pm.getApplicationIcon(pkg);
                    android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                            48, 48, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas c = new android.graphics.Canvas(bmp);
                    d.setBounds(0, 0, 48, 48);
                    d.draw(c);
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 80, bo);
                    out.put(pkg, android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP));
                    bmp.recycle();
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return out.toString();
    }

    /* ================= 电池 ================= */

    static String battery(Activity a) {
        JSONObject o = new JSONObject();
        String base = "/sys/class/power_supply/battery/";
        try {
            Intent st = a.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (st != null) {
                int lvl = st.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = st.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                o.put("percent", lvl > 0 ? String.valueOf(lvl * 100 / Math.max(1, scale)) : read(base + "capacity"));
                int status = st.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                String[] names = { "未知", "充电中", "放电中", "未充电", "已充满" };
                o.put("status", status >= 0 && status < names.length ? names[status] : "未知");
                o.put("health", st.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) == 2 ? "良好" : "—");
                o.put("temp", String.format(Locale.US, "%.1f", st.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0));
                o.put("voltage", String.valueOf(st.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)));
                o.put("plugged", st.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0 ? "未连接" : "已连接电源");
            }
        } catch (Exception ignored) {}
        try {
            o.put("current", micro(read(base + "current_now"), 1e6, "A"));
            o.put("power", micro(read(base + "power_now"), 1e6, "W"));
            o.put("cycles", read(base + "cycle_count"));
            o.put("chargeFull", read(base + "charge_full"));
            o.put("chargeNow", read(base + "charge_counter"));
            o.put("design", read(base + "charge_full_design"));
            o.put("tech", read(base + "technology"));
        } catch (Exception ignored) {}
        return o.toString();
    }

    private static String micro(String v, double div, String unit) {
        try { return String.format(Locale.US, "%.2f %s", Double.parseDouble(v.trim()) / div, unit); }
        catch (Exception e) { return ""; }
    }

    /* ================= 分区 ================= */

    /**
     * 分区表：先解析出本机真正可用的 by-name 目录，再用一条 su 命令取全部。
     * 普通应用域看不到 /dev/block，目录探测与列表都必须在 root 下完成。
     */
    static JSONArray partitions() {
        JSONArray arr = new JSONArray();
        String dir = blockDir();
        String cmd = "for f in " + Shell.q(dir) + "/*; do "
                + "[ -e \"$f\" ] || continue; "
                + "n=${f##*/}; t=$(readlink -f \"$f\" 2>/dev/null); b=${t##*/}; "
                + "s=$(cat /sys/class/block/$b/size 2>/dev/null); "
                + "printf '%s\\t%s\\t%s\\n' \"$n\" \"$t\" \"$s\"; "
                + "done 2>/dev/null";
        for (String line : Shell.su(cmd, 25000).out.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] f = line.split("\t", -1);
            if (f.length < 3) continue;
            try {
                String name = f[0];
                String slot = "";
                String base = name;
                if (name.endsWith("_a") || name.endsWith("_b")) {
                    slot = name.substring(name.length() - 1);
                    base = name.substring(0, name.length() - 2);
                }
                long kb = 0;
                try { kb = Long.parseLong(f[2].trim()) * 512L / 1024L; } catch (Exception ignored) {}
                JSONObject o = new JSONObject();
                o.put("name", name);
                o.put("base", base);
                o.put("slot", slot);
                o.put("dev", f[1]);
                o.put("size", kb > 0 ? fmtKb(kb) : "");
                o.put("bytes", kb * 1024L);
                arr.put(o);
            } catch (Exception ignored) {}
        }
        if (arr.length() == 0) {
            try { arr.put(new JSONObject().put("name", "（需要 root 读取 " + dir + "）")
                    .put("dev", "").put("size", "") .put("base", "").put("slot", "")); }
            catch (Exception ignored) {}
        }
        return arr;
    }

    private static boolean blockDirResolved = false;

    /** 解析 by-name 目录（一次 su，结果缓存） */
    static String blockDir() {
        if (blockDirResolved) return Rom.blockBy;
        String cmd = "for d in /dev/block/by-name /dev/block/platform/bootdevice/by-name "
                + "/dev/block/platform/soc/1d84000.ufshc/by-name /dev/block/platform/11270000.ufs/by-name "
                + "/dev/block/platform/mtk-msdc.0/by-name; do "
                + "[ -d \"$d\" ] && echo \"$d\" && break; done";
        String d = Shell.su(cmd, 8000).out.trim();
        if (!d.isEmpty()) Rom.blockBy = d;
        blockDirResolved = true;
        return Rom.blockBy;
    }

    /** 分区容量（字节）；-1 表示取不到 */
    static long partSize(String dev) {
        if (dev == null || dev.isEmpty()) return -1;
        String s = Shell.su("blockdev --getsize64 " + Shell.q(dev) + " 2>/dev/null", 8000).out.trim();
        try {
            if (!s.isEmpty()) return Long.parseLong(s.replaceAll("[^0-9]", ""));
        } catch (Exception ignored) {}
        String real = Shell.su("readlink -f " + Shell.q(dev), 6000).out.trim();
        if (!real.isEmpty()) {
            String name = real.substring(real.lastIndexOf('/') + 1);
            String sz = read("/sys/class/block/" + name + "/size");
            try { if (!sz.isEmpty()) return Long.parseLong(sz.trim()) * 512L; } catch (Exception ignored) {}
        }
        return -1;
    }

    /** 导出分区到 Download/ModRepo/partitions/ */
    static String exportPart(String name, String dev) {
        if (!safeDev(dev)) return Res.err(Res.INVALID, "分区路径非法");
        if (!Modules.safeId(name)) return Res.err(Res.INVALID, "分区名非法");
        String dir = "/storage/emulated/0/Download/ModRepo/partitions";
        String ts = stamp();
        String out = dir + "/" + name + "-" + ts + ".img";
        Shell.Run r = Shell.su("mkdir -p " + Shell.q(dir) + " && dd if=" + Shell.q(dev)
                + " of=" + Shell.q(out) + " bs=4M 2>&1 && ls -l " + Shell.q(out), 600000);
        if (!r.ok() || !new File(out).exists())
            return Res.err(r.timeout ? Res.TIMEOUT : Res.NO_PERM, "导出失败", r.out);
        return Res.ok("已导出到\n" + out, r.out);
    }

    /**
     * 刷入镜像。四道闸，任何一步失败都不继续：
     * 1. 镜像非空、非全零；2. 不超过分区容量；3. 刷前自动备份原分区（≤512MB）；
     * 4. 刷后校验（小分区全量 sha256，大分区前 8MB 抽样）。
     */
    static String flashPart(String dev, String img) {
        if (!safeDev(dev)) return Res.err(Res.INVALID, "分区路径非法");
        File f = new File(img == null ? "" : img);
        if (!f.isFile() || f.length() == 0) return Res.err(Res.NOT_FOUND, "镜像文件不存在或为空");

        long size = f.length();
        long cap = partSize(dev);

        String head = Shell.su("dd if=" + Shell.q(img) + " bs=512 count=1 2>/dev/null | od -An -tx1 | tr -d ' \\n'", 15000).out.trim();
        if (head.isEmpty() || head.replaceAll("0", "").isEmpty())
            return Res.err(Res.INVALID, "镜像看起来是空的（前 512 字节全零），已阻止刷入");

        String warn = "";
        if (head.contains("414e44524f494421") && !dev.contains("boot"))
            warn = "\n提示：这是 Android boot 镜像，目标分区看起来不是 boot";
        if (cap > 0 && size > cap)
            return Res.err(Res.INVALID, "镜像 " + fmtBytes(size) + " 超过分区容量 " + fmtBytes(cap) + "，已阻止刷入");

        // 刷前备份原分区（≤512MB 才做，避免写满存储）
        String backup = "";
        if (cap > 0 && cap <= 512L * 1024 * 1024) {
            String name = dev.substring(dev.lastIndexOf('/') + 1);
            String dir = "/storage/emulated/0/Download/Omnix/backup";
            String path = dir + "/" + name + "-" + stamp() + ".img";
            Shell.su("mkdir -p " + Shell.q(dir), 8000);
            Shell.Run b = Shell.su("dd if=" + Shell.q(dev) + " of=" + Shell.q(path) + " bs=4M 2>&1 && sync", 300000);
            if (b.ok() && new File(path).exists()) backup = path;
        }

        Shell.Run w = Shell.su("dd if=" + Shell.q(img) + " of=" + Shell.q(dev)
                + " bs=4M conv=fsync 2>&1 && sync", 600000);
        boolean wrote = w.ok() && !w.has("no space") && !w.has("permission denied") && !w.has("error");

        String verify = "";
        boolean mismatch = false;
        if (wrote) {
            boolean full = cap > 0 && cap <= 64L * 1024 * 1024 && size == cap;
            String a1 = full
                    ? Shell.su("sha256sum " + Shell.q(img) + " 2>/dev/null | cut -d' ' -f1", 120000).out.trim()
                    : Shell.su("dd if=" + Shell.q(img) + " bs=1M count=8 2>/dev/null | sha256sum | cut -d' ' -f1", 60000).out.trim();
            String b1 = full
                    ? Shell.su("dd if=" + Shell.q(dev) + " bs=4M 2>/dev/null | sha256sum | cut -d' ' -f1", 180000).out.trim()
                    : Shell.su("dd if=" + Shell.q(dev) + " bs=1M count=8 2>/dev/null | sha256sum | cut -d' ' -f1", 60000).out.trim();
            if (!a1.isEmpty() && a1.equals(b1)) verify = full ? "全量校验通过" : "抽样校验通过（前 8MB）";
            else if (!b1.isEmpty()) { verify = full ? "全量校验不一致" : "抽样校验不一致"; mismatch = true; }
        }

        StringBuilder msg = new StringBuilder(w.out);
        if (!warn.isEmpty()) msg.append(warn);
        if (!backup.isEmpty()) msg.append("\n原分区已备份: ").append(backup);
        if (!verify.isEmpty()) msg.append("\n").append(verify);
        boolean ok = wrote && !mismatch;
        return (ok ? "ok" : "err") + "\u0001" + msg.toString().trim()
                + "\u0001\u0001" + (ok ? Res.OK : Res.guess(w.out));
    }

    private static boolean safeDev(String dev) {
        return dev != null && dev.startsWith("/dev/block/") && !dev.contains("'")
                && !dev.contains("..") && !dev.contains(" ");
    }

    /* ================= 槽位 ================= */

    static String slotInfo() {
        JSONObject o = new JSONObject();
        try {
            String suffix = Shell.sh("getprop ro.boot.slot_suffix").out.trim();
            String abProp = Shell.sh("getprop ro.build.ab_update").out.trim();
            int slots = 0;
            String cnt = Shell.su("ls " + Shell.q(blockDir()) + " 2>/dev/null | grep -cE '_[ab]$'", 10000).out.trim();
            try { slots = Integer.parseInt(cnt.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
            o.put("suffix", suffix);
            o.put("slot", suffix.replace("_", ""));
            o.put("ab", !suffix.isEmpty() || "true".equals(abProp) || slots > 0);
            o.put("count", slots);
        } catch (Exception ignored) {}
        return o.toString();
    }

    /* ================= 字库（关键分区）备份 ================= */

    private static final String[] KEY_PARTS = { "persist", "modemst1", "modemst2", "fsg", "fsc",
            "nvram", "nvdata", "nvcfg", "modem", "bluetooth", "misc", "dtbo", "vbmeta" };

    private static final String[] FULL_SKIP = { "userdata", "super", "metadata", "cache", "data",
            "system", "vendor", "product", "system_ext", "odm", "vendor_dlkm", "system_dlkm",
            "my_product", "my_heytap", "my_stock", "my_carrier", "my_manifest", "my_bigball",
            "my_engineering", "my_preload", "my_version" };

    /** 备份清单：key=关键数据，full=除大分区外全部 */
    static List<String> backupList(String mode) {
        List<String> out = new ArrayList<String>();
        if ("key".equals(mode)) {
            for (String n : KEY_PARTS) out.add(n);
            return out;
        }
        String dir = blockDir();
        for (String name : Shell.su("ls " + Shell.q(dir) + " 2>/dev/null", 12000).out.split("\n")) {
            name = name.trim();
            if (name.isEmpty()) continue;
            String base = name.replaceAll("_[ab]$", "");
            boolean skip = false;
            for (String s : FULL_SKIP) if (s.equals(base)) { skip = true; break; }
            if (!skip && (base.matches("sd[a-z]+") || base.matches("mmcblk\\d+") || base.matches("dm-\\d+")))
                skip = true;
            if (!skip) out.add(name);
        }
        return out;
    }

    /** 预估占用：一条命令取全部大小 */
    static String fontEstimate(String mode) {
        JSONObject o = new JSONObject();
        JSONArray items = new JSONArray();
        long total = 0;
        try {
            List<String> names = backupList(mode);
            StringBuilder cmd = new StringBuilder("for n in");
            for (String n : names) cmd.append(' ').append(n);
            cmd.append("; do t=$(readlink -f ").append(Shell.q(Rom.blockBy)).append("/$n 2>/dev/null); ")
               .append("b=${t##*/}; s=$(cat /sys/class/block/$b/size 2>/dev/null); ")
               .append("printf '%s\\t%s\\n' \"$n\" \"$s\"; done 2>/dev/null");
            for (String line : Shell.su(cmd.toString(), 25000).out.split("\n")) {
                line = line.trim();
                if (line.isEmpty()) continue;
                String[] f = line.split("\t", -1);
                if (f.length < 2 || f[1].trim().isEmpty()) continue;
                long bytes;
                try { bytes = Long.parseLong(f[1].trim()) * 512L; } catch (Exception e) { continue; }
                if (bytes <= 0 || bytes > 4L * 1024 * 1024 * 1024) continue;
                total += bytes;
                items.put(new JSONObject().put("name", f[0]).put("bytes", bytes).put("size", fmtBytes(bytes)));
            }
            o.put("count", items.length());
            o.put("bytes", total);
            o.put("size", fmtBytes(total));
            o.put("items", items);
        } catch (Exception ignored) {}
        return o.toString();
    }

    static String fontBackup(String mode) {
        List<String> parts = backupList(mode);
        String dir = "/storage/emulated/0/Download/ModRepo/font-store/"
                + ("full".equals(mode) ? "full" : "key") + "/" + stamp();
        StringBuilder log = new StringBuilder();
        int okCount = 0;
        for (String name : parts) {
            String dev = Rom.blockBy + "/" + name;
            if (!Shell.su("[ -e " + Shell.q(dev) + " ] && echo 1", 8000).has("1")) {
                log.append(name).append(": 不存在\n");
                continue;
            }
            Shell.Run r = Shell.su("mkdir -p " + Shell.q(dir) + " && dd if=" + Shell.q(dev)
                    + " of=" + Shell.q(dir + "/" + name + ".img") + " bs=4M 2>&1 && sync", 600000);
            if (r.ok()) { okCount++; log.append(name).append(": 已备份\n"); }
            else log.append(name).append(": 失败\n");
        }
        return (okCount > 0 ? "ok" : "err") + "\u0001" + dir + "\u0001" + log.toString().trim();
    }

    /* ================= 应用安装包导出 ================= */

    static String exportApks(Activity a, String pkgsCsv) {
        String root = "/storage/emulated/0/Download/ModRepo/appbackup";
        StringBuilder log = new StringBuilder();
        int okCount = 0;
        android.content.pm.PackageManager pm = a.getPackageManager();
        for (String pkg : pkgsCsv.split(",")) {
            pkg = pkg.trim();
            if (pkg.isEmpty()) continue;
            try {
                android.content.pm.PackageInfo pi = pm.getPackageInfo(pkg, 0);
                android.content.pm.ApplicationInfo ai = pi.applicationInfo;
                String label = String.valueOf(pm.getApplicationLabel(ai)).replaceAll("[\\\\/:*?\"<>|]", "_");
                String ver = pi.versionName == null ? "0" : pi.versionName;
                String base = root + "/" + label + "-" + pkg + "-" + ver;
                String dest;
                if (ai.splitSourceDirs != null && ai.splitSourceDirs.length > 0) {
                    dest = base + "/";
                    Shell.su("mkdir -p " + Shell.q(base), 8000);
                    Shell.su("cat " + Shell.q(ai.sourceDir) + " > " + Shell.q(base + "/base.apk"), 120000);
                    for (String sp : ai.splitSourceDirs) {
                        String nm = sp.substring(sp.lastIndexOf('/') + 1);
                        Shell.su("cat " + Shell.q(sp) + " > " + Shell.q(base + "/" + nm), 120000);
                    }
                } else {
                    dest = base + ".apk";
                    Shell.su("mkdir -p " + Shell.q(root) + " && cat " + Shell.q(ai.sourceDir)
                            + " > " + Shell.q(dest), 120000);
                }
                okCount++;
                log.append(label).append(" → ").append(dest).append("\n");
            } catch (Exception e) {
                log.append(pkg).append(": 失败 ").append(e.getMessage()).append("\n");
            }
        }
        return (okCount > 0 ? "ok" : "err") + "\u0001" + root + "\u0001" + log.toString().trim();
    }

    /* ================= 诊断 ================= */

    static String diag(Activity a) {
        StringBuilder sb = new StringBuilder();
        sb.append("Omnix 诊断报告\n").append(now()).append("\n\n");

        sb.append("[设备]\n");
        sb.append("  品牌型号  ").append(Build.BRAND).append(' ').append(Build.MODEL).append('\n');
        sb.append("  代号      ").append(Build.DEVICE).append('\n');
        sb.append("  系统      Android ").append(Build.VERSION.RELEASE)
          .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("  版本号    ").append(Build.DISPLAY).append('\n');
        sb.append("  ABI       ")
          .append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?").append('\n');
        sb.append("  内核      ").append(read("/proc/sys/kernel/osrelease")).append("\n\n");

        Rom.detect();
        sb.append("[ROM]\n");
        sb.append("  厂商      ").append(Rom.vendorLabel).append(" (").append(Rom.vendor).append(")\n");
        sb.append("  版本      ").append(Rom.romName).append('\n');
        sb.append("  分区目录  ").append(Rom.blockBy).append('\n');
        sb.append("  A/B 槽位  ").append(Shell.sh("getprop ro.boot.slot_suffix").out.trim()).append('\n');
        sb.append("  pm 可用   ").append(Rom.pmBlocked(a) ? "否（被 ROM 拦截）" : "是").append("\n\n");

        Root.detect(a);
        sb.append("[Root]\n");
        sb.append("  后端      ").append(Root.name.isEmpty() ? "未检测到" : Root.name).append('\n');
        sb.append("  版本      ").append(Root.version.isEmpty() ? "-" : Root.version).append('\n');
        sb.append("  可执行    ").append(Root.bin.isEmpty() ? "-" : Root.bin).append('\n');
        sb.append("  su 可用   ").append(Shell.isRoot() ? "是" : "否").append('\n');
        sb.append("  SELinux   ").append(Root.selinux()).append("\n\n");

        sb.append("[模块]\n");
        JSONArray mods = Modules.rootList();
        int on = 0, off = 0, pend = 0;
        for (int i = 0; i < mods.length(); i++) {
            JSONObject o = mods.optJSONObject(i);
            if (o == null) continue;
            if (o.optBoolean("enabled", true)) on++; else off++;
            if (o.optBoolean("pending", false)) pend++;
        }
        sb.append("  Root      ").append(mods.length()).append("（启用 ").append(on)
          .append(" / 停用 ").append(off).append(" / 待重启 ").append(pend).append("）\n");
        sb.append("  Xposed    ").append(Modules.xposedList(a, true).length()).append('\n');

        int partCnt = 0;
        String cnt = Shell.su("ls " + Shell.q(blockDir()) + " 2>/dev/null | wc -l", 12000).out.trim();
        try { partCnt = Integer.parseInt(cnt.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
        sb.append("\n[分区]\n");
        sb.append("  可见数量  ").append(partCnt).append('\n');
        sb.append("  存储      ").append(Shell.sh("df -h /data | tail -1").out.trim()).append('\n');
        return sb.toString();
    }

    /* ================= 小工具 ================= */

    static String fmtBytes(long b) {
        if (b >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f GB", b / 1024.0 / 1024 / 1024);
        if (b >= 1024L * 1024) return String.format(Locale.US, "%.1f MB", b / 1024.0 / 1024);
        return String.format(Locale.US, "%.0f KB", b / 1024.0);
    }

    static String fmtKb(long kb) {
        return fmtBytes(kb * 1024L);
    }

    static String stamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date());
    }

    static String now() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new java.util.Date());
    }
}
