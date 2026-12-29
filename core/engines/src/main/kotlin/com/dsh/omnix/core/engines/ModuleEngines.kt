package com.dsh.omnix.core.engines

import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import com.dsh.omnix.core.system.AdaptStrategy
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.ErrorCode
import com.dsh.omnix.core.system.OpResult
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.RootDetector
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class RepoSource(
    val id: String,
    val name: String,
    val url: String,
    val builtIn: Boolean = false,
    val enabled: Boolean = true
)

@Serializable
data class RepoModule(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val sourceId: String,
    val sourceName: String,
    val homepageUrl: String = "",
    val downloadUrl: String = "",
    val isXposed: Boolean = false
)

@Serializable
data class InstalledModule(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: String,
    val author: String,
    val description: String,
    val enabled: Boolean,
    val pendingRemove: Boolean,
    val pendingUpdate: Boolean,
    val hasAction: Boolean,
    val hasWebUi: Boolean,
    val webRootPath: String,
    val isXposed: Boolean = false,
    val packageName: String = ""
)

@Serializable
data class ModuleFileConflict(
    val relativePath: String,
    val moduleIds: List<String>
)

@Serializable
data class ModuleSnapshot(
    val createdAt: Long,
    val device: String,
    val modules: List<ModuleSnapshotItem>
)

@Serializable
data class ModuleSnapshotItem(
    val id: String,
    val name: String,
    val version: String,
    val enabled: Boolean
)

@Serializable
data class BootScriptItem(
    val name: String,
    val stage: String, // "post-fs-data.d" or "service.d"
    val fullPath: String,
    val executable: Boolean,
    val content: String = ""
)

object ModuleRepoEngine {

    private const val PREF = "omnix_repos_v3"
    private const val KEY_CUSTOM = "custom_sources"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    val defaultSources = listOf(
        RepoSource("ksu", "KernelSU 官方", "https://modules.kernelsu.org/en/", builtIn = true),
        RepoSource("alt", "Magisk Alt Repo", "https://raw.githubusercontent.com/Magisk-Modules-Alt-Repo/json/main/modules.json", builtIn = true),
        RepoSource("lsp", "LSPosed 模块库", "https://modules.lsposed.org/modules.json", builtIn = true)
    )

    fun getAllSources(context: Context): List<RepoSource> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_CUSTOM, null)
        val custom = runCatching {
            if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<List<RepoSource>>(raw)
        }.getOrDefault(emptyList())
        return defaultSources + custom
    }

    fun addCustomSource(context: Context, name: String, url: String): OpResult<RepoSource> {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return OpResult.error(ErrorCode.INVALID, "订阅源地址必须以 http:// 或 https:// 开头")
        }
        val cleanName = name.trim().ifEmpty { "自定义仓库" }
        val custom = getAllSources(context).filterNot { it.builtIn }.toMutableList()
        val item = RepoSource(
            id = "custom_${System.currentTimeMillis()}",
            name = cleanName,
            url = url.trim(),
            builtIn = false
        )
        custom.add(item)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM, json.encodeToString(custom)).apply()
        return OpResult.success(item, "已添加订阅源：$cleanName")
    }

    fun removeCustomSource(context: Context, sourceId: String) {
        val custom = getAllSources(context).filterNot { it.builtIn || it.id == sourceId }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_CUSTOM, json.encodeToString(custom)).apply()
    }

    suspend fun fetchModules(context: Context): OpResult<List<RepoModule>> = withContext(Dispatchers.IO) {
        val sources = getAllSources(context).filter { it.enabled }
        val all = LinkedHashMap<String, RepoModule>()
        var errors = 0

        for (src in sources) {
            runCatching {
                val body = httpGet(src.url)
                val parsed = parseRepoBody(src, body)
                for (m in parsed) {
                    val key = m.id.lowercase()
                    if (!all.containsKey(key)) all[key] = m
                }
            }.onFailure { errors++ }
        }

        if (all.isEmpty() && errors > 0) {
            return@withContext OpResult.error(ErrorCode.IO_ERROR, "拉取仓库失败，请检查网络或代理设置")
        }
        OpResult.success(all.values.toList(), "已加载 ${all.size} 个模块")
    }

    suspend fun downloadModuleZip(
        context: Context,
        module: RepoModule,
        onProgress: (Int) -> Unit = {}
    ): OpResult<File> = withContext(Dispatchers.IO) {
        val url = module.downloadUrl.ifBlank { module.homepageUrl }
        if (url.isBlank()) return@withContext OpResult.error(ErrorCode.INVALID, "该模块没有可用的直链下载地址")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/Modules"
        ).apply { mkdirs() }
        val safeId = module.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(dir, "${safeId}_${module.version.ifBlank { "latest" }}.zip")
        return@withContext runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Omnix/3.0")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    var copied = 0L
                    var read = input.read(buf)
                    while (read >= 0) {
                        out.write(buf, 0, read)
                        copied += read
                        if (total > 0) onProgress(((copied * 100) / total).toInt().coerceIn(0, 100))
                        read = input.read(buf)
                    }
                }
            }
            AuditLogger.log(context, "仓库", "下载模块", module.id, true, target.name)
            OpResult.success(target, "已下载至 ${target.absolutePath}")
        }.getOrElse {
            OpResult.error(ErrorCode.IO_ERROR, "下载失败：${it.message}")
        }
    }

    private fun parseRepoBody(source: RepoSource, body: String): List<RepoModule> {
        val trimmed = body.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val root = json.parseToJsonElement(trimmed)
            val arr = when {
                root is kotlinx.serialization.json.JsonArray -> root
                root is kotlinx.serialization.json.JsonObject && root["modules"] != null -> root["modules"]!!.jsonArray
                else -> return emptyList()
            }
            return arr.mapNotNull { el ->
                val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.content
                    ?: obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.content
                    ?: obj["description"]?.jsonPrimitive?.content ?: id
                val version = obj["version"]?.jsonPrimitive?.content
                    ?: obj["latestRelease"]?.jsonPrimitive?.content ?: ""
                val author = obj["author"]?.jsonPrimitive?.content
                    ?: obj["collaborators"]?.toString()?.take(32) ?: source.name
                val desc = obj["description"]?.jsonPrimitive?.content ?: ""
                val zipUrl = obj["zipUrl"]?.jsonPrimitive?.content
                    ?: obj["downloadUrl"]?.jsonPrimitive?.content
                    ?: obj["url"]?.jsonPrimitive?.content ?: ""
                RepoModule(
                    id = id,
                    name = name,
                    version = version,
                    author = author,
                    description = desc,
                    sourceId = source.id,
                    sourceName = source.name,
                    homepageUrl = obj["homepageUrl"]?.jsonPrimitive?.content
                        ?: obj["url"]?.jsonPrimitive?.content ?: "",
                    downloadUrl = zipUrl,
                    isXposed = source.id == "lsp"
                )
            }
        }
        return emptyList()
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Omnix/3.0")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }
}

object InstalledModulesEngine {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    suspend fun listModules(context: Context): OpResult<List<InstalledModule>> = withContext(Dispatchers.IO) {
        val list = mutableListOf<InstalledModule>()

        // 1. Root modules from /data/adb/modules
        if (PrivilegeManager.state.value.mode == PrivilegeMode.ROOT) {
            val script = """
                for d in /data/adb/modules/*; do
                  [ -d "${'$'}d" ] || continue
                  id="${'$'}(basename "${'$'}d")"
                  [ "${'$'}id" = "lost+found" ] && continue
                  echo "===MOD==="
                  echo "ID=${'$'}id"
                  [ -f "${'$'}d/disable" ] && echo "DISABLED=1" || echo "DISABLED=0"
                  [ -f "${'$'}d/remove" ] && echo "REMOVE=1" || echo "REMOVE=0"
                  [ -f "${'$'}d/update" ] && echo "UPDATE=1" || echo "UPDATE=0"
                  [ -f "${'$'}d/action.sh" ] && echo "ACTION=1" || echo "ACTION=0"
                  [ -f "${'$'}d/webroot/index.html" ] && echo "WEBUI=1" || echo "WEBUI=0"
                  [ -f "${'$'}d/module.prop" ] && cat "${'$'}d/module.prop"
                done
            """.trimIndent()
            val out = ShellExecutor.su(script, 12_000L).stdout
            for (block in out.split("===MOD===")) {
                val lines = block.lines().filter { it.contains('=') }
                if (lines.isEmpty()) continue
                val map = lines.associate {
                    val idx = it.indexOf('=')
                    it.substring(0, idx).trim() to it.substring(idx + 1).trim()
                }
                val id = map["ID"] ?: map["id"] ?: continue
                list += InstalledModule(
                    id = id,
                    name = map["name"].orEmpty().ifEmpty { id },
                    version = map["version"].orEmpty(),
                    versionCode = map["versionCode"].orEmpty(),
                    author = map["author"].orEmpty(),
                    description = map["description"].orEmpty(),
                    enabled = map["DISABLED"] != "1",
                    pendingRemove = map["REMOVE"] == "1",
                    pendingUpdate = map["UPDATE"] == "1",
                    hasAction = map["ACTION"] == "1",
                    hasWebUi = map["WEBUI"] == "1",
                    webRootPath = "/data/adb/modules/$id/webroot"
                )
            }
        }

        // 2. Installed Xposed modules via PackageManager meta-data
        val pm = context.packageManager
        val pkgs = runCatching {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        for (app in pkgs) {
            val meta = app.metaData ?: continue
            if (meta.getBoolean("xposedmodule", false) || meta.containsKey("xposedminversion")) {
                val pi = runCatching { pm.getPackageInfo(app.packageName, 0) }.getOrNull()
                list += InstalledModule(
                    id = "xposed:${app.packageName}",
                    name = pm.getApplicationLabel(app).toString(),
                    version = pi?.versionName.orEmpty(),
                    versionCode = pi?.longVersionCodeCompat()?.toString().orEmpty(),
                    author = app.packageName,
                    description = meta.getString("xposeddescription").orEmpty(),
                    enabled = app.enabled,
                    pendingRemove = false,
                    pendingUpdate = false,
                    hasAction = false,
                    hasWebUi = false,
                    webRootPath = "",
                    isXposed = true,
                    packageName = app.packageName
                )
            }
        }

        OpResult.success(list, "共 ${list.size} 个模块")
    }

    suspend fun setModuleEnabled(context: Context, moduleId: String, enable: Boolean): OpResult<Unit> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "开关模块需要 Root 权限")
        }
        val flag = ShellExecutor.quote("/data/adb/modules/$moduleId/disable")
        val cmd = if (enable) "rm -f $flag" else "touch $flag"
        val r = ShellExecutor.su(cmd, 8_000L)
        AuditLogger.log(context, "模块", if (enable) "启用模块" else "停用模块", moduleId, r.ok, r.combined)
        return if (r.ok) OpResult.success(message = if (enable) "已启用（重启生效）" else "已停用（重启生效）")
        else OpResult.error(ErrorCode.IO_ERROR, "操作失败", r.combined)
    }

    suspend fun uninstallModule(context: Context, moduleId: String): OpResult<Unit> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "卸载模块需要 Root 权限")
        }
        val root = RootDetector.detect(context)
        val qId = ShellExecutor.quote(moduleId)
        val cmd = AdaptStrategy.uninstallModuleCmd(root, qId)
            ?: "touch ${ShellExecutor.quote("/data/adb/modules/$moduleId/remove")}"
        val r = ShellExecutor.su(cmd, 15_000L)
        AuditLogger.log(context, "模块", "卸载模块", moduleId, r.ok, r.combined)
        return if (r.ok) OpResult.success(message = "已标记卸载（重启生效）", detail = r.combined)
        else OpResult.error(ErrorCode.IO_ERROR, "卸载失败", r.combined)
    }

    suspend fun runModuleAction(
        context: Context,
        moduleId: String,
        onLine: (String) -> Unit
    ): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "执行模块 Action 需要 Root 权限")
        }
        val path = "/data/adb/modules/$moduleId/action.sh"
        val cmd = "MODDIR=${ShellExecutor.quote("/data/adb/modules/$moduleId")}; " +
            "export MODDIR; sh ${ShellExecutor.quote(path)} 2>&1"
        val r = ShellExecutor.su(cmd, 60_000L, onLine)
        AuditLogger.log(context, "模块", "执行 Action", moduleId, r.ok, r.combined.take(120))
        return if (r.ok) OpResult.success(r.combined, "Action 执行完成")
        else OpResult.error(ErrorCode.IO_ERROR, "Action 执行异常 (code=${r.exitCode})", r.combined)
    }

    suspend fun flashModuleZip(
        context: Context,
        zipPath: String,
        onLine: (String) -> Unit
    ): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "刷入模块 ZIP 需要 Root 权限")
        }
        val root = RootDetector.detect(context)
        val cmd = AdaptStrategy.installModuleCmd(root, ShellExecutor.quote(zipPath))
            ?: return OpResult.error(ErrorCode.UNSUPPORTED, "未检测到可用的 Magisk / ksud / apd 命令行工具")
        val r = ShellExecutor.su("$cmd 2>&1", 120_000L, onLine)
        AuditLogger.log(context, "模块", "刷入模块", File(zipPath).name, r.ok, r.combined.take(120))
        return if (r.ok) OpResult.success(r.combined, "刷入完成，重启后生效")
        else OpResult.error(ErrorCode.IO_ERROR, "刷入失败 (code=${r.exitCode})", r.combined)
    }

    /**
     * Scans all enabled Root modules to inspect modified system files and detect path conflicts.
     */
    suspend fun detectFileConflicts(): OpResult<List<ModuleFileConflict>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "模块冲突检测需要 Root 权限")
        }
        val cmd = """
            for d in /data/adb/modules/*; do
              [ -d "${'$'}d/system" ] || continue
              [ -f "${'$'}d/disable" ] && continue
              [ -f "${'$'}d/remove" ] && continue
              id="${'$'}(basename "${'$'}d")"
              find "${'$'}d/system" -type f 2>/dev/null | sed "s|^${'$'}d/||" | while read -r rel; do
                printf '%s\t%s\n' "${'$'}rel" "${'$'}id"
              done
            done
        """.trimIndent()
        val out = ShellExecutor.su(cmd, 25_000L).stdout
        val pathMap = LinkedHashMap<String, MutableList<String>>()
        for (line in out.lineSequence()) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val rel = line.substring(0, tab).trim()
            val modId = line.substring(tab + 1).trim()
            pathMap.getOrPut(rel) { mutableListOf() }.add(modId)
        }
        val conflicts = pathMap.filterValues { it.size > 1 }
            .map { (path, mods) -> ModuleFileConflict(relativePath = "/$path", moduleIds = mods.distinct()) }
        return OpResult.success(
            conflicts,
            if (conflicts.isEmpty()) "未检测到模块文件覆盖冲突" else "发现 ${conflicts.size} 处文件覆盖冲突"
        )
    }

    suspend fun inspectModuleFiles(moduleId: String): OpResult<List<String>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "查看模块文件需要 Root 权限")
        }
        val dir = ShellExecutor.quote("/data/adb/modules/$moduleId")
        val out = ShellExecutor.su("find $dir -maxdepth 5 -type f 2>/dev/null | sed 's|^/data/adb/modules/$moduleId/||'", 10_000L).stdout
        val files = out.lines().filter { it.isNotBlank() }.sorted()
        return OpResult.success(files, "共 ${files.size} 个文件")
    }

    suspend fun exportSnapshot(context: Context): OpResult<File> = withContext(Dispatchers.IO) {
        val mods = listModules(context).data.orEmpty().filterNot { it.isXposed }
        val snapshot = ModuleSnapshot(
            createdAt = System.currentTimeMillis(),
            device = "${android.os.Build.BRAND} ${android.os.Build.MODEL}",
            modules = mods.map { ModuleSnapshotItem(it.id, it.name, it.version, it.enabled) }
        )
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Omnix/Snapshots"
        ).apply { mkdirs() }
        val file = File(dir, "omnix_modules_${System.currentTimeMillis()}.json")
        file.writeText(json.encodeToString(snapshot))
        AuditLogger.log(context, "模块", "导出模块快照", file.name, true, "${mods.size} 个模块")
        OpResult.success(file, "已导出 ${mods.size} 个模块快照至 ${file.absolutePath}")
    }
}

object BootScriptEngine {

    suspend fun listScripts(): OpResult<List<BootScriptItem>> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "管理开机脚本需要 Root 权限")
        }
        val cmd = """
            for stage in post-fs-data.d service.d; do
              dir="/data/adb/${'$'}stage"
              [ -d "${'$'}dir" ] || continue
              for f in "${'$'}dir"/*; do
                [ -f "${'$'}f" ] || continue
                [ -x "${'$'}f" ] && ex=1 || ex=0
                printf '%s\t%s\t%s\t%s\n' "${'$'}stage" "${'$'}(basename "${'$'}f")" "${'$'}f" "${'$'}ex"
              done
            done
        """.trimIndent()
        val out = ShellExecutor.su(cmd, 8_000L).stdout
        val list = out.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) null
            else BootScriptItem(stage = p[0], name = p[1], fullPath = p[2], executable = p[3] == "1")
        }
        return OpResult.success(list, "共 ${list.size} 个开机脚本")
    }

    suspend fun readScript(fullPath: String): OpResult<String> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "读取脚本需要 Root 权限")
        }
        val r = ShellExecutor.su("cat ${ShellExecutor.quote(fullPath)}", 6_000L)
        return if (r.ok) OpResult.success(r.stdout) else OpResult.error(ErrorCode.IO_ERROR, "读取失败", r.combined)
    }

    suspend fun saveScript(
        context: Context,
        stage: String,
        fileName: String,
        content: String,
        executable: Boolean = true
    ): OpResult<Unit> {
        if (PrivilegeManager.state.value.mode != PrivilegeMode.ROOT) {
            return OpResult.error(ErrorCode.NO_ROOT, "保存开机脚本需要 Root 权限")
        }
        if (stage != "post-fs-data.d" && stage != "service.d") {
            return OpResult.error(ErrorCode.INVALID, "不支持的脚本阶段：$stage")
        }
        val cleanName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (cleanName.isBlank()) return OpResult.error(ErrorCode.INVALID, "脚本名不能为空")
        val target = "/data/adb/$stage/$cleanName"
        val mode = if (executable) "0755" else "0644"
        val cmd = "mkdir -p /data/adb/$stage && printf '%s' ${ShellExecutor.quote(content)} > ${ShellExecutor.quote(target)} && chmod $mode ${ShellExecutor.quote(target)}"
        val r = ShellExecutor.su(cmd, 10_000L)
        AuditLogger.log(context, "脚本", "保存开机脚本", "$stage/$cleanName", r.ok, "chmod $mode")
        return if (r.ok) OpResult.success(message = "已保存 $target")
        else OpResult.error(ErrorCode.IO_ERROR, "保存失败", r.combined)
    }

    suspend fun toggleExecutable(context: Context, item: BootScriptItem, enable: Boolean): OpResult<Unit> {
        val mode = if (enable) "0755" else "0644"
        val r = ShellExecutor.su("chmod $mode ${ShellExecutor.quote(item.fullPath)}", 6_000L)
        AuditLogger.log(context, "脚本", if (enable) "启用脚本" else "停用脚本", item.name, r.ok, mode)
        return if (r.ok) OpResult.success(message = if (enable) "已设为可执行" else "已取消可执行")
        else OpResult.error(ErrorCode.IO_ERROR, "修改权限失败", r.combined)
    }

    suspend fun deleteScript(context: Context, item: BootScriptItem): OpResult<Unit> {
        val r = ShellExecutor.su("rm -f ${ShellExecutor.quote(item.fullPath)}", 6_000L)
        AuditLogger.log(context, "脚本", "删除脚本", item.name, r.ok, item.fullPath)
        return if (r.ok) OpResult.success(message = "已删除 ${item.name}")
        else OpResult.error(ErrorCode.IO_ERROR, "删除失败", r.combined)
    }

    suspend fun testRun(context: Context, item: BootScriptItem): OpResult<String> {
        val r = ShellExecutor.su("sh ${ShellExecutor.quote(item.fullPath)} 2>&1", 20_000L)
        AuditLogger.log(context, "脚本", "试运行脚本", item.name, r.ok, "exit=${r.exitCode}")
        return if (r.ok) OpResult.success(r.combined.ifBlank { "(无输出，退出码 0)" }, "执行成功")
        else OpResult.error(ErrorCode.IO_ERROR, "执行返回错误码 ${r.exitCode}", r.combined)
    }
}

internal fun android.content.pm.PackageInfo.longVersionCodeCompat(): Long =
    if (android.os.Build.VERSION.SDK_INT >= 28) longVersionCode else @Suppress("DEPRECATION") versionCode.toLong()
