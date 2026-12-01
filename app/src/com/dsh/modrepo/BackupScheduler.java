package com.dsh.modrepo;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Calendar;

/**
 * 定时数据备份。
 *
 * 用 AlarmManager 每天在指定时间触发一次。HyperOS / ColorOS 对后台闹钟有限制，
 * 可能延迟几分钟到几十分钟，恢复运行后会自动补下一次，不影响日常使用。
 */
public class BackupScheduler {

    static final String PREF = "omnix_backup_sched";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return prefs(c).getBoolean("on", false); }
    static int hour(Context c) { return prefs(c).getInt("hour", 3); }
    static int minute(Context c) { return prefs(c).getInt("minute", 30); }
    static String apps(Context c) { return prefs(c).getString("apps", ""); }
    static String paths(Context c) { return prefs(c).getString("paths", ""); }
    static boolean telephony(Context c) { return prefs(c).getBoolean("tel", false); }

    static void save(Context c, boolean on, int h, int m, String appsCsv, String pathsCsv, boolean tel) {
        prefs(c).edit()
                .putBoolean("on", on)
                .putInt("hour", h)
                .putInt("minute", m)
                .putString("apps", appsCsv == null ? "" : appsCsv)
                .putString("paths", pathsCsv == null ? "" : pathsCsv)
                .putBoolean("tel", tel)
                .apply();
        if (on) schedule(c); else cancel(c);
    }

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c);
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour(c));
        cal.set(Calendar.MINUTE, minute(c));
        cal.set(Calendar.SECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1);
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        } catch (Exception ignored) {}
    }

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        try { am.cancel(pending(c)); } catch (Exception ignored) {}
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, BackupReceiver.class).setAction("com.dsh.modrepo.BACKUP_TICK");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 1001, i, flags);
    }

    /** 由 Receiver 调用：按保存的配置跑一次备份 */
    static void runOnce(Context c) {
        final String appsCsv = apps(c);
        final String pathsCsv = paths(c);
        final boolean tel = telephony(c);
        new Thread(new Runnable() {
            public void run() {
                if (!appsCsv.isEmpty()) AppData.backupMany(appsCsv.split(","), false);
                if (!pathsCsv.isEmpty()) AppData.backupPaths(pathsCsv, "gz");
                if (tel) AppData.backupTelephony("gz");
            }
        }).start();
    }

    /** 闹钟到点 */
    public static class BackupReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            try {
                runOnce(context);
            } catch (Exception ignored) {}
            // 每天重排下一次
            try { schedule(context); } catch (Exception ignored) {}
        }
    }
}
