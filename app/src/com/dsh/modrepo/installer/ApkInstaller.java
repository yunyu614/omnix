package com.dsh.modrepo.installer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;

/**
 * APK 图形安装器。
 *
 * 策略顺序：
 * 1) ACTION_VIEW + content:// URI（系统安装器或第三方安装器，最标准）；
 * 2) 找不到任何安装器时，退回 PackageInstaller Session；
 * 3) Root 静默安装只作为用户显式选择的备选路径，不默认使用。
 *
 * 所有方法都必须在后台线程之外调用（会弹 UI），结果通过回调返回。
 */
public final class ApkInstaller {

    /** 安装结果回调，ok=false 时 msg 给出具体原因 */
    public interface Result { void on(boolean ok, String msg); }

    private ApkInstaller() {}

    /**
     * 首选：用图形安装器打开 APK。
     *
     * @return null 表示已成功发起；非 null 是失败原因（调用方可据此决定是否降级）
     */
    public static String openGraphic(Activity act, File apk) {
        if (act == null || apk == null || !apk.isFile()) return "文件不存在";
        if (!apk.getName().toLowerCase().endsWith(".apk")) return "不是 APK 文件";

        // 先登记到共享目录，拿到 content://
        Uri uri = FileProviderCompat.stage(act, apk, apk.getName());
        if (uri == null) return "无法准备共享文件（私有目录不可写或文件越界）";

        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        try {
            act.startActivity(i);
            return null;
        } catch (ActivityNotFoundException e) {
            return "系统没有可用的 APK 安装器";
        } catch (SecurityException e) {
            return "安装器拒绝了文件访问权限: " + e.getMessage();
        } catch (Exception e) {
            return "打开安装器失败: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /**
     * 备用：PackageInstaller Session。
     *
     * 这条路不弹「未知来源」确认以外的界面，部分 ROM 会直接进入系统安装确认页。
     * 需要调用方持有 ACTIVITY 上下文。
     */
    public static void installViaSession(final Activity act, final File apk, final Result cb) {
        if (act == null || apk == null || !apk.isFile()) {
            if (cb != null) cb.on(false, "文件不存在");
            return;
        }
        if (Build.VERSION.SDK_INT < 21) {
            if (cb != null) cb.on(false, "系统版本过低，不支持 PackageInstaller");
            return;
        }
        new Thread(new Runnable() {
            public void run() {
                PackageInstaller.Session session = null;
                try {
                    PackageInstaller pi = act.getPackageManager().getPackageInstaller();
                    PackageInstaller.SessionParams p =
                            new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                    p.setAppPackageName(null);
                    int id = pi.createSession(p);
                    session = pi.openSession(id);
                    OutputStream out = session.openWrite("base.apk", 0, apk.length());
                    FileInputStream in = new FileInputStream(apk);
                    try {
                        byte[] buf = new byte[65536];
                        int n;
                        long done = 0;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            done += n;
                        }
                        session.fsync(out);
                    } finally {
                        try { in.close(); } catch (Exception ignored) {}
                        try { out.close(); } catch (Exception ignored) {}
                    }
                    session.commit(PendingIntentCompat.build(act, id).getIntentSender());
                    if (cb != null) cb.on(true, "已提交安装会话，请在系统弹窗中确认");
                } catch (Exception e) {
                    if (cb != null) cb.on(false, "PackageInstaller 失败: "
                            + e.getClass().getSimpleName() + ": " + e.getMessage());
                } finally {
                    if (session != null) {
                        try { session.close(); } catch (Exception ignored) {}
                    }
                }
            }
        }, "omnix-apkinstall").start();
    }

    /** 判断当前是否有能处理 APK 的 Activity（不弹 UI） */
    public static boolean hasGraphicInstaller(Context ctx) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://" + FileProviderCompat.AUTHORITY + "/probe.apk"),
                "application/vnd.android.package-archive");
        return ctx.getPackageManager().queryIntentActivities(i, 0).size() > 0;
    }

    /**
     * 文件类型判定（不看文件名里的关键词，只看扩展名 + ZIP 结构）：
     * apk / module / mtz / zip / other
     */
    public static String classify(File f) {
        if (f == null || !f.isFile()) return "other";
        String n = f.getName().toLowerCase();
        if (n.endsWith(".apk")) return "apk";
        if (n.endsWith(".mtz")) return "mtz";
        if (!n.endsWith(".zip")) return "other";
        // ZIP 里看 module.prop / description.xml 判定模块还是主题
        java.util.zip.ZipFile z = null;
        try {
            z = new java.util.zip.ZipFile(f);
            boolean module = z.getEntry("module.prop") != null
                    || z.getEntry("META-INF/com/google/android/update-binary") != null;
            boolean mtz = z.getEntry("description.xml") != null
                    && z.getEntry("fonts/") != null;
            if (module) return "module";
            if (mtz) return "mtz";
            return "zip";
        } catch (Exception e) {
            return "zip";
        } finally {
            if (z != null) try { z.close(); } catch (Exception ignored) {}
        }
    }
}
