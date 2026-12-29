package com.dsh.modrepo.tiles

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.dsh.modrepo.MainActivity
import com.dsh.omnix.core.engines.SystemlessHostsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.N)
class OmnixRebootTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "高级重启"
            updateTile()
        }
    }

    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("open_route", "tool/reboot")
        }
        startActivityAndCollapseCompat(intent)
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class OmnixHostsTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        scope.launch {
            val status = SystemlessHostsEngine.inspectStatus(applicationContext)
            qsTile?.apply {
                state = if (status.isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                label = if (status.isActive) "Hosts 开启" else "Hosts 暂停"
                updateTile()
            }
        }
    }

    override fun onClick() {
        scope.launch {
            val status = SystemlessHostsEngine.inspectStatus(applicationContext)
            SystemlessHostsEngine.setPaused(applicationContext, pause = status.isActive)
            val after = SystemlessHostsEngine.inspectStatus(applicationContext)
            qsTile?.apply {
                state = if (after.isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                label = if (after.isActive) "Hosts 开启" else "Hosts 暂停"
                updateTile()
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.N)
class OmnixFreezeTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        val first = com.dsh.omnix.core.engines.FreezePresetStore.listGroups(applicationContext).firstOrNull()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = first?.let { "冻结：${it.name}" } ?: "应用冻结"
            updateTile()
        }
    }

    override fun onClick() {
        val first = com.dsh.omnix.core.engines.FreezePresetStore.listGroups(applicationContext).firstOrNull()
        if (first != null && first.packages.isNotEmpty()) {
            scope.launch {
                com.dsh.omnix.core.engines.AppGovernanceEngine.applyAppAction(
                    applicationContext,
                    first.packages,
                    com.dsh.omnix.core.system.AppStateAction.DISABLE
                )
            }
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("open_route", "tool/freeze")
        }
        startActivityAndCollapseCompat(intent)
    }
}

@RequiresApi(Build.VERSION_CODES.N)
private fun TileService.startActivityAndCollapseCompat(intent: Intent) {
    if (Build.VERSION.SDK_INT >= 34) {
        val pi = android.app.PendingIntent.getActivity(
            this,
            0,
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        startActivityAndCollapse(pi)
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}
