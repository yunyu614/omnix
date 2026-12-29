package com.dsh.omnix.core.engines

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import com.dsh.omnix.core.system.AdaptStrategy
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

enum class ComponentKind(val label: String, val ifwTag: String?) {
    ACTIVITY("Activity", "activity"),
    SERVICE("Service", "service"),
    RECEIVER("Receiver", "broadcast"),
    PROVIDER("Provider", null) // IFW does not support ContentProvider; uses PM channel
}

enum class ComponentControlMode(val label: String, val desc: String) {
    IFW("IFW 防火墙 (推荐)", "写入 /data/system/ifw 规则，不改包状态、覆盖安装不失效、一键删除即还原"),
    PM("PM 组件禁用", "通过 pm disable/enable 控制（支持 Shizuku 与 ContentProvider）")
}

@Serializable
data class AppComponentItem(
    val packageName: String,
    val className: String,
    val simpleName: String,
    val kind: ComponentKind,
    val pmEnabled: Boolean,
    val ifwBlocked: Boolean,
    val exported: Boolean
) {
    val fullName: String get() = "$packageName/$className"
    val isBlocked: Boolean get() = !pmEnabled || ifwBlocked
}

@Serializable
data class ComponentRuleExport(
    val packageName: String,
    val createdAt: Long,
    val ifwBlocked: List<String>,
    val pmDisabled: List<String>
)

object ComponentControlEngine {

    private const val IFW_DIR = "/data/system/ifw"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private fun ifwPath(pkg: String): String = "$IFW_DIR/omnix_${pkg.replace(Regex("[^A-Za-z0-9._]"), "_")}.xml"

    /**
     * Inspects all 4 component types (Activity, Service, Receiver, Provider) of a package,
     * merging live PackageManager enabled state and Omnix IFW XML rules.
     */
    suspend fun inspectComponents(context: Context, packageName: String): OpResult<List<AppComponentItem>> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val flags = PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.MATCH_UNINSTALLED_PACKAGES
            val pi = runCatching { pm.getPackageInfo(packageName, flags) }.getOrNull()
                ?: return@withContext OpResult.error(ErrorCode.NOT_FOUND, "无法读取包信息：$packageName")

            val ifwBlocked = readIfwBlockedSet(packageName)
            val result = mutableListOf<AppComponentItem>()

            fun isPmEnabled(cls: String, defaultEnabled: Boolean): Boolean {
                val state = runCatching {
                    pm.getComponentEnabledSetting(ComponentName(packageName, cls))
                }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                return when (state) {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    else -> defaultEnabled
                }
            }

            pi.activities.orEmpty().forEach { info ->
                val full = "$packageName/${info.name}"
                result += AppComponentItem(
                    packageName = packageName,
                    className = info.name,
                    simpleName = info.name.substringAfterLast('.'),
                    kind = ComponentKind.ACTIVITY,
                    pmEnabled = isPmEnabled(info.name, info.enabled),
                    ifwBlocked = full in ifwBlocked,
                    exported = info.exported
                )
            }
            pi.services.orEmpty().forEach { info ->
                val full = "$packageName/${info.name}"
                result += AppComponentItem(
                    packageName = packageName,
                    className = info.name,
                    simpleName = info.name.substringAfterLast('.'),
                    kind = ComponentKind.SERVICE,
                    pmEnabled = isPmEnabled(info.name, info.enabled),
                    ifwBlocked = full in ifwBlocked,
                    exported = info.exported
                )
            }
            pi.receivers.orEmpty().forEach { info ->
                val full = "$packageName/${info.name}"
                result += AppComponentItem(
                    packageName = packageName,
                    className = info.name,
                    simpleName = info.name.substringAfterLast('.'),
                    kind = ComponentKind.RECEIVER,
                    pmEnabled = isPmEnabled(info.name, info.enabled),
                    ifwBlocked = full in ifwBlocked,
                    exported = info.exported
                )
            }
            pi.providers.orEmpty().forEach { info ->
                val full = "$packageName/${info.name}"
                result += AppComponentItem(
                    packageName = packageName,
                    className = info.name,
                    simpleName = info.name.substringAfterLast('.'),
                    kind = ComponentKind.PROVIDER,
                    pmEnabled = isPmEnabled(info.name, info.enabled),
                    ifwBlocked = false,
                    exported = info.exported
                )
            }

            OpResult.success(
                result.sortedWith(compareByDescending<AppComponentItem> { it.isBlocked }.thenBy { it.kind.ordinal }.thenBy { it.simpleName }),
                "共 ${result.size} 个组件"
            )
        }

    /**
     * Toggles a single component via IFW XML (Root) or PM multi-channel (Root / Shizuku).
     */
    suspend fun toggleComponent(
        context: Context,
        item: AppComponentItem,
        block: Boolean,
        preferredMode: ComponentControlMode
    ): OpResult<Unit> {
        val priv = PrivilegeManager.state.value.mode
        if (priv == PrivilegeMode.NONE) {
            return OpResult.error(ErrorCode.NO_PERM, "控制应用组件需要 Root 或 Shizuku 权限")
        }

        val useIfw = preferredMode == ComponentControlMode.IFW &&
            priv == PrivilegeMode.ROOT &&
            item.kind.ifwTag != null

        return if (useIfw) {
            toggleIfwComponent(context, item, block)
        } else {
            togglePmComponent(context, item, !block, priv)
        }
    }

    private suspend fun togglePmComponent(
        context: Context,
        item: AppComponentItem,
        enable: Boolean,
        priv: PrivilegeMode
    ): OpResult<Unit> {
        val rom = RomDetector.detect(context)
        val channels = AdaptStrategy.resolveFreezeChannels(context, rom, priv)
            .filter { it != FreezeChannel.TOOL }
            .ifEmpty { listOf(FreezeChannel.PM) }

        var lastOut = ""
        for (ch in channels) {
            val cmd = AdaptStrategy.buildComponentToggleScript(ch, item.fullName, enable)
            val r = ShellExecutor.privileged(cmd, priv, 12_000L)
            lastOut = r.combined
            val blocked = r.combined.contains("Failed transaction") || r.combined.contains("SecurityException")
            if (r.ok && !blocked) {
                AuditLogger.log(
                    context, "组件", if (enable) "PM 启用" else "PM 禁用",
                    item.fullName, true, "通道：${ch.label}"
                )
                return OpResult.success(message = if (enable) "已启用 ${item.simpleName}" else "已禁用 ${item.simpleName}")
            }
        }
        return OpResult.error(ErrorCode.ROM_BLOCKED, "PM 组件控制失败", lastOut)
    }

    private suspend fun toggleIfwComponent(
        context: Context,
        item: AppComponentItem,
        block: Boolean
    ): OpResult<Unit> {
        val current = readIfwRulesByTag(item.packageName)
        val tag = item.kind.ifwTag ?: return OpResult.error(ErrorCode.UNSUPPORTED, "IFW 不支持 Provider，请切换 PM 模式")
        val set = current.getOrPut(tag) { LinkedHashSet() }
        if (block) set.add(item.fullName) else set.remove(item.fullName)

        val xml = buildIfwXml(current)
        val path = ifwPath(item.packageName)
        val cmd = if (xml == null) {
            "rm -f ${ShellExecutor.quote(path)}"
        } else {
            "mkdir -p $IFW_DIR && printf '%s' ${ShellExecutor.quote(xml)} > ${ShellExecutor.quote(path)} && chmod 0644 ${ShellExecutor.quote(path)}"
        }
        val r = ShellExecutor.su(cmd, 10_000L)
        AuditLogger.log(
            context, "组件", if (block) "IFW 拦截" else "IFW 放行",
            item.fullName, r.ok, path
        )
        return if (r.ok) {
            OpResult.success(message = if (block) "已通过 IFW 拦截 ${item.simpleName}" else "已移除 IFW 拦截 ${item.simpleName}")
        } else {
            OpResult.error(ErrorCode.IO_ERROR, "写入 IFW 规则失败", r.combined)
        }
    }

    /**
     * One-click restore all disabled/IFW-blocked components for a package.
     */
    suspend fun restoreAllForPackage(context: Context, packageName: String): OpResult<Int> {
        val priv = PrivilegeManager.state.value.mode
        if (priv == PrivilegeMode.NONE) return OpResult.error(ErrorCode.NO_PERM, "需要 Root 或 Shizuku 权限")
        val comps = inspectComponents(context, packageName).data.orEmpty()
        var restored = 0

        if (priv == PrivilegeMode.ROOT) {
            val path = ifwPath(packageName)
            ShellExecutor.su("rm -f ${ShellExecutor.quote(path)}", 6_000L)
            restored += comps.count { it.ifwBlocked }
        }
        val pmDisabled = comps.filter { !it.pmEnabled }
        if (pmDisabled.isNotEmpty()) {
            val rom = RomDetector.detect(context)
            val ch = AdaptStrategy.resolveFreezeChannels(context, rom, priv).firstOrNull { it != FreezeChannel.TOOL } ?: FreezeChannel.PM
            for (c in pmDisabled) {
                val r = ShellExecutor.privileged(AdaptStrategy.buildComponentToggleScript(ch, c.fullName, true), priv, 8_000L)
                if (r.ok) restored++
            }
        }
        AuditLogger.log(context, "组件", "一键还原全部组件", packageName, true, "共还原 $restored 项")
        return OpResult.success(restored, "已还原 $packageName 的 $restored 个受控组件")
    }

    suspend fun exportRules(context: Context, packageName: String): OpResult<File> = withContext(Dispatchers.IO) {
        val comps = inspectComponents(context, packageName).data.orEmpty()
        val export = ComponentRuleExport(
            packageName = packageName,
            createdAt = System.currentTimeMillis(),
            ifwBlocked = comps.filter { it.ifwBlocked }.map { it.fullName },
            pmDisabled = comps.filter { !it.pmEnabled }.map { it.fullName }
        )
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/ComponentRules"
        ).apply { mkdirs() }
        val file = File(dir, "${packageName}_rules.json")
        file.writeText(json.encodeToString(export))
        OpResult.success(file, "已导出规则至 ${file.absolutePath}")
    }

    private suspend fun readIfwBlockedSet(packageName: String): Set<String> =
        readIfwRulesByTag(packageName).values.flatten().toSet()

    private suspend fun readIfwRulesByTag(packageName: String): MutableMap<String, MutableSet<String>> {
        val map = linkedMapOf<String, MutableSet<String>>(
            "activity" to LinkedHashSet(),
            "service" to LinkedHashSet(),
            "broadcast" to LinkedHashSet()
        )
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) return map
        val content = ShellExecutor.su("cat ${ShellExecutor.quote(ifwPath(packageName))} 2>/dev/null", 6_000L).stdout
        if (content.isBlank()) return map

        for (tag in listOf("activity", "service", "broadcast")) {
            val block = Regex("<$tag[^>]*>([\\s\\S]*?)</$tag>").find(content)?.groupValues?.getOrNull(1) ?: continue
            val compRegex = Regex("component-filter\\s+name=\"([^\"]+)\"")
            for (m in compRegex.findAll(block)) {
                map[tag]?.add(m.groupValues[1])
            }
        }
        return map
    }

    suspend fun importRulesJson(context: Context, jsonText: String): OpResult<Int> {
        val priv = PrivilegeManager.state.value.mode
        if (priv == PrivilegeMode.NONE) return OpResult.error(ErrorCode.NO_PERM, "导入组件规则需要 Root 或 Shizuku 权限")
        val parsed = runCatching { json.decodeFromString<ComponentRuleExport>(jsonText) }.getOrNull()
            ?: return OpResult.error(ErrorCode.INVALID, "无法解析组件规则 JSON 文件")
        val comps = inspectComponents(context, parsed.packageName).data.orEmpty()
        val byFull = comps.associateBy { it.fullName }
        var applied = 0
        for (full in parsed.ifwBlocked) {
            val item = byFull[full] ?: continue
            if (toggleComponent(context, item, block = true, preferredMode = ComponentControlMode.IFW).ok) applied++
        }
        for (full in parsed.pmDisabled) {
            val item = byFull[full] ?: continue
            if (toggleComponent(context, item, block = true, preferredMode = ComponentControlMode.PM).ok) applied++
        }
        AuditLogger.log(context, "组件", "导入组件规则", parsed.packageName, applied > 0, "应用 $applied 条")
        return OpResult.success(applied, "已为 ${parsed.packageName} 导入并应用 $applied 条规则")
    }

    internal fun buildIfwXml(rulesByTag: Map<String, Set<String>>): String? {
        val nonEmpty = rulesByTag.filterValues { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null
        return buildString {
            appendLine("<rules>")
            for ((tag, comps) in nonEmpty) {
                appendLine("  <$tag block=\"true\" log=\"false\">")
                for (c in comps) {
                    appendLine("    <component-filter name=\"$c\" />")
                }
                appendLine("  </$tag>")
            }
            appendLine("</rules>")
        }
    }
}
