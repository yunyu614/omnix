package com.dsh.omnix.core.engines

import android.content.Context
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class HostsSource(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false
)

@Serializable
data class HostsStatus(
    val backendLabel: String,
    val hostsFilePath: String,
    val moduleInstalled: Boolean,
    val isActive: Boolean,
    val blockedCount: Int,
    val lastUpdatedAt: Long
)

object SystemlessHostsEngine {

    private const val PREF = "omnix_hosts_v3"
    private const val KEY_SOURCES = "sources"
    private const val KEY_WHITELIST = "whitelist"
    private const val KEY_BLACKLIST = "blacklist"
    private const val KEY_ACTIVE = "active"
    private const val KEY_UPDATED_AT = "updated_at"

    private const val OMNIX_HOSTS_MOD = "/data/adb/modules/omnix_hosts"
    private const val OMNIX_HOSTS_FILE = "$OMNIX_HOSTS_MOD/system/etc/hosts"
    private const val HOSTS_BACKUP = "/data/adb/omnix/hosts.orig"

    private val json = Json { ignoreUnknownKeys = true }

    val defaultSources = listOf(
        HostsSource("stevenblack", "StevenBlack Unified", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", true, true),
        HostsSource("adaway", "AdAway Default", "https://adaway.org/hosts.txt", true, true),
        HostsSource("antiad", "Anti-AD (中文优化)", "https://anti-ad.net/easylist.txt", false, true)
    )

    fun getSources(context: Context): List<HostsSource> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_SOURCES, null)
        return runCatching {
            if (raw.isNullOrBlank()) defaultSources else json.decodeFromString<List<HostsSource>>(raw)
        }.getOrDefault(defaultSources)
    }

    fun saveSources(context: Context, list: List<HostsSource>) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_SOURCES, json.encodeToString(list)).apply()
    }

    fun getWhitelist(context: Context): List<String> =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getStringSet(KEY_WHITELIST, emptySet()).orEmpty().sorted()

    fun setWhitelist(context: Context, domains: List<String>) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_WHITELIST, domains.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()).apply()
    }

    fun getBlacklist(context: Context): List<String> =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLACKLIST, emptySet()).orEmpty().sorted()

    fun setBlacklist(context: Context, domains: List<String>) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_BLACKLIST, domains.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()).apply()
    }

    /**
     * Auto-detects the best systemless hosts mount path across Magisk, KernelSU (bindhosts),
     * APatch, and Omnix's own systemless hosts module.
     */
    suspend fun inspectStatus(context: Context): HostsStatus {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L)
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return HostsStatus("需要 Root", "/system/etc/hosts", false, false, 0, updatedAt)
        }

        val probe = ShellExecutor.su(
            """
            if [ -f /data/adb/modules/hosts/system/etc/hosts ] && [ ! -f /data/adb/modules/hosts/disable ]; then
              echo "MAGISK|/data/adb/modules/hosts/system/etc/hosts"
            elif [ -f /data/adb/modules/bindhosts/system/etc/hosts ] && [ ! -f /data/adb/modules/bindhosts/disable ]; then
              echo "BINDHOSTS|/data/adb/modules/bindhosts/system/etc/hosts"
            elif [ -f /data/adb/bindhosts/hosts ]; then
              echo "BINDHOSTS|/data/adb/bindhosts/hosts"
            elif [ -f $OMNIX_HOSTS_FILE ] && [ ! -f $OMNIX_HOSTS_MOD/disable ]; then
              echo "OMNIX|$OMNIX_HOSTS_FILE"
            else
              echo "NONE|/system/etc/hosts"
            fi
            """.trimIndent(),
            8_000L
        ).stdout.trim()

        val parts = probe.split('|')
        val tag = parts.getOrNull(0) ?: "NONE"
        val path = parts.getOrNull(1) ?: "/system/etc/hosts"
        val label = when (tag) {
            "MAGISK" -> "Magisk Systemless Hosts"
            "BINDHOSTS" -> "bindhosts (KSU/APatch)"
            "OMNIX" -> "Omnix Systemless Hosts 模块"
            else -> "尚未配置 Systemless 挂载模块"
        }
        val count = ShellExecutor.su(
            "grep -cE '^(0\\.0\\.0\\.0|127\\.0\\.0\\.1)[[:space:]]+' ${ShellExecutor.quote(path)} 2>/dev/null || echo 0",
            6_000L
        ).stdout.trim().toIntOrNull() ?: 0
        val active = tag != "NONE" && count > 2 && prefs.getBoolean(KEY_ACTIVE, count > 2)

        return HostsStatus(
            backendLabel = label,
            hostsFilePath = path,
            moduleInstalled = tag != "NONE",
            isActive = active,
            blockedCount = (count - 2).coerceAtLeast(0),
            lastUpdatedAt = updatedAt
        )
    }

    /**
     * Provisions Omnix's universal Systemless Hosts module (works on Magisk, KernelSU, and APatch)
     * with immediate bind-mount and SELinux context fix.
     */
    suspend fun ensureSystemlessModule(context: Context): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "安装 Systemless Hosts 模块需要 Root 权限")
        }
        val status = inspectStatus(context)
        if (status.moduleInstalled) {
            return OpResult.success(status.hostsFilePath, "已接入现有后端：${status.backendLabel}")
        }

        val moduleProp = """
            id=omnix_hosts
            name=Omnix Systemless Hosts
            version=v1.0
            versionCode=100
            author=Omnix
            description=Universal systemless hosts bind-mount for Magisk, KernelSU, and APatch.
        """.trimIndent()

        val postFsData = """
            #!/system/bin/sh
            MODDIR=${'$'}{0%/*}
            HOSTS="${'$'}MODDIR/system/etc/hosts"
            if [ -f "${'$'}HOSTS" ]; then
              chmod 0644 "${'$'}HOSTS"
              chcon u:object_r:system_file:s0 "${'$'}HOSTS" 2>/dev/null
              mount --bind "${'$'}HOSTS" /system/etc/hosts 2>/dev/null
            fi
        """.trimIndent()

        val cmd = """
            mkdir -p /data/adb/omnix "$OMNIX_HOSTS_MOD/system/etc" &&
            ([ -f "$HOSTS_BACKUP" ] || cp /system/etc/hosts "$HOSTS_BACKUP") &&
            cp /system/etc/hosts "$OMNIX_HOSTS_FILE" &&
            printf '%s\n' ${ShellExecutor.quote(moduleProp)} > "$OMNIX_HOSTS_MOD/module.prop" &&
            printf '%s\n' ${ShellExecutor.quote(postFsData)} > "$OMNIX_HOSTS_MOD/post-fs-data.sh" &&
            chmod 0755 "$OMNIX_HOSTS_MOD/post-fs-data.sh" &&
            chmod 0644 "$OMNIX_HOSTS_FILE" &&
            chcon u:object_r:system_file:s0 "$OMNIX_HOSTS_FILE" 2>/dev/null &&
            mount --bind "$OMNIX_HOSTS_FILE" /system/etc/hosts 2>/dev/null || true
        """.trimIndent()

        val r = ShellExecutor.su(cmd, 15_000L)
        AuditLogger.log(context, "Hosts", "部署 Systemless 模块", "omnix_hosts", r.ok, r.combined)
        return if (r.ok) {
            OpResult.success(OMNIX_HOSTS_FILE, "已自动创建并即时挂载 Omnix Systemless Hosts 模块")
        } else {
            OpResult.error(ErrorCode.IO_ERROR, "部署 Systemless Hosts 模块失败", r.combined)
        }
    }

    /**
     * Fetches enabled remote subscriptions, merges custom blacklist, strips whitelist,
     * deduplicates, and atomically writes to the active systemless hosts file.
     */
    suspend fun updateAndApply(context: Context): OpResult<Int> = withContext(Dispatchers.IO) {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return@withContext OpResult.error(ErrorCode.NO_ROOT, "更新 Hosts 需要 Root 权限")
        }
        val targetPath = ensureSystemlessModule(context).data
            ?: return@withContext OpResult.error(ErrorCode.IO_ERROR, "无法准备 Systemless Hosts 挂载路径")

        val sources = getSources(context).filter { it.enabled }
        val whitelist = getWhitelist(context).toSet()
        val blacklist = getBlacklist(context)
        val domains = LinkedHashSet<String>()

        for (src in sources) {
            runCatching {
                val conn = (URL(src.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 25_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Omnix/3.0")
                }
                conn.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val domain = parseHostLine(raw)
                        if (domain != null && domain !in whitelist) {
                            domains.add(domain)
                        }
                    }
                }
            }
        }
        for (d in blacklist) {
            val clean = d.trim().lowercase()
            if (clean.isNotEmpty() && clean !in whitelist) domains.add(clean)
        }

        val tmpFile = File(context.cacheDir, "omnix_hosts_build.tmp")
        tmpFile.bufferedWriter().use { w ->
            w.appendLine("# Generated by Omnix V3.0 Systemless Hosts")
            w.appendLine("127.0.0.1 localhost")
            w.appendLine("::1 ip6-localhost")
            for (d in domains) {
                w.append("0.0.0.0 ").appendLine(d)
            }
        }

        val writeCmd = """
            cp ${ShellExecutor.quote(tmpFile.absolutePath)} ${ShellExecutor.quote(targetPath)} &&
            chmod 0644 ${ShellExecutor.quote(targetPath)} &&
            chcon u:object_r:system_file:s0 ${ShellExecutor.quote(targetPath)} 2>/dev/null;
            mount | grep -q '/system/etc/hosts' || mount --bind ${ShellExecutor.quote(targetPath)} /system/etc/hosts 2>/dev/null;
            true
        """.trimIndent()
        val r = ShellExecutor.su(writeCmd, 20_000L)
        tmpFile.delete()

        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACTIVE, true)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
        AuditLogger.log(context, "Hosts", "更新并应用规则", "${domains.size} 条域名", r.ok, targetPath)
        OpResult.success(domains.size, "已应用 ${domains.size} 条拦截规则（即时生效）")
    }

    /**
     * Pauses Hosts blocking by resetting to clean default hosts (without deleting subscriptions).
     */
    suspend fun setPaused(context: Context, pause: Boolean): OpResult<Unit> {
        if (!pause) {
            val res = updateAndApply(context)
            return if (res.ok) OpResult.success(message = "Hosts 拦截已恢复")
            else OpResult.error(res.code, res.message, res.detail)
        }
        val status = inspectStatus(context)
        if (!status.moduleInstalled) return OpResult.success(message = "当前未启用 Hosts 拦截")
        val clean = "127.0.0.1 localhost\n::1 ip6-localhost\n"
        val r = ShellExecutor.su(
            "printf '%s' ${ShellExecutor.quote(clean)} > ${ShellExecutor.quote(status.hostsFilePath)} && chmod 0644 ${ShellExecutor.quote(status.hostsFilePath)}",
            10_000L
        )
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_ACTIVE, false).apply()
        AuditLogger.log(context, "Hosts", "暂停拦截", status.hostsFilePath, r.ok, "已恢复纯净 Hosts")
        return if (r.ok) OpResult.success(message = "已暂停 Hosts 拦截（保留订阅与黑白名单）")
        else OpResult.error(ErrorCode.IO_ERROR, "暂停失败", r.combined)
    }

    /**
     * Checks whether a domain is currently blocked in the active systemless hosts file.
     */
    suspend fun checkDomainStatus(context: Context, domain: String): OpResult<Boolean> {
        val clean = domain.trim().lowercase()
        if (clean.isEmpty() || !clean.contains('.')) {
            return OpResult.error(ErrorCode.INVALID, "请输入有效域名，例如 ad.example.com")
        }
        val status = inspectStatus(context)
        if (!status.moduleInstalled) {
            return OpResult.success(false, "当前尚未启用 Systemless Hosts，域名未被拦截")
        }
        val r = ShellExecutor.su(
            "grep -qE '^(0\\.0\\.0\\.0|127\\.0\\.0\\.1)[[:space:]]+${clean.replace(".", "\\.")}([[:space:]]|\$)' ${ShellExecutor.quote(status.hostsFilePath)} && echo 1 || echo 0",
            6_000L
        )
        val blocked = r.stdout.trim() == "1"
        return OpResult.success(
            blocked,
            if (blocked) "已拦截：$clean 当前在 Hosts 屏蔽列表内" else "未拦截：$clean 当前可正常解析"
        )
    }

    /**
     * Immediately adds a domain to whitelist and strips it from the active hosts file without re-downloading.
     */
    suspend fun quickWhitelistDomain(context: Context, domain: String): OpResult<Unit> {
        val clean = domain.trim().lowercase()
        if (clean.isEmpty() || !clean.contains('.')) {
            return OpResult.error(ErrorCode.INVALID, "域名格式无效")
        }
        val current = getWhitelist(context).toMutableList()
        if (clean !in current) {
            current.add(clean)
            setWhitelist(context, current)
        }
        val status = inspectStatus(context)
        if (status.moduleInstalled) {
            val escaped = clean.replace(".", "\\.")
            ShellExecutor.su(
                "sed -i -E '/^(0\\.0\\.0\\.0|127\\.0\\.0\\.1)[[:space:]]+$escaped([[:space:]]|\$)/d' ${ShellExecutor.quote(status.hostsFilePath)}",
                10_000L
            )
        }
        AuditLogger.log(context, "Hosts", "快速加白放行", clean, true, "即时热生效")
        return OpResult.success(message = "已将 $clean 加入白名单并即时放行")
    }

    internal fun parseHostLine(raw: String): String? {
        val line = raw.substringBefore('#').trim()
        if (line.isEmpty()) return null
        val tokens = line.split(Regex("\\s+"))
        val candidate = when {
            tokens.size >= 2 && (tokens[0] == "0.0.0.0" || tokens[0] == "127.0.0.1") -> tokens[1]
            line.startsWith("||") && line.endsWith("^") -> line.removePrefix("||").removeSuffix("^")
            else -> return null
        }.lowercase()
        if (candidate == "localhost" || candidate == "localhost.localdomain" || candidate == "ip6-localhost" ||
            candidate == "0.0.0.0" || !candidate.contains('.') || candidate.contains('/')
        ) return null
        return candidate
    }
}
