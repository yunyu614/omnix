package com.dsh.modrepo;

import android.content.Context;
import android.content.SharedPreferences;

/** 本机配置：全部走 SharedPreferences，不联网、不外发 */
final class Cfg {

    private static final String FILE = "omnix";

    private Cfg() {}

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String get(Context c, String k, String def) {
        try {
            String v = p(c).getString(k, def);
            return v == null ? def : v;
        } catch (Exception e) { return def; }
    }

    static void set(Context c, String k, String v) {
        try { p(c).edit().putString(k, v).apply(); } catch (Exception ignored) {}
    }

    static void del(Context c, String k) {
        try { p(c).edit().remove(k).apply(); } catch (Exception ignored) {}
    }

    static boolean flag(Context c, String k) {
        return "1".equals(get(c, k, "0"));
    }

    static void setFlag(Context c, String k, boolean on) {
        set(c, k, on ? "1" : "0");
    }

    static long num(Context c, String k, long def) {
        try { return Long.parseLong(get(c, k, String.valueOf(def))); }
        catch (Exception e) { return def; }
    }

    static void setNum(Context c, String k, long v) {
        set(c, k, String.valueOf(v));
    }
}
