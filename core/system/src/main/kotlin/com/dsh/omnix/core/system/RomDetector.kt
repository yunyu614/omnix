package com.dsh.omnix.core.system

import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable

enum class RomVendor(val id: String, val displayName: String) {
    XIAOMI("xiaomi", "小米"),
    OPPO("oppo", "OPPO / 一加 / 真我"),
    VIVO("vivo", "vivo / iQOO"),
    HONOR("honor", "荣耀"),
    HUAWEI("huawei", "华为"),
    SAMSUNG("samsung", "三星"),
    MEIZU("meizu", "魅族"),
    MOTOROLA("motorola", "摩托罗拉"),
    NOTHING("nothing", "Nothing"),
    NUBIA("nubia", "努比亚"),
    GOOGLE("google", "Google"),
    AOSP("aosp", "AOSP / 原生")
}

@Serializable
data class RomInfo(
    val vendor: RomVendor = RomVendor.AOSP,
    val vendorLabel: String = "原生",
    val romName: String = "AOSP",
    val romVersion: String = "",
    val pmBlocked: Boolean = false,
    val blockByNameDir: String = "/dev/block/by-name",
    val slotSuffix: String = "",
    val isAbDevice: Boolean = false,
    val isDynamicPartitions: Boolean = false
)

object RomDetector {

    private const val PREF = "omnix_rom_cache"
    private const val KEY_PM_BLOCKED = "pm_blocked"
    private const val KEY_PM_AT = "pm_at"
    private const val PM_TTL_MS = 24 * 3600 * 1000L

    @Volatile
    private var cached: RomInfo? = null

    suspend fun detect(context: Context, force: Boolean = false): RomInfo {
        if (!force) cached?.let { return it }

        val keys = listOf(
            "ro.miui.ui.version.name",
            "ro.mi.os.version.name",
            "ro.mi.os.version.incremental",
            "ro.build.version.oplusrom",
            "ro.build.version.opporom",
            "ro.build.version.realmeui",
            "ro.vivo.os.version",
            "ro.vivo.os.name",
            "ro.iqoo.os.version",
            "ro.build.version.magic",
            "ro.build.version.emui",
            "hw_sc.build.platform.version",
            "ro.build.version.oneui",
            "ro.build.version.sem",
            "ro.flyme.version",
            "ro.build.nubia.rom.name",
            "ro.boot.slot_suffix",
            "ro.boot.dynamic_partitions"
        )
        val cmd = keys.joinToString("; ") { "getprop $it" }
        val lines = ShellExecutor.sh(cmd, 8_000L).stdout.split('\n')
        fun prop(idx: Int) = lines.getOrNull(idx)?.trim().orEmpty()

        val miui = prop(0)
        val hyper = prop(1)
        val hyperInc = prop(2)
        val oplus = prop(3)
        val coloros = prop(4)
        val realme = prop(5)
        val vivoOs = prop(6)
        val vivoName = prop(7)
        val iqoo = prop(8)
        val magic = prop(9)
        val emui = prop(10)
        val harmony = prop(11)
        val oneui = prop(12)
        val sem = prop(13)
        val flyme = prop(14)
        val nubia = prop(15)
        val slotSuffix = prop(16)
        val dynamicPart = prop(17) == "true"

        val brand = Build.BRAND.lowercase()
        val mfr = Build.MANUFACTURER.lowercase()

        var vendor = RomVendor.AOSP
        var vendorLabel = "原生"
        var romVersion = ""
        var romName = "AOSP"

        when {
            hyper.isNotEmpty() || brand.contains("xiaomi") || brand.contains("redmi") ||
                brand.contains("poco") || mfr.contains("xiaomi") -> {
                vendor = RomVendor.XIAOMI
                vendorLabel = "小米"
                if (hyper.isNotEmpty()) {
                    romVersion = hyper
                    val num = hyper.removePrefix("OS")
                    romName = "HyperOS $num" + if (hyperInc.isNotEmpty()) " ($hyperInc)" else ""
                } else if (miui.isNotEmpty()) {
                    romVersion = miui
                    romName = "MIUI $miui"
                } else {
                    romName = "MIUI / HyperOS"
                }
            }
            coloros.isNotEmpty() || oplus.isNotEmpty() || realme.isNotEmpty() ||
                brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme") ||
                mfr.contains("oppo") || mfr.contains("oneplus") || mfr.contains("realme") -> {
                vendor = RomVendor.OPPO
                vendorLabel = when {
                    brand.contains("oneplus") -> "一加"
                    brand.contains("realme") -> "真我"
                    else -> "OPPO"
                }
                romVersion = coloros.ifEmpty { realme.ifEmpty { oplus } }
                val prefix = when {
                    coloros.isNotEmpty() -> "ColorOS"
                    realme.isNotEmpty() -> "realme UI"
                    else -> "OPlus ROM"
                }
                romName = "$prefix $romVersion".trim()
            }
            vivoOs.isNotEmpty() || iqoo.isNotEmpty() || brand.contains("vivo") || brand.contains("iqoo") -> {
                vendor = RomVendor.VIVO
                vendorLabel = if (brand.contains("iqoo")) "iQOO" else "vivo"
                romVersion = iqoo.ifEmpty { vivoOs }
                romName = "${vivoName.ifEmpty { "OriginOS" }} $romVersion".trim()
            }
            magic.isNotEmpty() || brand.contains("honor") -> {
                vendor = RomVendor.HONOR
                vendorLabel = "荣耀"
                romVersion = magic
                romName = "MagicOS $magic".trim()
            }
            emui.isNotEmpty() || harmony.isNotEmpty() || brand.contains("huawei") -> {
                vendor = RomVendor.HUAWEI
                vendorLabel = "华为"
                romVersion = emui.ifEmpty { harmony }
                romName = "${if (harmony.isNotEmpty()) "HarmonyOS" else "EMUI"} $romVersion".trim()
            }
            oneui.isNotEmpty() || sem.isNotEmpty() || brand.contains("samsung") -> {
                vendor = RomVendor.SAMSUNG
                vendorLabel = "三星"
                romVersion = oneui.ifEmpty { sem }
                romName = "One UI $romVersion".trim()
            }
            flyme.isNotEmpty() || brand.contains("meizu") -> {
                vendor = RomVendor.MEIZU
                vendorLabel = "魅族"
                romVersion = flyme
                romName = "Flyme $flyme".trim()
            }
            brand.contains("motorola") || mfr.contains("motorola") -> {
                vendor = RomVendor.MOTOROLA
                vendorLabel = "摩托罗拉"
                romName = "MyUX"
            }
            brand.contains("nothing") -> {
                vendor = RomVendor.NOTHING
                vendorLabel = "Nothing"
                romName = "Nothing OS"
            }
            nubia.isNotEmpty() || brand.contains("nubia") || brand.contains("zte") -> {
                vendor = RomVendor.NUBIA
                vendorLabel = "努比亚"
                romVersion = nubia
                romName = nubia.ifEmpty { "MyOS / RedMagic OS" }
            }
            brand.contains("google") -> {
                vendor = RomVendor.GOOGLE
                vendorLabel = "Google"
                romName = "Pixel UI"
            }
        }

        val pmBlocked = checkPmBlocked(context, force)
        val blockDir = resolveBlockDir()

        val info = RomInfo(
            vendor = vendor,
            vendorLabel = vendorLabel,
            romName = romName,
            romVersion = romVersion,
            pmBlocked = pmBlocked,
            blockByNameDir = blockDir,
            slotSuffix = slotSuffix,
            isAbDevice = slotSuffix.isNotEmpty(),
            isDynamicPartitions = dynamicPart
        )
        cached = info
        return info
    }

    private suspend fun checkPmBlocked(context: Context, force: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (!force) {
            val at = prefs.getLong(KEY_PM_AT, 0L)
            if (System.currentTimeMillis() - at < PM_TTL_MS) {
                return prefs.getBoolean(KEY_PM_BLOCKED, false)
            }
        }
        val mode = PrivilegeManager.state.value.mode
        if (mode == PrivilegeMode.NONE) return false
        val out = ShellExecutor.privileged("pm list packages 2>&1 | head -n 3", mode, 8_000L).combined
        val blocked = out.contains("Failed transaction") ||
            out.contains("Error:") ||
            out.contains("Unknown command") ||
            out.isBlank()
        prefs.edit()
            .putBoolean(KEY_PM_BLOCKED, blocked)
            .putLong(KEY_PM_AT, System.currentTimeMillis())
            .apply()
        return blocked
    }

    private suspend fun resolveBlockDir(): String {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) return "/dev/block/by-name"
        val out = ShellExecutor.su(
            "for d in /dev/block/by-name /dev/block/bootdevice/by-name /dev/block/platform/*/by-name /dev/block/platform/*/*/by-name; do " +
                "[ -d \"\$d\" ] && echo \"\$d\" && break; done",
            6_000L
        ).stdout.trim()
        return out.ifEmpty { "/dev/block/by-name" }
    }
}
