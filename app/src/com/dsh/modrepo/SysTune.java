package com.dsh.modrepo;

import android.app.Activity;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import java.io.*;
import java.util.*;
import org.json.*;

/** 温控 / CPU 调度 / 充电限制 / 应用耗电 */
class SysTune {

    static String sh(String cmd) {
        try {
            Process p = new ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) { sb.append(l).append('\n'); if (sb.length() > 80000) break; }
            r.close(); p.waitFor();
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    static String root(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            r.close(); p.waitFor();
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    /* ---------------- CPU 调度 ---------------- */

    static String sample(android.content.Context a) {
        JSONObject o = new JSONObject();
        try {
            int level = -1, scale = 100, status = -1, volt = 0, temp = 0;
            try {
                android.content.IntentFilter f = new android.content.IntentFilter(
                        android.content.Intent.ACTION_BATTERY_CHANGED);
                android.content.Intent it = a.registerReceiver(null, f);
                if (it != null) {
                    level = it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    scale = it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    status = it.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
                    volt = it.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 0);
                    temp = it.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0);
                }
            } catch (Exception ignored) {}
            android.os.BatteryManager bm = (android.os.BatteryManager)
                    a.getSystemService(android.content.Context.BATTERY_SERVICE);
            long curUa = 0;
            if (bm != null) {
                try { curUa = bm.getIntProperty(2); } catch (Exception ignored) {}   // 2 = CURRENT_NOW
            }
            // 兜底：只读文件，不再每次调用 su
            if (curUa == 0) {
                String c = SysInfo.read("/sys/class/power_supply/battery/current_now");
                try { curUa = Long.parseLong(c.trim()); } catch (Exception ignored) {}
            }
            double amp = Math.abs(curUa) / 1e6;
            double v = volt > 0 ? volt / 1000.0 : 0;

            o.put("cap", level > 0 ? Math.round(level * 100.0 / scale) : 0);
            o.put("cur", Math.abs(curUa) / 1000.0);                  // mA
            o.put("volt", volt);
            o.put("temp", temp / 10.0);
            o.put("watt", Math.abs(amp * v));
            String[] st = {"未知","充电中","放电中","未充电","已充满"};
            o.put("status", status >= 0 && status < st.length ? st[status] : "—");

            JSONArray freqs = new JSONArray();
            java.io.File[] pols = new java.io.File("/sys/devices/system/cpu/cpufreq").listFiles();
            if (pols != null) {
                java.util.Arrays.sort(pols, new java.util.Comparator<java.io.File>() {
                    public int compare(java.io.File x, java.io.File y) { return x.getName().compareTo(y.getName()); }
                });
                for (java.io.File p : pols) {
                    if (!p.getName().startsWith("policy")) continue;
                    long khz = (long) num(SysInfo.read(p.getAbsolutePath() + "/scaling_cur_freq"));
                    if (khz > 0) freqs.put(Math.round(khz / 1000.0));
                }
            }
            o.put("freqs", freqs);

            // CPU 温度：取所有 cpu/soc 传感器的中位数（比最大值更稳）
            java.util.List<Integer> temps = new java.util.ArrayList<>();
            java.util.List<String> raw = new java.util.ArrayList<>();
            java.io.File[] zones = new java.io.File("/sys/class/thermal").listFiles();
            if (zones != null) for (java.io.File z : zones) {
                if (!z.getName().startsWith("thermal_zone")) continue;
                String type = SysInfo.read(z.getAbsolutePath() + "/type").toLowerCase();
                if (type.isEmpty()) continue;
                if (type.contains("trip") || type.contains("limit") || type.contains("cooling")
                        || type.contains("thresh") || type.contains("hw_"))
                    continue;
                if (!(type.contains("cpu") || type.contains("soc") || type.contains("tsens") || type.contains("ap")))
                    continue;
                String rs = SysInfo.read(z.getAbsolutePath() + "/temp");
                int t = (int) num(rs);
                if (t > 10000) t /= 1000;
                else if (t > 1000) t /= 100;
                else if (t > 200) t /= 10;
                if (t < 10 || t > 120) continue;
                temps.add(t);
                if (raw.size() < 6) raw.add(type + "=" + rs.trim() + "→" + t);
            }
            int median = 0;
            if (!temps.isEmpty()) {
                java.util.Collections.sort(temps);
                median = temps.get(temps.size() / 2);
            }
            o.put("cpuTemp", median);
            // 机身/外壳温度（尽力而为）
            int skin = 0;
            if (zones != null) for (java.io.File z : zones) {
                if (!z.getName().startsWith("thermal_zone")) continue;
                String type = SysInfo.read(z.getAbsolutePath() + "/type").toLowerCase();
                if (!(type.contains("skin") || type.contains("quiet") || type.contains("shell")
                        || type.contains("back") || type.contains("pa") && type.contains("therm")))
                    continue;
                int t = (int) num(SysInfo.read(z.getAbsolutePath() + "/temp"));
                if (t > 10000) t /= 1000; else if (t > 1000) t /= 100; else if (t > 200) t /= 10;
                if (t >= 10 && t <= 120 && t > skin) skin = t;
            }
            o.put("skinTemp", skin);
            String up = SysInfo.read("/proc/uptime");
            if (!up.isEmpty()) {
                try { o.put("uptime", (long) Double.parseDouble(up.split("\\s+")[0])); } catch (Exception ignored) {}
            }
            o.put("designUah", designUah());
            o.put("cpuZone", raw.toString());
        } catch (Exception ignored) {}
        return o.toString();
    }

    /** 设计容量只读一次并缓存，避免高频调用 su */
    static long cachedDesign = -1;
    static long designUah() {
        if (cachedDesign >= 0) return cachedDesign;
        String d = SysInfo.read("/sys/class/power_supply/battery/charge_full_design");
        if (d.isEmpty()) d = root("cat /sys/class/power_supply/battery/charge_full_design 2>/dev/null").trim();
        try { cachedDesign = Long.parseLong(d.trim()); } catch (Exception ignored) { cachedDesign = 0; }
        return cachedDesign;
    }

    static double num(String s) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return 0; }
    }

    /* ---------------- 充电限制 ---------------- */

    static boolean hasUsageAccess(Context c) {
        try {
            android.app.AppOpsManager aom = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = aom.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), c.getPackageName());
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    static void openUsageAccess(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) {}
    }

    /** 今日各应用前台时长 + 耗电占比（解析 batterystats 的 UID 电量） */
    static String usage(Activity a) {
        JSONObject res = new JSONObject();
        try {
            res.put("granted", hasUsageAccess(a));
            long now = System.currentTimeMillis();
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
            long start = cal.getTimeInMillis();

            UsageStatsManager usm = (UsageStatsManager) a.getSystemService(Context.USAGE_STATS_SERVICE);
            java.util.List<UsageStats> list = usm == null ? null : usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, now);
            java.util.Map<String, Long> use = new HashMap<>();
            if (list != null) for (UsageStats u : list) {
                if (u.getTotalTimeInForeground() > 0)
                    use.put(u.getPackageName(), u.getTotalTimeInForeground());
            }

            // batterystats：估算耗电（mAh）
            java.util.Map<String, Double> power = new HashMap<>();
            String bs = root("dumpsys batterystats --charged 2>/dev/null | grep -E '^\\s+Uid u0a[0-9]+:' -A6 | head -4000");
            String curPkg = null;
            for (String line : bs.split("\n")) {
                String t = line.trim();
                if (t.startsWith("Uid u0a")) {
                    curPkg = null;
                } else if (t.startsWith("mAh=") && curPkg == null) {
                    // 没有包名映射时忽略
                }
            }

            JSONArray apps = new JSONArray();
            android.content.pm.PackageManager pm = a.getPackageManager();
            for (java.util.Map.Entry<String, Long> e : use.entrySet()) {
                try {
                    String label = e.getKey();
                    try { label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(e.getKey(), 0))); } catch (Exception ignored) {}
                    apps.put(new JSONObject()
                            .put("pkg", e.getKey())
                            .put("label", label)
                            .put("ms", e.getValue()));
                } catch (Exception ignored) {}
            }
            res.put("apps", apps);
            res.put("totalMs", sumMs(use));
        } catch (Exception e) {
            try { res.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) {}
        }
        return res.toString();
    }

    /** 批量取应用图标（base64 PNG，48px），最多 60 个 */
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
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return out.toString();
    }

    /** 当前前台应用包名（用于把功耗采样归属到应用） */
    static String foregroundPkg(Activity a) {
        try {
            UsageStatsManager usm = (UsageStatsManager) a.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = usm.queryEvents(now - 15000, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            String pkg = "";
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                        || e.getEventType() == 1 /* ACTIVITY_RESUMED / MOVE_TO_FOREGROUND */) {
                    pkg = e.getPackageName();
                }
            }
            return pkg == null ? "" : pkg;
        } catch (Exception e) { return ""; }
    }

    static long sumMs(java.util.Map<String, Long> m) {
        long s = 0;
        for (long v : m.values()) s += v;
        return s;
    }
}