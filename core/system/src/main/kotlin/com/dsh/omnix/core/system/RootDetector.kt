package com.dsh.omnix.core.system

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class RootKind(val displayName: String) {
    NONE("未 Root"),
    MAGISK("Magisk"),
    KSU("KernelSU"),
    APATCH("APatch")
}

@Serializable
data class RootInfo(
    val kind: RootKind = RootKind.NONE,
    val name: String = "未 Root",
    val version: String = "",
    val managerPackage: String = "",
    val ksudPath: String = "",
    val magiskPath: String = "",
    val apdPath: String = "",
    val resetpropPath: String = "",
    val canInstall: Boolean = false,
    val canToggle: Boolean = false,
    val canAction: Boolean = false,
    val canUninstall: Boolean = false,
    val ksudSupportsActionSubcmd: Boolean = false,
    val detectedAt: Long = 0L
) {
    val label: String
        get() = when {
            kind == RootKind.NONE -> "未 Root"
            version.isNotBlank() -> "$name $version"
            else -> name
        }
}

object RootDetector {

    private const val PREF = "omnix_root_cache"
    private const val KEY = "root_info_v3"
    private const val TTL_MS = 30 * 60 * 1000L

    private val json = Json { ignoreUnknownKeys = true }

    private val managers = listOf(
        "KernelSU" to "me.weishu.kernelsu",
        "KernelSU-Next" to "com.rifsxd.ksunext",
        "SukiSU Ultra" to "com.sukisu.ultra",
        "SukiSU" to "com.sukisu.sukisu",
        "ReSukiSU" to "com.resukisu.resukisu",
        "MKSU" to "com.zhuo.mksu",
        "Magisk" to "com.topjohnwu.magisk",
        "Magisk Alpha" to "io.github.vvb2060.magisk",
        "Kitsune Mask" to "io.github.huskydg.magisk",
        "APatch" to "me.bmax.apatch",
        "APatch Next" to "com.blink.apatch"
    )

    private const val PROBE_SCRIPT =
        "for p in /data/adb/ksud /data/adb/ksu/bin/ksud /system/bin/ksud " +
            "/data/adb/magisk/magisk /debug_ramdisk/magisk /sbin/magisk /system/bin/magisk " +
            "/data/adb/apd /data/adb/ap/bin/apd " +
            "/data/adb/ksu/bin/resetprop /data/adb/magisk/resetprop /data/adb/ap/bin/resetprop; " +
            "do [ -e \"\$p\" ] && echo \"\$p\"; done"

    @Volatile
    private var cached: RootInfo? = null

    suspend fun detect(context: Context, force: Boolean = false): RootInfo {
        val now = System.currentTimeMillis()
        if (!force) {
            cached?.takeIf { now - it.detectedAt < TTL_MS && it.kind != RootKind.NONE }?.let { return it }
            loadCache(context)?.takeIf { now - it.detectedAt < TTL_MS && it.kind != RootKind.NONE }?.let {
                cached = it
                return it
            }
        }

        val rooted = ShellExecutor.isRootAvailable()
        var kind = RootKind.NONE
        var name = "未 Root"
        var version = ""
        var ksud = ""
        var magisk = ""
        var apd = ""
        var resetprop = ""
        var mgrPkg = ""

        if (rooted) {
            val probeOut = ShellExecutor.su(PROBE_SCRIPT, 8_000L).stdout
            for (raw in probeOut.lineSequence()) {
                val p = raw.trim()
                if (p.isEmpty()) continue
                when {
                    p.endsWith("/ksud") && ksud.isEmpty() -> ksud = p
                    p.endsWith("/magisk") && magisk.isEmpty() -> magisk = p
                    p.endsWith("/apd") && apd.isEmpty() -> apd = p
                    p.endsWith("/resetprop") && resetprop.isEmpty() -> resetprop = p
                }
            }
            if (resetprop.isEmpty()) {
                val whichRp = ShellExecutor.su("command -v resetprop 2>/dev/null", 4_000L).stdout.trim()
                if (whichRp.isNotEmpty()) resetprop = whichRp
            }

            when {
                ksud.isNotEmpty() -> {
                    kind = RootKind.KSU
                    name = "KernelSU"
                    version = ShellExecutor.su("$ksud --version 2>/dev/null", 6_000L)
                        .stdout.lineSequence().firstOrNull()?.trim().orEmpty()
                    if (version.isEmpty()) {
                        version = ShellExecutor.su("cat /data/adb/ksu/version 2>/dev/null", 4_000L).stdout.trim()
                    }
                }
                apd.isNotEmpty() -> {
                    kind = RootKind.APATCH
                    name = "APatch"
                    version = ShellExecutor.su("$apd --version 2>/dev/null", 6_000L)
                        .stdout.lineSequence().firstOrNull()?.trim().orEmpty()
                }
                magisk.isNotEmpty() -> {
                    kind = RootKind.MAGISK
                    name = "Magisk"
                    version = ShellExecutor.su("$magisk -v 2>/dev/null", 6_000L)
                        .stdout.lineSequence().firstOrNull()?.trim().orEmpty()
                }
                else -> {
                    val dirCheck = ShellExecutor.su(
                        "[ -d /data/adb/ksu ] && echo KSU || ([ -d /data/adb/ap ] && echo AP || ([ -d /data/adb/magisk ] && echo MAGISK))",
                        5_000L
                    ).stdout.trim()
                    when (dirCheck) {
                        "KSU" -> { kind = RootKind.KSU; name = "KernelSU" }
                        "AP" -> { kind = RootKind.APATCH; name = "APatch" }
                        "MAGISK" -> { kind = RootKind.MAGISK; name = "Magisk" }
                    }
                }
            }
        }

        val pm = context.packageManager
        for ((mgrName, pkg) in managers) {
            val installed = runCatching { pm.getPackageInfo(pkg, 0) != null }.getOrDefault(false)
            if (installed) {
                if (rooted) name = mgrName
                mgrPkg = pkg
                break
            }
        }

        val majorVer = version.replace(Regex("[^0-9.]"), "")
            .split('.').firstOrNull()?.toIntOrNull() ?: 99
        val ksudAction = kind == RootKind.KSU && ksud.isNotEmpty() && majorVer < 3

        val info = RootInfo(
            kind = kind,
            name = name,
            version = version,
            managerPackage = mgrPkg,
            ksudPath = ksud,
            magiskPath = magisk,
            apdPath = apd,
            resetpropPath = resetprop,
            canInstall = rooted && (ksud.isNotEmpty() || magisk.isNotEmpty() || apd.isNotEmpty() || kind != RootKind.NONE),
            canToggle = rooted,
            canAction = rooted,
            canUninstall = rooted && kind != RootKind.NONE,
            ksudSupportsActionSubcmd = ksudAction,
            detectedAt = now
        )
        cached = info
        if (rooted) saveCache(context, info)
        return info
    }

    fun clearCache(context: Context) {
        cached = null
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    private fun loadCache(context: Context): RootInfo? = runCatching {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        json.decodeFromString<RootInfo>(raw)
    }.getOrNull()

    private fun saveCache(context: Context, info: RootInfo) {
        runCatching {
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY, json.encodeToString(info)).apply()
        }
    }
}
