package com.dsh.omnix.core.engines

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import com.dsh.omnix.core.system.AdaptStrategy
import com.dsh.omnix.core.system.AppStateAction
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.FreezeChannel
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.RomDetector
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class SafetyTier(val label: String) {
    SAFE("安全可冻"),
    CAUTION("谨慎操作"),
    DANGER("核心勿动")
}

@Serializable
data class ManagedApp(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val isSystem: Boolean,
    val enabled: Boolean,
    val suspended: Boolean,
    val isSplit: Boolean,
    val apkSizeBytes: Long,
    val targetSdk: Int,
    val minSdk: Int,
    val primaryAbi: String,
    val safetyTier: SafetyTier = SafetyTier.SAFE
)

@Serializable
data class AppOpEntry(
    val op: String,
    val label: String,
    val mode: String // allow, ignore, deny, foreground, default
)

enum class DexCompileMode(val flag: String, val label: String, val desc: String) {
    SPEED_PROFILE("speed-profile", "均衡优化 (推荐)", "基于使用热路径 AOT 编译，兼顾速度与存储"),
    SPEED("speed", "全量加速", "编译全部方法，启动最快但占用空间较大"),
    EVERYTHING("everything", "极限编译", "编译几乎全部字节码，耗时最长"),
    RESET("reset", "重置编译缓存", "清除当前编译产物，恢复系统默认")
}

object AppGovernanceEngine {

    private val dangerPrefixes = listOf(
        "android", "com.android.systemui", "com.android.phone", "com.android.settings",
        "com.android.providers.settings", "com.android.shell", "com.android.inputmethod",
        "com.miui.securitycenter", "com.oplus.battery", "com.samsung.android.incallui"
    )

    private val cautionPrefixes = listOf(
        "com.google.android.gms", "com.google.android.gsf", "com.android.vending",
        "com.miui.home", "com.android.launcher", "com.oplus.launcher"
    )

    suspend fun listInstalledApps(context: Context, includeSystem: Boolean = true): List<ManagedApp> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
            val apps = runCatching { pm.getInstalledApplications(flags) }.getOrDefault(emptyList())
            apps.mapNotNull { ai ->
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystem && isSys) return@mapNotNull null
                val pi = runCatching { pm.getPackageInfo(ai.packageName, 0) }.getOrNull()
                val baseFile = runCatching { File(ai.publicSourceDir) }.getOrNull()
                val splitPaths = ai.splitPublicSourceDirs.orEmpty()
                val totalSize = (baseFile?.length() ?: 0L) + splitPaths.sumOf { File(it).length() }
                val suspended = if (Build.VERSION.SDK_INT >= 29) {
                    (ai.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                } else false
                val tier = when {
                    dangerPrefixes.any { ai.packageName == it || ai.packageName.startsWith("$it.") } -> SafetyTier.DANGER
                    cautionPrefixes.any { ai.packageName == it } || isSys -> SafetyTier.CAUTION
                    else -> SafetyTier.SAFE
                }
                ManagedApp(
                    packageName = ai.packageName,
                    label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName),
                    versionName = pi?.versionName.orEmpty(),
                    versionCode = pi?.longVersionCodeCompat() ?: 0L,
                    isSystem = isSys,
                    enabled = ai.enabled,
                    suspended = suspended,
                    isSplit = splitPaths.isNotEmpty(),
                    apkSizeBytes = totalSize,
                    targetSdk = ai.targetSdkVersion,
                    minSdk = if (Build.VERSION.SDK_INT >= 24) ai.minSdkVersion else 21,
                    primaryAbi = ai.nativeLibraryDir?.substringAfterLast('/')?.ifBlank { "noarch" } ?: "noarch",
                    safetyTier = tier
                )
            }.sortedWith(compareBy<ManagedApp> { it.enabled }.thenBy { it.label.lowercase() })
        }

    /**
     * Executes batch Enable/Disable/Suspend/Hide using AdaptStrategy channels
     * (single SELinux window per batch when needed, plus Shizuku support).
     */
    suspend fun applyAppAction(
        context: Context,
        packages: List<String>,
        action: AppStateAction
    ): OpResult<String> {
        if (packages.isEmpty()) return OpResult.error(ErrorCode.INVALID, "未选择任何应用")
        val mode = PrivilegeManager.state.value.mode
        if (mode == PrivilegeMode.NONE) {
            return OpResult.error(ErrorCode.NO_PERM, "应用冻结/状态控制需要 Root 或 Shizuku 权限")
        }
        val rom = RomDetector.detect(context)
        val channels = AdaptStrategy.resolveFreezeChannels(context, rom, mode)
        var lastDetail = ""

        for (ch in channels) {
            if (ch == FreezeChannel.TOOL) {
                return OpResult.error(
                    ErrorCode.ROM_BLOCKED,
                    "${rom.romName} 拦截系统冻结服务，建议改用 Shizuku 或第三方冻结工具"
                )
            }
            val script = AdaptStrategy.buildAppActionScript(ch, packages, action) ?: continue
            val r = ShellExecutor.privileged(script, mode, 30_000L)
            lastDetail = r.combined
            val blocked = r.combined.contains("Failed transaction") || r.combined.contains("SecurityException")
            if (r.ok && !blocked) {
                val selinuxAlert = if (r.combined.contains("__SELINUX_STATE__:Enforcing->Permissive")) {
                    "\n警告：SELinux 未能自动恢复 Enforcing，请前往环境体检恢复！"
                } else ""
                AuditLogger.log(
                    context, "应用", action.label, "${packages.size} 个应用",
                    true, "通道：${ch.label}$selinuxAlert"
                )
                return OpResult.success(
                    data = r.combined,
                    message = "已通过「${ch.label}」对 ${packages.size} 个应用执行：${action.label}$selinuxAlert"
                )
            }
        }
        AuditLogger.log(context, "应用", action.label, "${packages.size} 个应用", false, lastDetail)
        return OpResult.error(ErrorCode.ROM_BLOCKED, "所有通道均执行失败", lastDetail)
    }

    /**
     * Pure APK / Split APK (.apks) export ONLY. Never touches /data/data or OBB.
     * Works even without Root or Shizuku.
     */
    suspend fun exportPureApk(
        context: Context,
        packageName: String,
        namingTemplate: String = "{label}_{version}"
    ): OpResult<File> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val ai = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
            ?: return@withContext OpResult.error(ErrorCode.NOT_FOUND, "找不到应用：$packageName")
        val pi = runCatching { pm.getPackageInfo(packageName, 0) }.getOrNull()
        val label = pm.getApplicationLabel(ai).toString().replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
        val ver = (pi?.versionName ?: "0").replace(Regex("[^A-Za-z0-9._-]"), "_")
        val baseName = namingTemplate
            .replace("{label}", label)
            .replace("{version}", ver)
            .replace("{pkg}", packageName)

        val outDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/APK"
        ).apply { mkdirs() }

        val baseApk = File(ai.publicSourceDir)
        val splits = ai.splitPublicSourceDirs.orEmpty().map { File(it) }.filter { it.exists() }

        return@withContext runCatching {
            if (splits.isEmpty()) {
                val outFile = File(outDir, "$baseName.apk")
                baseApk.copyTo(outFile, overwrite = true)
                AuditLogger.log(context, "导出", "纯 APK 导出", packageName, true, outFile.name)
                OpResult.success(outFile, "已导出纯 APK：${outFile.absolutePath}")
            } else {
                val outFile = File(outDir, "$baseName.apks")
                ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                    addFileToZip(zos, baseApk, "base.apk")
                    splits.forEach { split ->
                        addFileToZip(zos, split, split.name)
                    }
                }
                AuditLogger.log(context, "导出", "纯 Split APK 导出", packageName, true, "${outFile.name} (${splits.size + 1} splits)")
                OpResult.success(outFile, "已导出 Split APK 包（含 ${splits.size + 1} 个分包）：${outFile.absolutePath}")
            }
        }.getOrElse {
            OpResult.error(ErrorCode.IO_ERROR, "导出失败：${it.message}")
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { it.copyTo(zos) }
        zos.closeEntry()
    }

    data class ApkArchivePreview(
        val fileName: String,
        val sizeBytes: Long,
        val packageName: String,
        val appLabel: String,
        val versionName: String,
        val versionCode: Long,
        val installedVersionName: String?,
        val isDowngrade: Boolean,
        val isSplitArchive: Boolean
    )

    suspend fun inspectApkArchive(context: Context, file: File): ApkArchivePreview = withContext(Dispatchers.IO) {
        val ext = file.extension.lowercase()
        val pm = context.packageManager
        val isSplit = ext != "apk"
        if (isSplit) {
            return@withContext ApkArchivePreview(
                fileName = file.name,
                sizeBytes = file.length(),
                packageName = "分包归档 (.$ext)",
                appLabel = file.nameWithoutExtension,
                versionName = "-",
                versionCode = 0L,
                installedVersionName = null,
                isDowngrade = false,
                isSplitArchive = true
            )
        }
        val pi = runCatching { pm.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        val pkg = pi?.packageName.orEmpty()
        val verName = pi?.versionName.orEmpty().ifEmpty { "-" }
        val verCode = pi?.longVersionCodeCompat() ?: 0L
        val installedPi = if (pkg.isNotEmpty()) runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull() else null
        val installedVer = installedPi?.versionName
        val installedCode = installedPi?.longVersionCodeCompat() ?: -1L
        val label = pi?.applicationInfo?.let { ai ->
            ai.sourceDir = file.absolutePath
            ai.publicSourceDir = file.absolutePath
            runCatching { pm.getApplicationLabel(ai).toString() }.getOrNull()
        } ?: file.nameWithoutExtension

        ApkArchivePreview(
            fileName = file.name,
            sizeBytes = file.length(),
            packageName = pkg.ifEmpty { "无法解析包名" },
            appLabel = label,
            versionName = verName,
            versionCode = verCode,
            installedVersionName = installedVer,
            isDowngrade = installedCode > 0 && verCode in 1 until installedCode,
            isSplitArchive = false
        )
    }

    /**
     * Enhanced APK / .apks / .xapk / .apkm installer supporting downgrade (-d), test (-t),
     * and custom installer package (-i) via Root or Shizuku.
     */
    suspend fun installPackageFile(
        context: Context,
        file: File,
        allowDowngrade: Boolean = false,
        allowTest: Boolean = false,
        installerPkg: String = ""
    ): OpResult<String> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext OpResult.error(ErrorCode.NOT_FOUND, "文件不存在：${file.absolutePath}")
        val mode = PrivilegeManager.state.value.mode
        val ext = file.extension.lowercase()

        if (mode == PrivilegeMode.NONE) {
            if (ext != "apk") {
                return@withContext OpResult.error(
                    ErrorCode.NO_PERM,
                    "基础模式仅支持调用系统安装单个 .apk；安装 .$ext 分包请授权 Shizuku 或 Root"
                )
            }
            return@withContext runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
                OpResult.success("已调起系统安装器", "已调起系统安装器")
            }.getOrElse {
                OpResult.error(ErrorCode.IO_ERROR, "调起系统安装器失败：${it.message}")
            }
        }

        val flags = buildList {
            add("-r")
            if (allowDowngrade) add("-d")
            if (allowTest) add("-t")
            if (installerPkg.isNotBlank()) {
                add("-i")
                add(ShellExecutor.quote(installerPkg))
            }
        }.joinToString(" ")

        if (ext == "apk") {
            val r = ShellExecutor.privileged(
                "pm install $flags ${ShellExecutor.quote(file.absolutePath)} 2>&1",
                mode,
                60_000L
            )
            val ok = r.ok && r.combined.contains("Success", ignoreCase = true)
            AuditLogger.log(context, "安装", "安装 APK", file.name, ok, r.combined)
            return@withContext if (ok) OpResult.success(r.combined, "安装成功")
            else OpResult.error(ErrorCode.IO_ERROR, "安装失败", r.combined)
        }

        // Split archive (.apks / .xapk / .apkm)
        val tmpDir = File(context.cacheDir, "omnix_split_${System.currentTimeMillis()}").apply { mkdirs() }
        return@withContext try {
            val apks = mutableListOf<File>()
            ZipFile(file).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (!e.isDirectory && e.name.endsWith(".apk", ignoreCase = true)) {
                        val out = File(tmpDir, File(e.name).name)
                        zf.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                        apks += out
                    }
                }
            }
            if (apks.isEmpty()) {
                return@withContext OpResult.error(ErrorCode.INVALID, "压缩包内未找到任何 .apk 文件")
            }
            val totalSize = apks.sumOf { it.length() }
            val create = ShellExecutor.privileged("pm install-create $flags -S $totalSize 2>&1", mode, 20_000L)
            val sessionId = Regex("\\[(\\d+)]").find(create.combined)?.groupValues?.getOrNull(1)
                ?: return@withContext OpResult.error(ErrorCode.IO_ERROR, "创建安装会话失败", create.combined)

            for ((idx, apk) in apks.withIndex()) {
                val writeCmd = "pm install-write -S ${apk.length()} $sessionId split_$idx.apk ${ShellExecutor.quote(apk.absolutePath)} 2>&1"
                val wr = ShellExecutor.privileged(writeCmd, mode, 30_000L)
                if (!wr.ok) {
                    ShellExecutor.privileged("pm install-abandon $sessionId", mode, 5_000L)
                    return@withContext OpResult.error(ErrorCode.IO_ERROR, "写入分包 ${apk.name} 失败", wr.combined)
                }
            }
            val commit = ShellExecutor.privileged("pm install-commit $sessionId 2>&1", mode, 60_000L)
            val ok = commit.ok && commit.combined.contains("Success", ignoreCase = true)
            AuditLogger.log(context, "安装", "安装分包 (${apks.size})", file.name, ok, commit.combined)
            if (ok) OpResult.success(commit.combined, "分包安装成功（共 ${apks.size} 个 APK）")
            else OpResult.error(ErrorCode.IO_ERROR, "提交安装失败", commit.combined)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    /**
     * AOSP AppOps permission governance via Root or Shizuku.
     */
    private val curatedOps = listOf(
        "RUN_IN_BACKGROUND" to "后台运行",
        "RUN_ANY_IN_BACKGROUND" to "任意后台运行",
        "WAKE_LOCK" to "保持唤醒锁",
        "READ_CLIPBOARD" to "读取剪贴板",
        "WRITE_CLIPBOARD" to "写入剪贴板",
        "SYSTEM_ALERT_WINDOW" to "悬浮窗显示",
        "START_FOREGROUND" to "前台服务",
        "BOOT_COMPLETED" to "开机自启"
    )

    suspend fun getAppOps(packageName: String): OpResult<List<AppOpEntry>> {
        val mode = PrivilegeManager.state.value.mode
        if (mode == PrivilegeMode.NONE) {
            return OpResult.error(ErrorCode.NO_PERM, "管理 AppOps 权限需要 Root 或 Shizuku")
        }
        val r = ShellExecutor.privileged("cmd appops get ${ShellExecutor.quote(packageName)} 2>&1", mode, 12_000L)
        val parsed = mutableMapOf<String, String>()
        for (line in r.stdout.lineSequence()) {
            val trimmed = line.trim()
            val colon = trimmed.indexOf(':')
            if (colon > 0) {
                val op = trimmed.substring(0, colon).trim()
                val state = trimmed.substring(colon + 1).trim().substringBefore(';').substringBefore(' ')
                parsed[op] = state
            }
        }
        val list = curatedOps.map { (op, label) ->
            AppOpEntry(op = op, label = label, mode = parsed[op] ?: "allow")
        }
        return OpResult.success(list)
    }

    suspend fun setAppOp(
        context: Context,
        packageName: String,
        op: String,
        opMode: String // allow / ignore / deny / default
    ): OpResult<Unit> {
        val mode = PrivilegeManager.state.value.mode
        if (mode == PrivilegeMode.NONE) {
            return OpResult.error(ErrorCode.NO_PERM, "修改 AppOps 需要 Root 或 Shizuku")
        }
        val cmd = "cmd appops set --user 0 ${ShellExecutor.quote(packageName)} ${ShellExecutor.quote(op)} ${ShellExecutor.quote(opMode)} 2>&1"
        val r = ShellExecutor.privileged(cmd, mode, 10_000L)
        AuditLogger.log(context, "AppOps", "$op -> $opMode", packageName, r.ok, r.combined)
        return if (r.ok) OpResult.success(message = "已将 $op 设为 $opMode")
        else OpResult.error(ErrorCode.IO_ERROR, "设置失败", r.combined)
    }

    /**
     * DEX2OAT compiler (cmd package compile) — 100% cross-device on Android 7+.
     */
    suspend fun compileDex(
        context: Context,
        targetPackage: String?, // null = all packages (-a)
        compileMode: DexCompileMode,
        onLine: (String) -> Unit = {}
    ): OpResult<String> {
        val mode = PrivilegeManager.state.value.mode
        if (mode == PrivilegeMode.NONE) {
            return OpResult.error(ErrorCode.NO_PERM, "DEX 编译优化需要 Root 或 Shizuku 权限")
        }
        val targetArg = if (targetPackage.isNullOrBlank()) "-a" else ShellExecutor.quote(targetPackage)
        val cmd = if (compileMode == DexCompileMode.RESET) {
            "cmd package compile --reset $targetArg 2>&1"
        } else {
            "cmd package compile -m ${compileMode.flag} -f $targetArg 2>&1"
        }
        val r = ShellExecutor.privileged(cmd, mode, 180_000L, onLine)
        val label = targetPackage ?: "全部应用"
        AuditLogger.log(context, "DEX优化", compileMode.label, label, r.ok, r.combined.take(120))
        return if (r.ok) OpResult.success(r.combined.ifBlank { "Success" }, "DEX 编译完成：$label")
        else OpResult.error(ErrorCode.IO_ERROR, "DEX 编译失败", r.combined)
    }
}
