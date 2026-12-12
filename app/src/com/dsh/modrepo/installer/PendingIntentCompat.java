package com.dsh.modrepo.installer;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * PackageInstaller 的 IntentSender 包装。
 *
 * 用广播接收安装结果，避免依赖某个 Activity 存活。
 * 结果由 AndroidManifest 里注册的 {@link InstallResultReceiver} 接收，
 * 再转发给当前前台 Bridge（如果还活着）。
 */
final class PendingIntentCompat {

    static final String ACTION_RESULT = "com.dsh.modrepo.INSTALL_RESULT";
    static final String EXTRA_SESSION = "session";

    private PendingIntentCompat() {}

    static PendingIntent build(Context ctx, int sessionId) {
        Intent i = new Intent(ctx, InstallResultReceiver.class);
        i.setAction(ACTION_RESULT);
        i.putExtra(EXTRA_SESSION, sessionId);
        // FLAG_UPDATE_CURRENT 保证同 session 重复提交时不残留旧 extra
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(ctx, sessionId, i, flags);
    }
}
