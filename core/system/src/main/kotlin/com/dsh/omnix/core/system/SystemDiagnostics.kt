package com.dsh.omnix.core.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaDrm
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class BatteryHealthInfo(
    val level: Int,
    val status: String,
    val temperatureC: Float,
    val voltageMv: Int,
    val currentMa: Int?,
    val powerWatts: Float?,
    val cycleCount: Int?,
    val designCapacityMah: Int?,
    val fullCapacityMah: Int?,
    val healthPercent: Int?,
    val technology: String
)

@Serializable
data class IntegrityCheckItem(
    val name: String,
    val value: String,
    val status: String, // OK, WARN, INFO
    val hint: String = ""
)

@Serializable
data class HardwareProfile(
    val model: String,
    val brand: String,
    val device: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val kernelVersion: String,
    val socHardware: String,
    val supportedAbis: String,
    val totalRamGb: String,
    val storageSummary: String,
    val widevineLevel: String
)

@Serializable
data class WifiCredential(
    val ssid: String,
    val security: String,
    val password: String
)

@Serializable
data class CleanableTarget(
    val id: String,
    val title: String,
    val path: String,
    val sizeBytes: Long,
    val description: String
)

object SystemDiagnostics {

    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    suspend fun readHardwareProfile(context: Context): HardwareProfile = withContext(Dispatchers.IO) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamGb = "%.1f GB".format(memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorage = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
        val availStorage = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val usedStorage = totalStorage - availStorage

        val kernel = ShellExecutor.sh("uname -r", 3_000L).stdout.trim().ifEmpty { System.getProperty("os.version").orEmpty() }
        val soc = ShellExecutor.sh("getprop ro.soc.model; getprop ro.board.platform", 3_000L)
            .stdout.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: Build.HARDWARE

        val widevine = runCatching {
            val drm = MediaDrm(WIDEVINE_UUID)
            val lvl = drm.getPropertyString("securityLevel")
            drm.close()
            lvl
        }.getOrDefault("未知")

        HardwareProfile(
            model = Build.MODEL,
            brand = Build.BRAND,
            device = Build.DEVICE,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "未知",
            kernelVersion = kernel,
            socHardware = soc,
            supportedAbis = Build.SUPPORTED_ABIS.joinToString(", "),
            totalRamGb = totalRamGb,
            storageSummary = "%.1f / %.1f GB".format(usedStorage, totalStorage),
            widevineLevel = widevine
        )
    }

    /**
     * Pure read-only battery health & power telemetry across Qualcomm / MediaTek / Samsung / Pixel.
     */
    suspend fun readBatteryHealth(context: Context): BatteryHealthInfo = withContext(Dispatchers.IO) {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifEmpty { "Li-ion" }
        val statusInt = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val status = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "充电中"
            BatteryManager.BATTERY_STATUS_FULL -> "已充满"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "放电中"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "未充电"
            else -> "未知"
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val rawCurrent = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = when {
            rawCurrent == Int.MIN_VALUE || rawCurrent == 0 -> null
            kotlin.math.abs(rawCurrent) > 10_000 -> rawCurrent / 1000
            else -> rawCurrent
        }
        val watts = if (currentMa != null && voltageMv > 0) {
            kotlin.math.abs(currentMa * voltageMv / 1_000_000f)
        } else null

        var cycles: Int? = null
        var designMah: Int? = null
        var fullMah: Int? = null

        val mode = PrivilegeManager.state.value.mode
        val sysCmd = "for p in /sys/class/power_supply/battery/cycle_count /sys/class/power_supply/bms/cycle_count; do [ -r \"\$p\" ] && echo \"CYC:\$(cat \$p)\" && break; done; " +
            "for p in /sys/class/power_supply/battery/charge_full_design /sys/class/power_supply/bms/charge_full_design; do [ -r \"\$p\" ] && echo \"DES:\$(cat \$p)\" && break; done; " +
            "for p in /sys/class/power_supply/battery/charge_full /sys/class/power_supply/bms/charge_full; do [ -r \"\$p\" ] && echo \"FUL:\$(cat \$p)\" && break; done"
        val out = if (mode == PrivilegeMode.ROOT) ShellExecutor.su(sysCmd, 5_000L).stdout else ShellExecutor.sh(sysCmd, 4_000L).stdout
        for (line in out.lineSequence()) {
            when {
                line.startsWith("CYC:") -> cycles = line.removePrefix("CYC:").trim().toIntOrNull()
                line.startsWith("DES:") -> designMah = normalizeMicroToMah(line.removePrefix("DES:").trim().toLongOrNull())
                line.startsWith("FUL:") -> fullMah = normalizeMicroToMah(line.removePrefix("FUL:").trim().toLongOrNull())
            }
        }
        val healthPct = if (designMah != null && fullMah != null && designMah > 0) {
            ((fullMah * 100.0) / designMah).toInt().coerceIn(1, 100)
        } else null

        BatteryHealthInfo(
            level = pct,
            status = status,
            temperatureC = tempC,
            voltageMv = voltageMv,
            currentMa = currentMa,
            powerWatts = watts,
            cycleCount = cycles,
            designCapacityMah = designMah,
            fullCapacityMah = fullMah,
            healthPercent = healthPct,
            technology = tech
        )
    }

    private fun normalizeMicroToMah(raw: Long?): Int? {
        if (raw == null || raw <= 0) return null
        return when {
            raw > 100_000 -> (raw / 1000).toInt()
            else -> raw.toInt()
        }
    }

    suspend fun runIntegrityCheck(context: Context, rom: RomInfo, root: RootInfo): List<IntegrityCheckItem> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<IntegrityCheckItem>()
            val mode = PrivilegeManager.state.value.mode

            val selinux = if (mode == PrivilegeMode.ROOT) {
                ShellExecutor.su("getenforce 2>/dev/null", 4_000L).stdout.trim()
            } else {
                ShellExecutor.sh("getenforce 2>/dev/null", 4_000L).stdout.trim()
            }.ifEmpty { "不可读" }
            items += IntegrityCheckItem(
                name = "SELinux 状态",
                value = selinux,
                status = if (selinux.equals("Enforcing", true)) "OK" else "WARN",
                hint = if (selinux.equals("Permissive", true)) "宽容模式易触发部分金融类应用检测" else "正常强制模式"
            )

            val vbState = ShellExecutor.sh("getprop ro.boot.verifiedbootstate", 3_000L).stdout.trim().ifEmpty { "未知" }
            val flashLocked = ShellExecutor.sh("getprop ro.boot.flash.locked", 3_000L).stdout.trim()
            items += IntegrityCheckItem(
                name = "Bootloader 锁状态",
                value = "$vbState (locked=${flashLocked.ifEmpty { "?" }})",
                status = if (vbState == "green") "OK" else "INFO",
                hint = if (vbState == "orange") "已解锁 Bootloader，强完整性需依赖 TrickyStore/Keybox" else ""
            )

            items += IntegrityCheckItem(
                name = "Root 后端",
                value = root.label,
                status = if (root.kind != RootKind.NONE) "OK" else "INFO",
                hint = if (root.managerPackage.isNotEmpty()) "管理器包名：${root.managerPackage}" else ""
            )

            items += IntegrityCheckItem(
                name = "分区与槽位",
                value = (if (rom.isAbDevice) "A/B (${rom.slotSuffix})" else "单槽") +
                    if (rom.isDynamicPartitions) " · 动态分区" else "",
                status = "INFO",
                hint = "节点目录：${rom.blockByNameDir}"
            )

            if (mode == PrivilegeMode.ROOT) {
                val modCheck = ShellExecutor.su(
                    "ls /data/adb/modules 2>/dev/null | tr '\n' ','",
                    5_000L
                ).stdout.lowercase()
                val zygiskImpl = when {
                    modCheck.contains("rezygisk") -> "ReZygisk"
                    modCheck.contains("zygisksu") || modCheck.contains("zygisknext") -> "ZygiskNext"
                    root.kind == RootKind.MAGISK -> "Magisk 内置 / 外部 Zygisk"
                    else -> "未检测到独立 Zygisk 模块"
                }
                items += IntegrityCheckItem("Zygisk 环境", zygiskImpl, "INFO")

                val pifPresent = modCheck.contains("playintegrity") || modCheck.contains("pif")
                val trickyPresent = modCheck.contains("tricky")
                items += IntegrityCheckItem(
                    name = "完整性生态模块",
                    value = buildList {
                        if (pifPresent) add("PlayIntegrityFix")
                        if (trickyPresent) add("TrickyStore")
                    }.joinToString(" + ").ifEmpty { "未安装" },
                    status = if (pifPresent || trickyPresent) "OK" else "INFO",
                    hint = "仅作环境透明观测，若使用机型伪装请注意与 PIF 属性冲突"
                )
            }
            items
        }

    suspend fun readLogs(
        source: String, // "logcat", "dmesg", "avc", "crash"
        filter: String = "",
        maxLines: Int = 250
    ): OpResult<List<String>> {
        val mode = PrivilegeManager.state.value.mode
        val cmd = when (source) {
            "dmesg" -> "dmesg | tail -n $maxLines"
            "avc" -> "logcat -d -v time | grep -i 'avc: denied' | tail -n $maxLines"
            "crash" -> "logcat -d -b crash -v time | tail -n $maxLines"
            else -> "logcat -d -v time -t $maxLines"
        }
        val run = when {
            mode == PrivilegeMode.ROOT -> ShellExecutor.su(cmd, 12_000L)
            mode == PrivilegeMode.SHIZUKU && source != "dmesg" -> ShellExecutor.shizuku(cmd, 12_000L)
            source == "logcat" -> ShellExecutor.sh("logcat -d -v time -t $maxLines", 8_000L)
            else -> return OpResult.error(ErrorCode.NO_ROOT, "读取 $source 需要 Root 权限")
        }
        val lines = run.combined.lines()
            .filter { it.isNotBlank() }
            .filter { filter.isBlank() || it.contains(filter, ignoreCase = true) }
        return OpResult.success(lines, "已读取 ${lines.size} 行日志")
    }

    /**
     * Reads saved Wi-Fi SSID & PSK across Android 8–16 config paths.
     */
    suspend fun readWifiPasswords(): OpResult<List<WifiCredential>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "查看已保存 Wi-Fi 密码需要 Root 权限")
        }
        val pathCmd = "for f in " +
            "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml " +
            "/data/misc/wifi/WifiConfigStore.xml " +
            "/data/misc/wifi/wpa_supplicant.conf; " +
            "do [ -f \"\$f\" ] && echo \"\$f\" && break; done"
        val found = ShellExecutor.su(pathCmd, 6_000L).stdout.trim()
        if (found.isEmpty()) {
            return OpResult.error(ErrorCode.NOT_FOUND, "未找到系统 Wi-Fi 配置文件")
        }
        val content = ShellExecutor.su("cat ${ShellExecutor.quote(found)}", 10_000L).stdout
        val list = mutableListOf<WifiCredential>()
        if (found.endsWith(".xml")) {
            val blockRegex = Regex("<WifiConfiguration>([\\s\\S]*?)</WifiConfiguration>")
            val ssidRegex = Regex("name=\"SSID\">(&quot;)?(.*?)(&quot;)?</string>")
            val pskRegex = Regex("name=\"PreSharedKey\">(&quot;)?(.*?)(&quot;)?</string>")
            val saeRegex = Regex("name=\"SecurityType\"\\s+value=\"(\\d+)\"")
            for (m in blockRegex.findAll(content)) {
                val block = m.groupValues[1]
                val ssid = ssidRegex.find(block)?.groupValues?.getOrNull(2)?.trim('"').orEmpty()
                if (ssid.isEmpty()) continue
                val psk = pskRegex.find(block)?.groupValues?.getOrNull(2)?.trim('"').orEmpty()
                val sec = if (psk.isEmpty()) "开放 / 企业" else if (saeRegex.find(block)?.groupValues?.getOrNull(1) == "4") "WPA3" else "WPA/WPA2"
                list += WifiCredential(ssid = ssid, security = sec, password = psk.ifEmpty { "(无密码)" })
            }
        } else {
            val netRegex = Regex("network=\\{([\\s\\S]*?)\\}")
            val ssidRegex = Regex("ssid=\"(.*?)\"")
            val pskRegex = Regex("psk=\"(.*?)\"")
            for (m in netRegex.findAll(content)) {
                val block = m.groupValues[1]
                val ssid = ssidRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
                if (ssid.isEmpty()) continue
                val psk = pskRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
                list += WifiCredential(ssid = ssid, security = if (psk.isEmpty()) "开放" else "WPA", password = psk.ifEmpty { "(无密码)" })
            }
        }
        return OpResult.success(list.distinctBy { it.ssid }, "共读取 ${list.size} 条 Wi-Fi 配置")
    }

    suspend fun scanSafeCleanTargets(): OpResult<List<CleanableTarget>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "深度残留扫描需要 Root 权限")
        }
        val candidates = listOf(
            Triple("tmp", "临时脚本与调试缓存", "/data/local/tmp"),
            Triple("tombstones", "系统底层崩溃转储 (Tombstones)", "/data/tombstones"),
            Triple("anr", "应用无响应日志 (ANR)", "/data/anr"),
            Triple("dropbox", "系统诊断 DropBox 日志", "/data/system/dropbox"),
            Triple("dalvik_tmp", "残留安装临时文件", "/data/app/vmdl*.tmp")
        )
        val cmd = candidates.joinToString("; ") { (id, _, path) ->
            "SZ=\$(du -sb $path 2>/dev/null | awk '{s+=\$1} END {print s+0}'); echo \"$id:\$SZ\""
        }
        val out = ShellExecutor.su(cmd, 15_000L).stdout
        val sizes = out.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx > 0) line.substring(0, idx) to (line.substring(idx + 1).trim().toLongOrNull() ?: 0L) else null
        }.toMap()

        val result = candidates.map { (id, title, path) ->
            CleanableTarget(
                id = id,
                title = title,
                path = path,
                sizeBytes = sizes[id] ?: 0L,
                description = "仅清理明确安全的系统日志与临时缓存，不影响用户数据"
            )
        }
        return OpResult.success(result)
    }

    suspend fun cleanTargets(context: Context, targets: List<CleanableTarget>): OpResult<Long> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "清理系统残留需要 Root 权限")
        }
        val allowedPaths = setOf(
            "/data/local/tmp",
            "/data/tombstones",
            "/data/anr",
            "/data/system/dropbox",
            "/data/app/vmdl*.tmp"
        )
        var freed = 0L
        for (t in targets) {
            if (t.path !in allowedPaths) continue
            val cmd = if (t.path.contains('*')) "rm -rf ${t.path} 2>/dev/null" else "rm -rf ${t.path}/* 2>/dev/null"
            ShellExecutor.su(cmd, 15_000L)
            freed += t.sizeBytes
        }
        AuditLogger.log(context, "清理", "安全清理残留", targets.joinToString(",") { it.id }, true, "释放约 ${freed / 1024} KB")
        return OpResult.success(freed, "清理完成，释放约 ${formatBytes(freed)}")
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
