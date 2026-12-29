package com.dsh.modrepo

import android.app.Application
import android.content.Intent
import com.dsh.omnix.core.system.PrivilegeManager
import java.io.PrintWriter
import java.io.StringWriter

class OmnixApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashHandler()
        runCatching { PrivilegeManager.init() }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val intent = Intent(this, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(CrashActivity.EXTRA_TRACE, sw.toString().take(8000))
                }
                startActivity(intent)
                android.os.Process.killProcess(android.os.Process.myPid())
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }
}
