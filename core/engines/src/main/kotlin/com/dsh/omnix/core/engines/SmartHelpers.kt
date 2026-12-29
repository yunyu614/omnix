package com.dsh.omnix.core.engines

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class FreezePresetGroup(
    val id: String,
    val name: String,
    val packages: List<String>
)

object FreezePresetStore {
    private const val PREF = "omnix_freeze_presets_v3"
    private const val KEY = "groups"
    private val json = Json { ignoreUnknownKeys = true }

    fun listGroups(context: Context): List<FreezePresetGroup> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        return runCatching {
            if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<List<FreezePresetGroup>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveGroup(context: Context, name: String, packages: List<String>): FreezePresetGroup {
        val cleanName = name.trim().ifEmpty { "未命名分组" }
        val group = FreezePresetGroup(
            id = "grp_${System.currentTimeMillis()}",
            name = cleanName,
            packages = packages.distinct()
        )
        val next = listGroups(context) + group
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, json.encodeToString(next)).apply()
        return group
    }

    fun deleteGroup(context: Context, groupId: String) {
        val next = listGroups(context).filterNot { it.id == groupId }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, json.encodeToString(next)).apply()
    }
}

/**
 * Smart classifier for ComponentControlEngine: highlights likely ad, push, auto-boot,
 * and analytics components so users don't have to hunt through hundreds of classes.
 */
object ComponentSmartTagger {

    enum class ComponentTag(val label: String) {
        AD("疑似广告"),
        PUSH("推送服务"),
        BOOT("自启广播"),
        ANALYTICS("统计追踪")
    }

    private val adHints = listOf("adactivity", "splashad", "interstitial", "rewarded", "bannerad", "gdt", "pangle", "csj", "kwad", "mintegral", "applovin", "admob")
    private val pushHints = listOf("push", "mipush", "hms", "fcm", "jpush", "getui", "umeng.message", "heytap.msp")
    private val bootHints = listOf("boot", "startup", "autostart", "wakeup", "daemon", "keepalive")
    private val analyticsHints = listOf("umeng", "bugly", "analytics", "tracker", "telemetry", "sensorsdata", "talkingdata", "firebase.analytics")

    fun detectTags(className: String): List<ComponentTag> {
        val low = className.lowercase()
        return buildList {
            if (adHints.any { low.contains(it) }) add(ComponentTag.AD)
            if (pushHints.any { low.contains(it) }) add(ComponentTag.PUSH)
            if (bootHints.any { low.contains(it) }) add(ComponentTag.BOOT)
            if (analyticsHints.any { low.contains(it) }) add(ComponentTag.ANALYTICS)
        }
    }
}
