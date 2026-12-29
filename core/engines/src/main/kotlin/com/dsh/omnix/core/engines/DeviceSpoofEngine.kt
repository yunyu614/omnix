package com.dsh.omnix.core.engines

import android.content.Context
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.RootDetector
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DevicePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val props: Map<String, String>,
    val usageCategory: String = "通用旗舰"
)

@Serializable
data class SpoofStatus(
    val resetpropAvailable: Boolean,
    val hasBackup: Boolean,
    val persistentModuleInstalled: Boolean,
    val conflictingModules: List<String>,
    val currentProps: Map<String, String>
)

object DeviceSpoofEngine {

    private const val OMNIX_DIR = "/data/adb/omnix"
    private const val BACKUP_PATH = "$OMNIX_DIR/spoof-backup.json"
    private const val PERSISTENT_MOD_DIR = "/data/adb/modules/omnix_spoof"

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    val standardKeys = listOf(
        "ro.product.brand",
        "ro.product.manufacturer",
        "ro.product.model",
        "ro.product.device",
        "ro.product.name",
        "ro.product.marketname",
        "ro.product.board",
        "ro.build.fingerprint",
        "ro.build.display.id",
        "ro.soc.model"
    )

    val presets = listOf(
        DevicePreset(
            id = "rog9",
            title = "ROG Phone 9 Pro",
            subtitle = "解锁主流游戏 120/144Hz 极高帧率档位",
            usageCategory = "游戏高帧率",
            props = mapOf(
                "ro.product.brand" to "asus",
                "ro.product.manufacturer" to "asus",
                "ro.product.model" to "ASUS_AI2501",
                "ro.product.device" to "AI2501",
                "ro.product.name" to "WW_AI2501",
                "ro.product.marketname" to "ROG Phone 9 Pro"
            )
        ),
        DevicePreset(
            id = "redmagic10",
            title = "红魔 10 Pro+",
            subtitle = "王者 / 和平精英 / 原神电竞高帧率预设",
            usageCategory = "游戏高帧率",
            props = mapOf(
                "ro.product.brand" to "nubia",
                "ro.product.manufacturer" to "nubia",
                "ro.product.model" to "NX789J",
                "ro.product.device" to "NX789J",
                "ro.product.name" to "NX789J",
                "ro.product.marketname" to "REDMAGIC 10 Pro+"
            )
        ),
        DevicePreset(
            id = "xiaomi15u",
            title = "Xiaomi 15 Ultra",
            subtitle = "小米影像与 HyperOS 旗舰特性标识",
            usageCategory = "主流旗舰",
            props = mapOf(
                "ro.product.brand" to "Xiaomi",
                "ro.product.manufacturer" to "Xiaomi",
                "ro.product.model" to "25010PN30C",
                "ro.product.device" to "xuanyuan",
                "ro.product.name" to "xuanyuan",
                "ro.product.marketname" to "Xiaomi 15 Ultra"
            )
        ),
        DevicePreset(
            id = "oneplus13",
            title = "OnePlus 13",
            subtitle = "一加 / ColorOS 旗舰高帧与 HDR 特性",
            usageCategory = "主流旗舰",
            props = mapOf(
                "ro.product.brand" to "OnePlus",
                "ro.product.manufacturer" to "OnePlus",
                "ro.product.model" to "PJZ110",
                "ro.product.device" to "OP5D0DL1",
                "ro.product.name" to "PJZ110",
                "ro.product.marketname" to "OnePlus 13"
            )
        ),
        DevicePreset(
            id = "s25ultra",
            title = "Samsung Galaxy S25 Ultra",
            subtitle = "三星旗舰视频 HDR 与影音特性",
            usageCategory = "主流旗舰",
            props = mapOf(
                "ro.product.brand" to "samsung",
                "ro.product.manufacturer" to "samsung",
                "ro.product.model" to "SM-S9380",
                "ro.product.device" to "pa3q",
                "ro.product.name" to "pa3qzcx",
                "ro.product.marketname" to "Galaxy S25 Ultra"
            )
        ),
        DevicePreset(
            id = "pixel9pro",
            title = "Google Pixel 9 Pro",
            subtitle = "解锁 Google 相册与 Pixel 原生特性",
            usageCategory = "Google 特性",
            props = mapOf(
                "ro.product.brand" to "google",
                "ro.product.manufacturer" to "Google",
                "ro.product.model" to "Pixel 9 Pro",
                "ro.product.device" to "caiman",
                "ro.product.name" to "caiman",
                "ro.product.marketname" to "Pixel 9 Pro"
            )
        )
    )

    private suspend fun resolveResetprop(context: Context): String {
        val root = RootDetector.detect(context)
        if (root.resetpropPath.isNotEmpty()) return root.resetpropPath
        return ShellExecutor.su(
            "for p in /data/adb/ksu/bin/resetprop /data/adb/magisk/resetprop /data/adb/ap/bin/resetprop; do " +
                "[ -x \"\$p\" ] && echo \"\$p\" && break; done; command -v resetprop 2>/dev/null | head -n 1",
            6_000L
        ).stdout.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    }

    suspend fun inspectStatus(context: Context): SpoofStatus {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return SpoofStatus(false, false, false, emptyList(), emptyMap())
        }
        val rp = resolveResetprop(context)
        val hasBak = ShellExecutor.su("[ -f $BACKUP_PATH ] && echo 1", 5_000L).has("1")
        val hasMod = ShellExecutor.su("[ -d $PERSISTENT_MOD_DIR ] && [ ! -f $PERSISTENT_MOD_DIR/remove ] && echo 1", 5_000L).has("1")
        val conflicts = detectConflictingModules()
        val current = readProps(rp, standardKeys)

        return SpoofStatus(
            resetpropAvailable = rp.isNotEmpty(),
            hasBackup = hasBak,
            persistentModuleInstalled = hasMod,
            conflictingModules = conflicts,
            currentProps = current
        )
    }

    private suspend fun detectConflictingModules(): List<String> {
        val mods = ShellExecutor.su("ls /data/adb/modules 2>/dev/null", 6_000L).stdout.lines()
        val keywords = listOf("playintegrity", "pif", "tricky", "propsconf", "spoof", "ctspass")
        return mods.filter { id ->
            id.isNotBlank() && id != "omnix_spoof" && keywords.any { id.lowercase().contains(it) }
        }
    }

    private suspend fun readProps(rp: String, keys: List<String>): Map<String, String> {
        val tool = rp.ifEmpty { "getprop" }
        val cmd = keys.joinToString("; ") { k ->
            "printf '%s\\t%s\\n' ${ShellExecutor.quote(k)} \"\$($tool $k 2>/dev/null)\""
        }
        val out = ShellExecutor.su(cmd, 15_000L).stdout
        val map = LinkedHashMap<String, String>()
        for (line in out.lineSequence()) {
            val tab = line.indexOf('\t')
            if (tab > 0) {
                map[line.substring(0, tab).trim()] = line.substring(tab + 1).trim()
            }
        }
        return map
    }

    private const val PREF_CUSTOM = "omnix_spoof_presets_v3"
    private const val KEY_CUSTOM_LIST = "custom_presets"

    fun getCustomPresets(context: Context): List<DevicePreset> {
        val raw = context.getSharedPreferences(PREF_CUSTOM, Context.MODE_PRIVATE).getString(KEY_CUSTOM_LIST, null)
        return runCatching {
            if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<List<DevicePreset>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveCustomPreset(context: Context, title: String, props: Map<String, String>): DevicePreset {
        val cleanTitle = title.trim().ifEmpty { "自定义方案" }
        val preset = DevicePreset(
            id = "custom_${System.currentTimeMillis()}",
            title = cleanTitle,
            subtitle = "${props.size} 项自定义属性",
            props = props.filterValues { it.isNotBlank() }
        )
        val next = getCustomPresets(context) + preset
        context.getSharedPreferences(PREF_CUSTOM, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM_LIST, json.encodeToString(next)).apply()
        return preset
    }

    fun deleteCustomPreset(context: Context, presetId: String) {
        val next = getCustomPresets(context).filterNot { it.id == presetId }
        context.getSharedPreferences(PREF_CUSTOM, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM_LIST, json.encodeToString(next)).apply()
    }

    /**
     * Applies spoof properties with mandatory pre-write backup, read-back verification,
     * optional PIF-friendly filtering (skipping fingerprint/description), and optional persistent Root module.
     */
    suspend fun applySpoof(
        context: Context,
        desiredProps: Map<String, String>,
        makePersistentModule: Boolean,
        pifFriendly: Boolean = false
    ): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "修改机型属性需要 Root 权限")
        }
        val pifSkip = setOf("ro.build.fingerprint", "ro.build.description")
        val clean = desiredProps
            .mapKeys { it.key.trim() }
            .mapValues { it.value.trim() }
            .filter { (k, v) ->
                k.isNotEmpty() && v.isNotEmpty() &&
                    Regex("^[a-zA-Z0-9._-]+$").matches(k) &&
                    (!pifFriendly || k !in pifSkip)
            }
        if (clean.isEmpty()) {
            return OpResult.error(ErrorCode.INVALID, "请至少填写一项有效的系统属性")
        }

        val rp = resolveResetprop(context)
        if (rp.isEmpty()) {
            return OpResult.error(ErrorCode.UNSUPPORTED, "未找到 resetprop，请确认 Magisk / KernelSU / APatch 安装完整")
        }

        // 1. Backup original values before first modification
        val hasBak = ShellExecutor.su("[ -f $BACKUP_PATH ] && echo 1", 5_000L).has("1")
        if (!hasBak) {
            val orig = readProps(rp, (standardKeys + clean.keys).distinct())
            val bakJson = json.encodeToString(orig)
            val saveBak = ShellExecutor.su(
                "mkdir -p $OMNIX_DIR && printf '%s' ${ShellExecutor.quote(bakJson)} > $BACKUP_PATH && chmod 600 $BACKUP_PATH",
                10_000L
            )
            if (!saveBak.ok) {
                return OpResult.error(ErrorCode.NO_PERM, "无法保存原值备份，已中止修改以防无法还原", saveBak.combined)
            }
        }

        // 2. Apply via resetprop
        val writeCmd = clean.entries.joinToString("; ") { (k, v) ->
            "$rp ${ShellExecutor.quote(k)} ${ShellExecutor.quote(v)}"
        }
        val wr = ShellExecutor.su(writeCmd, 20_000L)

        // 3. Read-back verification
        val after = readProps(rp, clean.keys.toList())
        var okCount = 0
        val failedKeys = mutableListOf<String>()
        for ((k, want) in clean) {
            if (after[k] == want) okCount++ else failedKeys += k
        }

        // 4. Optional persistent Root module generation
        var modNote = ""
        if (makePersistentModule) {
            val modRes = writePersistentModule(clean)
            modNote = if (modRes.ok) "\n已生成持久化模块 omnix_spoof（重启后自动保持）" else "\n持久化模块写入失败：${modRes.message}"
        }

        val summary = buildString {
            append("回读校验通过 $okCount/${clean.size} 项")
            if (failedKeys.isNotEmpty()) append("\n未生效项：${failedKeys.joinToString(", ")}")
            append(modNote)
        }
        AuditLogger.log(context, "伪装", if (makePersistentModule) "持久化伪装" else "临时伪装", "$okCount/${clean.size} 项", okCount > 0, summary)
        return if (okCount > 0) OpResult.success(summary, summary)
        else OpResult.error(ErrorCode.UNSUPPORTED, "写入未生效：可能被 ROM 或 Bootloader 锁定", wr.combined)
    }

    private suspend fun writePersistentModule(props: Map<String, String>): OpResult<Unit> {
        val moduleProp = """
            id=omnix_spoof
            name=Omnix Device Spoof
            version=v1.0
            versionCode=100
            author=Omnix
            description=Persistent device property overrides generated by Omnix V3.0.
        """.trimIndent()
        val systemProp = props.entries.joinToString("\n") { (k, v) -> "$k=$v" }

        val cmd = """
            mkdir -p "$PERSISTENT_MOD_DIR" &&
            rm -f "$PERSISTENT_MOD_DIR/disable" "$PERSISTENT_MOD_DIR/remove" &&
            printf '%s\n' ${ShellExecutor.quote(moduleProp)} > "$PERSISTENT_MOD_DIR/module.prop" &&
            printf '%s\n' ${ShellExecutor.quote(systemProp)} > "$PERSISTENT_MOD_DIR/system.prop" &&
            chmod 0644 "$PERSISTENT_MOD_DIR/module.prop" "$PERSISTENT_MOD_DIR/system.prop"
        """.trimIndent()
        val r = ShellExecutor.su(cmd, 10_000L)
        return if (r.ok) OpResult.success() else OpResult.error(ErrorCode.IO_ERROR, "写入失败", r.combined)
    }

    /**
     * Restores all original properties from backup and removes the persistent module if present.
     */
    suspend fun restoreOriginal(context: Context): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "还原机型属性需要 Root 权限")
        }
        val rp = resolveResetprop(context)
        val rawBak = ShellExecutor.su("cat $BACKUP_PATH 2>/dev/null", 8_000L).stdout.trim()
        var restored = 0
        if (rawBak.isNotEmpty() && rp.isNotEmpty()) {
            val orig = runCatching { json.decodeFromString<Map<String, String>>(rawBak) }.getOrDefault(emptyMap())
            val cmd = orig.entries.filter { it.value.isNotEmpty() }.joinToString("; ") { (k, v) ->
                "$rp ${ShellExecutor.quote(k)} ${ShellExecutor.quote(v)}"
            }
            if (cmd.isNotEmpty()) {
                ShellExecutor.su(cmd, 20_000L)
                restored = orig.size
            }
        }
        ShellExecutor.su("rm -rf $PERSISTENT_MOD_DIR $BACKUP_PATH", 8_000L)
        AuditLogger.log(context, "伪装", "一键还原原值", "$restored 项", true, "已清除持久化模块与备份")
        return OpResult.success("已还原 $restored 项原始属性并移除持久化模块", "已还原原始机型属性")
    }
}
