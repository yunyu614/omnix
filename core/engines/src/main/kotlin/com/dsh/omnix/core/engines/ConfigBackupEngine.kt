package com.dsh.omnix.core.engines

import android.content.Context
import android.os.Environment
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class OmnixConfigBundle(
    val version: Int = 3,
    val exportedAt: Long,
    val customRepos: List<RepoSource> = emptyList(),
    val freezeGroups: List<FreezePresetGroup> = emptyList(),
    val hostsSources: List<HostsSource> = emptyList(),
    val hostsWhitelist: List<String> = emptyList(),
    val hostsBlacklist: List<String> = emptyList(),
    val customSpoofPresets: List<DevicePreset> = emptyList()
)

object ConfigBackupEngine {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    suspend fun exportConfig(context: Context): OpResult<File> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = OmnixConfigBundle(
                exportedAt = System.currentTimeMillis(),
                customRepos = ModuleRepoEngine.getAllSources(context).filterNot { it.builtIn },
                freezeGroups = FreezePresetStore.listGroups(context),
                hostsSources = SystemlessHostsEngine.getSources(context),
                hostsWhitelist = SystemlessHostsEngine.getWhitelist(context),
                hostsBlacklist = SystemlessHostsEngine.getBlacklist(context),
                customSpoofPresets = DeviceSpoofEngine.getCustomPresets(context)
            )
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Omnix/ConfigBackup"
            ).apply { mkdirs() }
            val file = File(dir, "omnix_config_${System.currentTimeMillis()}.json")
            file.writeText(json.encodeToString(bundle))
            AuditLogger.log(context, "配置", "导出 Omnix 配置", file.name, true, "已备份全部用户配置")
            OpResult.success(file, "已导出配置至 ${file.absolutePath}")
        }.getOrElse {
            OpResult.error(ErrorCode.IO_ERROR, "导出配置失败：${it.message}")
        }
    }

    suspend fun importConfig(context: Context, jsonText: String): OpResult<String> = withContext(Dispatchers.IO) {
        val bundle = runCatching { json.decodeFromString<OmnixConfigBundle>(jsonText) }.getOrNull()
            ?: return@withContext OpResult.error(ErrorCode.INVALID, "配置文件格式无效")

        bundle.customRepos.forEach { ModuleRepoEngine.addCustomSource(context, it.name, it.url) }
        bundle.freezeGroups.forEach { FreezePresetStore.saveGroup(context, it.name, it.packages) }
        if (bundle.hostsSources.isNotEmpty()) SystemlessHostsEngine.saveSources(context, bundle.hostsSources)
        if (bundle.hostsWhitelist.isNotEmpty()) SystemlessHostsEngine.setWhitelist(context, bundle.hostsWhitelist)
        if (bundle.hostsBlacklist.isNotEmpty()) SystemlessHostsEngine.setBlacklist(context, bundle.hostsBlacklist)
        bundle.customSpoofPresets.forEach { DeviceSpoofEngine.saveCustomPreset(context, it.title, it.props) }

        val summary = "已导入：${bundle.customRepos.size} 个仓库源、${bundle.freezeGroups.size} 个冻结组、${bundle.customSpoofPresets.size} 个伪装方案"
        AuditLogger.log(context, "配置", "导入 Omnix 配置", "bundle v${bundle.version}", true, summary)
        OpResult.success(summary, summary)
    }
}
