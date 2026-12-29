package com.dsh.omnix.core.system

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class PrivilegeMode(val label: String) {
    ROOT("Root 满血"),
    SHIZUKU("Shizuku 通道"),
    NONE("基础模式")
}

data class PrivilegeState(
    val mode: PrivilegeMode = PrivilegeMode.NONE,
    val rootGranted: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuGranted: Boolean = false,
    val preferredChannel: PrivilegeMode? = null
)

object PrivilegeManager {

    private const val SHIZUKU_REQ_CODE = 3001
    private val _state = MutableStateFlow(PrivilegeState())
    val state: StateFlow<PrivilegeState> = _state.asStateFlow()

    private var listenersRegistered = false

    fun init() {
        if (listenersRegistered) return
        listenersRegistered = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky {
                updateShizukuFlags()
            }
            Shizuku.addBinderDeadListener {
                updateShizukuFlags()
            }
            Shizuku.addRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == SHIZUKU_REQ_CODE) {
                    val granted = grantResult == PackageManager.PERMISSION_GRANTED
                    updateShizukuFlags(forceGranted = granted)
                }
            }
        }
    }

    suspend fun refresh(context: Context, preferred: PrivilegeMode? = _state.value.preferredChannel): PrivilegeState {
        val rootOk = ShellExecutor.isRootAvailable()
        val shizukuAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuPerm = if (shizukuAlive) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else false

        val resolved = when {
            preferred == PrivilegeMode.SHIZUKU && shizukuPerm -> PrivilegeMode.SHIZUKU
            preferred == PrivilegeMode.NONE -> PrivilegeMode.NONE
            rootOk -> PrivilegeMode.ROOT
            shizukuPerm -> PrivilegeMode.SHIZUKU
            else -> PrivilegeMode.NONE
        }

        val next = PrivilegeState(
            mode = resolved,
            rootGranted = rootOk,
            shizukuRunning = shizukuAlive,
            shizukuGranted = shizukuPerm,
            preferredChannel = preferred
        )
        _state.value = next
        return next
    }

    fun requestShizukuPermission(): Boolean {
        return runCatching {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                updateShizukuFlags(forceGranted = true)
                true
            } else {
                Shizuku.requestPermission(SHIZUKU_REQ_CODE)
                true
            }
        }.getOrDefault(false)
    }

    private fun updateShizukuFlags(forceGranted: Boolean? = null) {
        val cur = _state.value
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = forceGranted ?: if (alive) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else false

        val resolved = when {
            cur.preferredChannel == PrivilegeMode.SHIZUKU && granted -> PrivilegeMode.SHIZUKU
            cur.preferredChannel == PrivilegeMode.NONE -> PrivilegeMode.NONE
            cur.rootGranted -> PrivilegeMode.ROOT
            granted -> PrivilegeMode.SHIZUKU
            else -> PrivilegeMode.NONE
        }
        _state.value = cur.copy(
            mode = resolved,
            shizukuRunning = alive,
            shizukuGranted = granted
        )
    }
}
