package com.dsh.omnix.core.engines

import android.content.Context
import android.content.pm.PackageManager
import com.dsh.omnix.core.system.AppStateAction
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.RomDetector
import com.dsh.omnix.core.system.RomVendor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SystemUpdaterStatus(
    val vendorLabel: String,
    val packages: List<String>,
    val allFrozen: Boolean
)

/**
 * One-tap freeze / restore for OEM OTA system updater packages so rooted devices
 * don't accidentally auto-update and lose Root.
 */
object SystemUpdateBlocker {

    private val updaterPackagesByVendor: Map<RomVendor, List<String>> = mapOf(
        RomVendor.XIAOMI to listOf("com.android.updater", "com.miui.systemAdSolution"),
        RomVendor.OPPO to listOf("com.oplus.ota", "com.oppo.ota", "com.oneplus.opbackup"),
        RomVendor.VIVO to listOf("com.bbk.updater", "com.vivo.abe"),
        RomVendor.HONOR to listOf("com.hihonor.android.hwouc", "com.huawei.android.hwouc"),
        RomVendor.HUAWEI to listOf("com.huawei.android.hwouc"),
        RomVendor.SAMSUNG to listOf("com.wssyncmldm", "com.sec.android.soagent"),
        RomVendor.MEIZU to listOf("com.meizu.flyme.update"),
        RomVendor.NUBIA to listOf("cn.nubia.systemupdate", "com.zte.zdm"),
        RomVendor.MOTOROLA to listOf("com.motorola.ccc.ota"),
        RomVendor.NOTHING to listOf("com.nothing.ota", "com.android.dynsystem"),
        RomVendor.GOOGLE to listOf("com.google.android.factoryota"),
        RomVendor.AOSP to listOf("org.lineageos.updater", "com.android.updater")
    )

    suspend fun inspect(context: Context): SystemUpdaterStatus = withContext(Dispatchers.IO) {
        val rom = RomDetector.detect(context)
        val candidates = updaterPackagesByVendor[rom.vendor].orEmpty()
        val pm = context.packageManager
        val installed = candidates.filter { pkg ->
            runCatching { pm.getPackageInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS) != null }.getOrDefault(false)
        }
        val allDisabled = installed.isNotEmpty() && installed.all { pkg ->
            runCatching { !pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS).enabled }.getOrDefault(false)
        }
        SystemUpdaterStatus(
            vendorLabel = rom.romName,
            packages = installed,
            allFrozen = allDisabled
        )
    }

    suspend fun setSystemUpdateFrozen(context: Context, freeze: Boolean): OpResult<String> {
        val status = inspect(context)
        if (status.packages.isEmpty()) {
            return OpResult.error(ErrorCode.NOT_FOUND, "未在当前 ${status.vendorLabel} 检测到已知系统更新包")
        }
        return AppGovernanceEngine.applyAppAction(
            context = context,
            packages = status.packages,
            action = if (freeze) AppStateAction.DISABLE else AppStateAction.ENABLE
        )
    }
}
