package com.dsh.modrepo.installer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/**
 * 接收 PackageInstaller 的安装结果广播。
 *
 * 该接收器不持上下文，只把结果写到应用私有文件里，
 * 供下次进入界面时读取（避免依赖 Activity/WebView 存活）。
 */
public class InstallResultReceiver extends BroadcastReceiver {

    static final String DIR = "install-result";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        int sid = intent.getIntExtra(PendingIntentCompat.EXTRA_SESSION, -1);
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
        StringBuilder sb = new StringBuilder();
        sb.append("session=").append(sid).append('\n');
        sb.append("status=").append(status).append('\n');
        sb.append("package=").append(pkg == null ? "" : pkg).append('\n');
        sb.append("message=").append(msg == null ? "" : msg).append('\n');
        sb.append("ok=").append(status == PackageInstaller.STATUS_SUCCESS).append('\n');
        try {
            java.io.File d = new java.io.File(ctx.getFilesDir(), DIR);
            d.mkdirs();
            java.io.File f = new java.io.File(d, "last.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            try {
                out.write(sb.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // 接收器里不弹 toast，失败就丢，下次通过 InstallVerifier 兜底检查
        }
    }
}
