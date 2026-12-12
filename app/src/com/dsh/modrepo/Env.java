package com.dsh.modrepo;

import android.app.Activity;
import android.os.Build;
import android.util.DisplayMetrics;
import java.io.BufferedReader;
import java.io.FileReader;
import org.json.JSONArray;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.json.JSONObject;

/** 设备 + Root 环境快照（首页卡片） */
final class Env {

    private static Boolean cachedRoot = null;
    private static long rootAt = 0;

    private Env() {}

    /** su 可执行且拿到 uid=0；结果缓存 60 秒，避免每次刷新都弹一次授权 */
    static boolean hasRoot() {
        if (cachedRoot != null && System.currentTimeMillis() - rootAt < 60000) return cachedRoot;
        cachedRoot = Shell.isRoot();
        rootAt = System.currentTimeMillis();
        return cachedRoot;
    }

    static void resetRoot() {
        cachedRoot = null;
        rootAt = 0;
    }

    private static Boolean cachedSu = null;
    private static long suAt = 0;

    static boolean suExists() {
        if (cachedSu != null && System.currentTimeMillis() - suAt < 60000) return cachedSu;
        String[] paths = { "/system/bin/su", "/system/xbin/su", "/sbin/su",
                "/debug_ramdisk/su", "/system/bin/ksud" };
        boolean found = false;
        for (String p : paths) if (new java.io.File(p).exists()) { found = true; break; }
        if (!found) found = !Shell.sh("command -v su 2>/dev/null").out.trim().isEmpty();
        cachedSu = found;
        suAt = System.currentTimeMillis();
        return found;
    }

    static String version(Activity a, String pkg) {
        try { return a.getPackageManager().getPackageInfo(pkg, 0).versionName; }
        catch (Exception e) { return ""; }
    }

    static String snapshot(Activity a) {
        JSONObject o = new JSONObject();
        try {
            o.put("brand", Build.BRAND == null ? "" : cap(Build.BRAND));
            o.put("model", Build.MODEL == null ? "" : Build.MODEL);
            o.put("device", Build.DEVICE == null ? "" : Build.DEVICE);
            o.put("android", Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE);
            o.put("sdk", String.valueOf(Build.VERSION.SDK_INT));
            o.put("rom", Build.DISPLAY == null ? "" : Build.DISPLAY);
            o.put("arch", System.getProperty("os.arch", ""));
            o.put("abi", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
            String kern = SysInfo.read("/proc/sys/kernel/osrelease");
            if (kern == null || kern.isEmpty()) kern = System.getProperty("os.version", "");
            if (kern == null || kern.isEmpty()) {
                try {
                    Process p = new ProcessBuilder("uname", "-r").redirectErrorStream(true).start();
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
                    String l = br.readLine(); br.close(); p.waitFor();
                    if (l != null) kern = l.trim();
                } catch (Throwable ignored) {}
            }
            o.put("kernel", kern == null ? "" : kern);
            o.put("fp", Build.FINGERPRINT == null ? "" : Build.FINGERPRINT);

            DisplayMetrics dm = a.getResources().getDisplayMetrics();
            o.put("screen", dm.widthPixels + " × " + dm.heightPixels);
            o.put("density", String.valueOf(dm.densityDpi));
            o.put("ram", ram());
            o.put("ramReal", ramReal());
            o.put("swap", memSwapText());
            o.put("cpu", cpuName());

            boolean root = hasRoot();
            o.put("root", root);
            o.put("su", suExists());

            // 管理器探测（包名表统一放在 Root.MANAGERS）
            JSONArray arr = new JSONArray();
            Set<String> seen = new HashSet<String>();
            for (String[] m : Root.MANAGERS) {
                if (!seen.add(m[1])) continue;
                String v = version(a, m[1]);
                if (!v.isEmpty()) {
                    arr.put(new JSONObject().put("name", m[0]).put("pkg", m[1]).put("ver", v)
                            .put("icon", icon(a, m[1])));
                }
            }
            if (arr.length() == 0 && root) {
                String name = "";
                if (!Shell.su("[ -d /data/adb/ksu ] && echo 1", 6000).out.isEmpty()) name = "KernelSU";
                else if (!Shell.su("[ -d /data/adb/ap ] && echo 1", 6000).out.isEmpty()) name = "APatch";
                else if (!Shell.su("[ -d /data/adb/magisk ] && echo 1", 6000).out.isEmpty()) name = "Magisk";
                if (!name.isEmpty()) arr.put(new JSONObject().put("name", name).put("pkg", "").put("ver", "已加载"));
            }
            o.put("managers", arr);

            o.put("selinux", Root.selinux());
            o.put("dark", isDark());
            Root.detect(a);
            o.put("rootKind", Root.kind == Root.MAGISK ? "magisk"
                    : Root.kind == Root.KSU ? "ksu"
                    : Root.kind == Root.APATCH ? "apatch" : "none");
            o.put("rootName", Root.name);
            o.put("rootVer", Root.version);
            o.put("rootBin", Root.bin);
            Rom.detect();
            Rom.pmBlocked(a);          // 预热 pm 拦截探测，首页体检就不用再等
            o.put("vendor", Rom.vendor);
            o.put("vendorLabel", Rom.vendorLabel);
            o.put("romName", Rom.romName);
            o.put("partitionDir", Rom.blockBy);
        } catch (Exception e) {
            try { o.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) {}
        }
        return o.toString();
    }

    private static boolean isDark() {
        try {
            int ui = android.content.res.Resources.getSystem().getConfiguration().uiMode;
            return (ui & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } catch (Exception e) { return false; }
    }

    /** /proc/meminfo 的 MemTotal / SwapTotal（单位 KB） */
    private static long[] meminfo() {
        long total = 0, swap = 0;
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"));
            String l;
            while ((l = r.readLine()) != null) {
                if (l.startsWith("MemTotal:")) total = parseKb(l);
                else if (l.startsWith("SwapTotal:")) swap = parseKb(l);
            }
            r.close();
        } catch (Exception ignored) {}
        // MIUI/HyperOS 的「内存扩展」有的走 swapfile 而不是 zram，
        // SwapTotal 可能是 0，这里用 /proc/swaps 再确认一次
        long swapByFile = swapsTotalKb();
        if (swapByFile > swap) swap = swapByFile;
        return new long[]{total, swap};
    }

    /** /proc/swaps 里各分区的 Size 列合计（KB） */
    private static long swapsTotalKb() {
        long sum = 0;
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/swaps"));
            String l;
            boolean first = true;
            while ((l = r.readLine()) != null) {
                if (first) { first = false; continue; }  // 表头
                String[] p = l.trim().split("\\s+");
                if (p.length >= 4) {
                    try { sum += Long.parseLong(p[3]); } catch (Throwable ignored) { }
                }
            }
            r.close();
        } catch (Throwable ignored) { }
        return sum;
    }

    private static long parseKb(String line) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)").matcher(line);
            return m.find() ? Long.parseLong(m.group(1)) : 0;
        } catch (Exception e) { return 0; }
    }

    /** 常见内存档位；MemTotal 会因内核保留少 0.5-1 GB，向上归到标称值 */
    private static final int[] RAM_TIERS = {1, 2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128};

    static int nominalGb(long realBytes) {
        double gb = realBytes / 1024.0 / 1024 / 1024;
        for (int t : RAM_TIERS) {
            if (gb <= t + 0.01) return t;
        }
        return (int) Math.round(gb);
    }

    /** 内存主显示：标称 GB + 虚拟内存（swap/zram） */
    private static String ram() {
        long[] m = meminfo();
        if (m[0] <= 0) return "";
        long real = m[0] * 1024L;
        int nominal = nominalGb(real);
        long swap = m[1] * 1024L;
        // 物理内存用标称档位（MemTotal 必然比标称少 0.5-1 GB，内核保留），
        // 虚拟内存取 SwapTotal（zram）。两者都来自 /proc/meminfo，不估算。
        long swapGb = swap > 0 ? Math.round(swap / 1024.0 / 1024 / 1024) : 0;
        if (swapGb >= 1) return String.format(Locale.US, "%d GB + %d GB 虚拟", nominal, swapGb);
        return String.format(Locale.US, "%d GB", nominal);
    }

    private static String memSwapText() {
        long[] m = meminfo();
        if (m[1] <= 0) return "";
        return String.format(Locale.US, "%.1f GB", m[1] * 1024.0 / 1024 / 1024 / 1024);
    }

    /** 详情里保留真实值，避免"标称 16 实际 15.3"的困惑 */
    static String ramReal() {
        long[] m = meminfo();
        if (m[0] <= 0) return "";
        return String.format(Locale.US, "%.2f GB 可用（MemTotal）",
                m[0] * 1024.0 / 1024 / 1024 / 1024);
    }

    static String cpuName() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"));
            String l, hw = "";
            while ((l = r.readLine()) != null) {
                if (l.startsWith("Hardware")) hw = l.substring(l.indexOf(':') + 1).trim();
                else if (l.startsWith("model name")) hw = l.substring(l.indexOf(':') + 1).trim();
            }
            r.close();
            if (!hw.isEmpty()) return hw;
        } catch (Exception ignored) {}
        return Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
    }

    /** 应用图标转 base64 PNG（首页展示当前管理器） */
    static String icon(Activity a, String pkg) {
        try {
            android.graphics.drawable.Drawable d = a.getPackageManager().getApplicationIcon(pkg);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                    96, 96, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            d.setBounds(0, 0, 96, 96);
            d.draw(c);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, bo);
            bmp.recycle();
            return android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
        } catch (Exception e) { return ""; }
    }

    static String cap(String s) {
        if (s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
}
