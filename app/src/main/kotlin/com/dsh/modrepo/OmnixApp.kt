package com.dsh.modrepo

import android.app.Application
import com.dsh.omnix.core.system.PrivilegeManager

class OmnixApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PrivilegeManager.init()
    }
}
