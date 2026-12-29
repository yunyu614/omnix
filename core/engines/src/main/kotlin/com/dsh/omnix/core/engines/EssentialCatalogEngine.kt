package com.dsh.omnix.core.engines

import android.content.Context
import android.os.Environment
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class CatalogCategory(val label: String) {
    ROOT_MANAGER("Root 管理器"),
    FRAMEWORK_MODULE("常用框架与底座"),
    TOOL_APP("玩机必备应用")
}

@Serializable
data class CatalogEntry(
    val id: String,
    val name: String,
    val category: CatalogCategory,
    val githubRepo: String,
    val packageName: String = "",
    val moduleIdHint: String = "",
    val isModuleZip: Boolean = false,
    val assetKeyword: String = "",
    val description: String,
    val installedVersion: String = ""
)

object EssentialCatalogEngine {

    private val json = Json { ignoreUnknownKeys = true }

    val entries: List<CatalogEntry> = listOf(
        // Root Managers
        CatalogEntry("ksu", "KernelSU", CatalogCategory.ROOT_MANAGER, "tiann/KernelSU", "me.weishu.kernelsu", description = "官方内核级 Root 方案（GKI / LKM）"),
        CatalogEntry("ksun", "KernelSU-Next", CatalogCategory.ROOT_MANAGER, "KernelSU-Next/KernelSU-Next", "com.rifsxd.ksunext", description = "社区活跃维护的 KernelSU 分支"),
        CatalogEntry("sukisu", "SukiSU Ultra", CatalogCategory.ROOT_MANAGER, "ShirkNeko/SukiSU-Ultra", "com.sukisu.ultra", description = "带 SUSFS 等特性的 KSU 分支"),
        CatalogEntry("magisk", "Magisk", CatalogCategory.ROOT_MANAGER, "topjohnwu/Magisk", "com.topjohnwu.magisk", description = "经典通用 Root 方案"),
        CatalogEntry("apatch", "APatch", CatalogCategory.ROOT_MANAGER, "bmax121/APatch", "me.bmax.apatch", description = "基于 KernelPatch 的内核级 Root"),

        // Frameworks & Essential Base Modules (ZIP)
        CatalogEntry("lsposed", "LSPosed (JingMatrix)", CatalogCategory.FRAMEWORK_MODULE, "JingMatrix/LSPosed", moduleIdHint = "zygisk_lsposed", isModuleZip = true, assetKeyword = "zygisk", description = "适配新版本 Android 的主流 Xposed 框架（一键刷入 ZIP）"),
        CatalogEntry("zygisknext", "ZygiskNext", CatalogCategory.FRAMEWORK_MODULE, "Dr-TSNG/ZygiskNext", moduleIdHint = "zygisksu", isModuleZip = true, description = "KernelSU / APatch 独立 Zygisk 实现"),
        CatalogEntry("rezygisk", "ReZygisk", CatalogCategory.FRAMEWORK_MODULE, "PerformanC/ReZygisk", moduleIdHint = "rezygisk", isModuleZip = true, description = "开源轻量的独立 Zygisk 实现"),
        CatalogEntry("pif", "PlayIntegrityFix", CatalogCategory.FRAMEWORK_MODULE, "chiteroman/PlayIntegrityFix", moduleIdHint = "playintegrityfix", isModuleZip = true, description = "修复基础 Play Integrity 设备验证"),
        CatalogEntry("trickystore", "TrickyStore", CatalogCategory.FRAMEWORK_MODULE, "5ec1cff/TrickyStore", moduleIdHint = "tricky_store", isModuleZip = true, description = "基于 Keybox 的 TEE 证书模拟模块"),

        // Essential Tool Apps
        CatalogEntry("shizuku", "Shizuku", CatalogCategory.TOOL_APP, "RikkaApps/Shizuku", "moe.shizuku.privileged.api", description = "免 Root 授权冻结、组件控制与分包安装"),
        CatalogEntry("noactive", "NoActive 墓碑", CatalogCategory.TOOL_APP, "MyFlv/NoActive", "cn.myflv.noactive", description = "国产 ROM 常用 Xposed 后台墓碑优化")
    )

    suspend fun loadWithInstalledStatus(context: Context): List<CatalogEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val modVersions = if (PrivilegeManager.state.value.mode == PrivilegeMode.ROOT) {
            ShellExecutor.su(
                "for d in /data/adb/modules/*; do [ -f \"\$d/module.prop\" ] && echo \"\$(basename \"\$d\")=\$(grep '^version=' \"\$d/module.prop\" | head -n1 | cut -d= -f2-)\"; done",
                6_000L
            ).stdout.lines().mapNotNull {
                val i = it.indexOf('=')
                if (i > 0) it.substring(0, i).lowercase() to it.substring(i + 1).trim() else null
            }.toMap()
        } else emptyMap()

        entries.map { item ->
            val ver = when {
                item.packageName.isNotEmpty() -> runCatching {
                    pm.getPackageInfo(item.packageName, 0).versionName.orEmpty()
                }.getOrDefault("")
                item.moduleIdHint.isNotEmpty() ->
                    modVersions.entries.firstOrNull { it.key.contains(item.moduleIdHint) }?.value.orEmpty()
                else -> ""
            }
            item.copy(installedVersion = ver)
        }
    }

    /**
     * Resolves the latest GitHub Release asset (.apk or .zip) and downloads it to Download/Omnix/Catalog/.
     */
    suspend fun downloadLatestAsset(context: Context, item: CatalogEntry): OpResult<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiUrl = "https://api.github.com/repos/${item.githubRepo}/releases/latest"
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "Omnix/3.0")
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val root = json.parseToJsonElement(body).jsonObject
                val assets = root["assets"]?.jsonArray ?: return@withContext OpResult.error(
                    ErrorCode.NOT_FOUND,
                    "未在 ${item.githubRepo} 最新版本找到可下载附件"
                )
                val wantExt = if (item.isModuleZip) ".zip" else ".apk"
                val matched = assets.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .filter { it["name"]?.jsonPrimitive?.content.orEmpty().lowercase().endsWith(wantExt) }
                val chosen = matched.firstOrNull {
                    item.assetKeyword.isNotBlank() &&
                        it["name"]?.jsonPrimitive?.content.orEmpty().contains(item.assetKeyword, true)
                } ?: matched.firstOrNull {
                    !it["name"]?.jsonPrimitive?.content.orEmpty().contains("debug", true)
                } ?: matched.firstOrNull()
                    ?: return@withContext OpResult.error(ErrorCode.NOT_FOUND, "未找到匹配的 $wantExt 文件")

                val fileName = chosen["name"]!!.jsonPrimitive.content
                val dlUrl = chosen["browser_download_url"]!!.jsonPrimitive.content
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Omnix/Catalog"
                ).apply { mkdirs() }
                val outFile = File(dir, fileName)

                val dlConn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Omnix/3.0")
                }
                dlConn.inputStream.use { input ->
                    outFile.outputStream().use { out -> input.copyTo(out) }
                }
                AuditLogger.log(context, "资源库", "下载官方包", item.name, true, outFile.name)
                OpResult.success(outFile, "已下载 ${outFile.name}")
            }.getOrElse {
                OpResult.error(ErrorCode.IO_ERROR, "拉取 ${item.name} 失败：${it.message}")
            }
        }
}
