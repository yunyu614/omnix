package com.dsh.omnix.core.engines

import android.content.Context
import android.os.Environment
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.RomDetector
import com.dsh.omnix.core.system.RootDetector
import com.dsh.omnix.core.system.RootKind
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.RandomAccessFile

@Serializable
data class PartitionItem(
    val name: String,
    val blockPath: String,
    val sizeBytes: Long,
    val isCritical: Boolean
)

@Serializable
data class PayloadEntry(
    val name: String,
    val sizeBytes: Long,
    val sizeHuman: String,
    val opType: String = "FULL",
    val isIncremental: Boolean = false
)

enum class RebootTarget(val cmd: String, val label: String, val desc: String) {
    SYSTEM("reboot", "正常重启", "标准重启 Android 系统"),
    RECOVERY("reboot recovery", "重启到 Recovery", "进入系统恢复模式 / TWRP / OrangeFox"),
    BOOTLOADER("reboot bootloader", "重启到 Bootloader", "进入 Fastboot 刷机模式"),
    FASTBOOTD("reboot fastboot", "重启到 Fastbootd", "进入用户态动态分区 Fastbootd"),
    SAFE_MODE("setprop persist.sys.safemode 1 && reboot", "重启到安全模式", "临时禁用第三方应用与部分插件排错")
}

object FlashPartitionEngine {

    private val criticalPartitionNames = setOf(
        "efs", "sec_efs", "persist", "modemst1", "modemst2", "fsg", "fsc",
        "nvram", "nvdata", "nvcfg", "protect1", "protect2", "proinfo", "seccfg"
    )

    suspend fun listPartitions(context: Context): OpResult<List<PartitionItem>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "查看设备分区需要 Root 权限")
        }
        val rom = RomDetector.detect(context)
        val dir = rom.blockByNameDir
        val cmd = """
            for p in "$dir"/*; do
              [ -e "${'$'}p" ] || continue
              name="${'$'}(basename "${'$'}p")"
              sz="${'$'}(blockdev --getsize64 "${'$'}p" 2>/dev/null || echo 0)"
              printf '%s\t%s\t%s\n' "${'$'}name" "${'$'}p" "${'$'}sz"
            done
        """.trimIndent()
        val out = ShellExecutor.su(cmd, 15_000L).stdout
        val list = out.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 3) null
            else {
                val baseName = p[0].removeSuffix("_a").removeSuffix("_b")
                PartitionItem(
                    name = p[0],
                    blockPath = p[1],
                    sizeBytes = p[2].trim().toLongOrNull() ?: 0L,
                    isCritical = baseName in criticalPartitionNames
                )
            }
        }.sortedWith(compareByDescending<PartitionItem> { it.isCritical }.thenBy { it.name })
        return OpResult.success(list, "共发现 ${list.size} 个分区")
    }

    /**
     * Auto-detects whether this device uses init_boot (Android 13+ GKI 2.0) or boot for Root patching.
     */
    suspend fun detectRecommendedRootPartition(context: Context): String {
        val parts = listPartitions(context).data.orEmpty()
        val rom = RomDetector.detect(context)
        val suffix = rom.slotSuffix
        val names = parts.map { it.name }.toSet()
        return when {
            "init_boot$suffix" in names -> "init_boot$suffix"
            "init_boot" in names -> "init_boot"
            "boot$suffix" in names -> "boot$suffix"
            else -> "boot"
        }
    }

    suspend fun backupPartition(context: Context, partition: PartitionItem): OpResult<File> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "备份分区需要 Root 权限")
        }
        val outDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/Partitions"
        ).apply { mkdirs() }
        val outFile = File(outDir, "${partition.name}_${System.currentTimeMillis()}.img")
        val r = ShellExecutor.su(
            "dd if=${ShellExecutor.quote(partition.blockPath)} of=${ShellExecutor.quote(outFile.absolutePath)} bs=4M 2>&1 && sync",
            120_000L
        )
        AuditLogger.log(context, "分区", "备份分区", partition.name, r.ok, outFile.name)
        return if (r.ok && outFile.exists() && outFile.length() > 0L) {
            OpResult.success(outFile, "已备份 ${partition.name} 至 ${outFile.absolutePath}")
        } else {
            OpResult.error(ErrorCode.IO_ERROR, "备份分区失败", r.combined)
        }
    }

    /**
     * Platform-aware critical NVRAM / EFS / Persist backup (only backs up partitions present on this device).
     */
    suspend fun backupCriticalPartitions(context: Context): OpResult<File> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "字库关键分区备份需要 Root 权限")
        }
        val critical = listPartitions(context).data.orEmpty().filter { it.isCritical }
        if (critical.isEmpty()) {
            return OpResult.error(ErrorCode.NOT_FOUND, "未在当前设备识别到标准 EFS/Persist/NVRAM 关键分区")
        }
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/KeyBackup_${System.currentTimeMillis()}"
        ).apply { mkdirs() }
        var okCount = 0
        for (p in critical) {
            val out = File(dir, "${p.name}.img")
            val r = ShellExecutor.su(
                "dd if=${ShellExecutor.quote(p.blockPath)} of=${ShellExecutor.quote(out.absolutePath)} bs=4M 2>&1",
                60_000L
            )
            if (r.ok && out.exists() && out.length() > 0L) okCount++
        }
        AuditLogger.log(context, "分区", "字库关键分区备份", "${okCount}/${critical.size}", okCount > 0, dir.name)
        return OpResult.success(dir, "已备份 $okCount/${critical.size} 个关键分区至 ${dir.absolutePath}")
    }

    /**
     * Flashes an image to a target partition with mandatory Magic Header + size + auto-backup guardrails.
     */
    suspend fun flashPartitionSafely(
        context: Context,
        partition: PartitionItem,
        imageFile: File,
        autoBackupFirst: Boolean = true
    ): OpResult<String> = withContext(Dispatchers.IO) {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return@withContext OpResult.error(ErrorCode.NO_ROOT, "写入分区需要 Root 权限")
        }
        if (!imageFile.exists() || imageFile.length() == 0L) {
            return@withContext OpResult.error(ErrorCode.NOT_FOUND, "镜像文件不存在或为空")
        }
        if (partition.sizeBytes > 0 && imageFile.length() > partition.sizeBytes) {
            return@withContext OpResult.error(
                ErrorCode.INVALID,
                "镜像体积 (${imageFile.length()}) 超出目标分区容量 (${partition.sizeBytes})，已拒绝写入！"
            )
        }

        // Magic header verification
        val headerErr = verifyMagicHeader(partition.name, imageFile)
        if (headerErr != null) {
            return@withContext OpResult.error(ErrorCode.INVALID, headerErr)
        }

        if (autoBackupFirst) {
            val bak = backupPartition(context, partition)
            if (!bak.ok) {
                return@withContext OpResult.error(ErrorCode.IO_ERROR, "写入前自动备份原分区失败，已中止刷写", bak.detail)
            }
        }

        val r = ShellExecutor.su(
            "dd if=${ShellExecutor.quote(imageFile.absolutePath)} of=${ShellExecutor.quote(partition.blockPath)} bs=4M 2>&1 && sync",
            120_000L
        )
        AuditLogger.log(context, "分区", "安全刷写分区", "${partition.name} <- ${imageFile.name}", r.ok, r.combined)
        if (r.ok) OpResult.success(r.combined, "已安全写入 ${partition.name}，建议重启验证")
        else OpResult.error(ErrorCode.IO_ERROR, "写入分区失败", r.combined)
    }

    internal fun verifyMagicHeader(partName: String, file: File): String? {
        val base = partName.removeSuffix("_a").removeSuffix("_b").lowercase()
        val head = ByteArray(16)
        runCatching {
            RandomAccessFile(file, "r").use { it.readFully(head) }
        }.onFailure { return "无法读取镜像文件头：${it.message}" }

        val ascii8 = String(head, 0, 8, Charsets.US_ASCII)
        val ascii4 = String(head, 0, 4, Charsets.US_ASCII)
        val dtboMagic = (head[0].toInt() and 0xFF) == 0xD7 &&
            (head[1].toInt() and 0xFF) == 0xB7 &&
            (head[2].toInt() and 0xFF) == 0xAB &&
            (head[3].toInt() and 0xFF) == 0x1E

        return when (base) {
            "boot", "init_boot", "recovery" ->
                if (ascii8 != "ANDROID!") "镜像头校验失败：目标为 $base，但文件不是标准的 ANDROID! 引导镜像" else null
            "vendor_boot" ->
                if (ascii8 != "VNDRBOOT") "镜像头校验失败：目标为 vendor_boot，但文件头不是 VNDRBOOT" else null
            "vbmeta", "vbmeta_system", "vbmeta_vendor" ->
                if (ascii4 != "AVB0") "镜像头校验失败：目标为 $base，但文件头不是 AVB0" else null
            "dtbo" ->
                if (!dtboMagic) "镜像头校验失败：目标为 dtbo，但文件头不匹配 DTBO Magic (0xD7B7AB1E)" else null
            else -> null
        }
    }

    /**
     * Lists all extractable partitions from either a remote HTTP(S) OTA URL (via HTTP Range)
     * or a local OTA ZIP / payload.bin using bundled libpayload_dumper.so (`list -j`).
     */
    suspend fun listPayloadPartitions(context: Context, sourcePathOrUrl: String): OpResult<List<PayloadEntry>> =
        withContext(Dispatchers.IO) {
            val source = sourcePathOrUrl.trim()
            if (source.isEmpty()) {
                return@withContext OpResult.error(ErrorCode.INVALID, "请输入直链 URL 或选择本地文件")
            }
            val isUrl = source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)
            if (!isUrl && !File(source).exists()) {
                return@withContext OpResult.error(ErrorCode.NOT_FOUND, "本地文件不存在：$source")
            }
            val bin = File(context.applicationInfo.nativeLibraryDir, "libpayload_dumper.so")
            if (!bin.exists()) {
                return@withContext OpResult.error(ErrorCode.NOT_FOUND, "未找到内置 Payload 解包引擎 (libpayload_dumper.so)")
            }

            val r = ShellExecutor.sh(
                "${ShellExecutor.quote(bin.absolutePath)} list -j ${ShellExecutor.quote(source)} 2>&1",
                120_000L
            )
            if (!r.ok) {
                val hint = if (isUrl) "在线解析失败：链接可能不支持 HTTP Range、已过期或存在防盗链" else "本地包解析失败"
                return@withContext OpResult.error(ErrorCode.IO_ERROR, hint, r.combined.takeLast(500))
            }

            val raw = r.stdout.trim()
            val startIdx = minOf(
                raw.indexOf('[').let { if (it < 0) Int.MAX_VALUE else it },
                raw.indexOf('{').let { if (it < 0) Int.MAX_VALUE else it }
            )
            if (startIdx == Int.MAX_VALUE) {
                return@withContext OpResult.error(ErrorCode.INVALID, "引擎未返回分区 JSON 数据", r.combined.takeLast(400))
            }

            val entries = parsePayloadListJson(raw.substring(startIdx))
            if (entries.isEmpty()) {
                OpResult.error(ErrorCode.INVALID, "未能从该来源解析到可提取分区", r.combined.takeLast(400))
            } else {
                OpResult.success(entries, "解析成功：共 ${entries.size} 个可提取分区")
            }
        }

    /**
     * Selectively extracts one or more partitions from a remote HTTP(S) URL (via HTTP Range)
     * or a local OTA ZIP / payload.bin (`extract -o <dir> -c 4 -p <p1,p2>`).
     */
    suspend fun extractPayloadPartitions(
        context: Context,
        sourcePathOrUrl: String,
        partitionNames: List<String>,
        concurrency: Int = 4,
        onLine: (String) -> Unit = {}
    ): OpResult<File> = withContext(Dispatchers.IO) {
        val source = sourcePathOrUrl.trim()
        val cleanParts = partitionNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (source.isEmpty() || cleanParts.isEmpty()) {
            return@withContext OpResult.error(ErrorCode.INVALID, "请先解析来源并至少勾选一个分区")
        }
        val bin = File(context.applicationInfo.nativeLibraryDir, "libpayload_dumper.so")
        if (!bin.exists()) {
            return@withContext OpResult.error(ErrorCode.NOT_FOUND, "未找到内置 Payload 解包引擎")
        }
        val outDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/PayloadOut/${System.currentTimeMillis()}"
        ).apply { mkdirs() }

        val partsArg = cleanParts.joinToString(",")
        val cmd = "${ShellExecutor.quote(bin.absolutePath)} extract " +
            "-o ${ShellExecutor.quote(outDir.absolutePath)} " +
            "-c ${concurrency.coerceIn(1, 8)} " +
            "-p ${ShellExecutor.quote(partsArg)} " +
            "${ShellExecutor.quote(source)} 2>&1"

        val r = ShellExecutor.sh(cmd, 300_000L)
        r.combined.lines().filter { it.isNotBlank() }.forEach(onLine)

        val produced = cleanParts.count { File(outDir, "$it.img").let { f -> f.exists() && f.length() > 0L } }
        AuditLogger.log(
            context,
            "Payload",
            if (source.startsWith("http", true)) "在线提取分区" else "本地提取分区",
            partsArg,
            r.ok && produced > 0,
            "输出 $produced/${cleanParts.size} 个镜像 -> ${outDir.name}"
        )
        if (r.ok && produced > 0) {
            OpResult.success(outDir, "已提取 $produced/${cleanParts.size} 个分区至 ${outDir.absolutePath}")
        } else {
            OpResult.error(ErrorCode.IO_ERROR, "提取失败（完成 $produced/${cleanParts.size}）", r.combined.takeLast(600))
        }
    }

    private fun parsePayloadListJson(jsonText: String): List<PayloadEntry> {
        val list = mutableListOf<PayloadEntry>()
        runCatching {
            val arr = if (jsonText.startsWith("{")) {
                val obj = org.json.JSONObject(jsonText)
                obj.optJSONArray("partitions") ?: org.json.JSONArray()
            } else {
                org.json.JSONArray(jsonText)
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = listOf("partition_name", "name", "PartitionName")
                    .firstNotNullOfOrNull { k -> o.optString(k, "").takeIf { it.isNotBlank() } }
                    ?: continue
                val size = o.optLong("size", o.optLong("partition_size", 0L))
                val op = listOf("operation", "op", "type")
                    .firstNotNullOfOrNull { k -> o.optString(k, "").takeIf { it.isNotBlank() } }
                    ?: "FULL"
                val isDiff = op.uppercase().let { it.contains("DIFF") || it.contains("DELTA") }
                list += PayloadEntry(
                    name = name,
                    sizeBytes = size,
                    sizeHuman = com.dsh.omnix.core.system.SystemDiagnostics.formatBytes(size),
                    opType = op,
                    isIncremental = isDiff
                )
            }
        }
        val priority = listOf("init_boot", "boot", "vendor_boot", "dtbo", "vbmeta", "recovery")
        return list.sortedWith(
            compareBy<PayloadEntry> { p ->
                val idx = priority.indexOf(p.name)
                if (idx >= 0) idx else 100
            }.thenBy { it.name }
        )
    }

    suspend fun reboot(context: Context, target: RebootTarget): OpResult<Unit> {
        val mode = PrivilegeManager.state.value.mode
        if (mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "高级重启需要 Root 权限")
        }
        AuditLogger.log(context, "电源", target.label, target.name, true, target.cmd)
        val r = ShellExecutor.su(target.cmd, 8_000L)
        return if (r.ok) OpResult.success(message = "正在执行：${target.label}")
        else OpResult.error(ErrorCode.IO_ERROR, "重启指令失败", r.combined)
    }

    suspend fun rescueGuide(context: Context): List<Pair<String, String>> {
        val root = RootDetector.detect(context)
        return when (root.kind) {
            RootKind.KSU -> listOf(
                "KernelSU 安全模式" to "开机出现开机动画时连续按 3 次音量下键，KernelSU 将自动禁用全部模块进入系统。",
                "ADB 救砖指令" to "连接电脑执行：adb wait-for-device shell su -c 'ksud module uninstall <id>'",
                "刷写兜底建议" to "A/B 设备刷写前优先备份原 init_boot/boot，异常时在 Fastboot 刷回原镜像。"
            )
            RootKind.MAGISK -> listOf(
                "Magisk 安全模式" to "长按电源键关机后进入系统安全模式，Magisk 会自动禁用所有已安装模块。",
                "ADB 救砖指令" to "adb wait-for-device shell magisk --remove-modules",
                "刷写兜底建议" to "刷写新模块前先在 Omnix 导出模块快照，出问题可快速定位。"
            )
            RootKind.APATCH -> listOf(
                "APatch 安全模式" to "开机出现 Logo 时连续按 3 次音量下键触发安全模式禁用模块。",
                "ADB 救砖指令" to "adb wait-for-device shell su -c 'apd module uninstall <id>'",
                "刷写兜底建议" to "保留原始未修补 boot/init_boot 镜像，出问题可快速 Fastboot 恢复。"
            )
            RootKind.NONE -> listOf(
                "当前未授权 Root" to "授予防砖工具 Root 权限后，可自动匹配当前 Root 后端的救砖方案。"
            )
        }
    }
}
