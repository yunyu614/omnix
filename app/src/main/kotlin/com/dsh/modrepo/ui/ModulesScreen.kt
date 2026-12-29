package com.dsh.modrepo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.modrepo.ui.components.shareFile
import com.dsh.modrepo.webui.WebUiActivity
import com.dsh.omnix.core.designsystem.OmnixLiquidSearchBar
import com.dsh.omnix.core.designsystem.OmnixLiquidToggle
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.BootScriptEngine
import com.dsh.omnix.core.engines.InstalledModulesEngine
import com.dsh.omnix.core.engines.ModuleFileConflict
import com.dsh.omnix.core.engines.ModuleRepoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ModulesScreen(
    vm: OmnixViewModel,
    contentPadding: PaddingValues
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var tabIndex by remember { mutableIntStateOf(0) }
    val installed by vm.installedModules.collectAsState()
    val repo by vm.repoModules.collectAsState()
    val scripts by vm.bootScripts.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var conflictsDialog by remember { mutableStateOf<List<ModuleFileConflict>?>(null) }
    var filesDialog by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var showAddRepoDialog by remember { mutableStateOf(false) }
    var showAddScriptDialog by remember { mutableStateOf(false) }
    var downloadedZipToFlash by remember { mutableStateOf<Pair<String, File>?>(null) }

    // Unified streaming terminal sheet state
    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun flashZipWithTerminal(displayName: String, zipFile: File) {
        scope.launch {
            termTitle = "刷入模块 · $displayName"
            termOutput = "准备刷入：${zipFile.name}\n"
            termRunning = true
            termSuccess = null
            val sb = StringBuilder(termOutput)
            val res = InstalledModulesEngine.flashModuleZip(ctx, zipFile.absolutePath) { line ->
                sb.appendLine(line)
                termOutput = sb.toString()
            }
            termRunning = false
            termSuccess = res.ok
            if (!res.ok && res.detail.isNotBlank()) {
                sb.appendLine(res.detail)
                termOutput = sb.toString()
            }
            vm.notify(res.message)
            vm.loadInstalledModules()
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val cached = withContext(Dispatchers.IO) {
                    val dst = File(ctx.cacheDir, "module_flash_${System.currentTimeMillis()}.zip")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dst.outputStream().use { out -> input.copyTo(out) }
                    }
                    dst
                }
                flashZipWithTerminal(cached.name, cached)
            }
        }
    }

    LaunchedEffect(tabIndex) {
        when (tabIndex) {
            0 -> vm.loadInstalledModules()
            1 -> if (repo.isEmpty()) vm.loadRepoModules()
            2 -> vm.loadBootScripts()
        }
    }

    val repoVersionById = remember(repo) { repo.associate { it.id.lowercase() to it.version } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("模块中心", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Row {
                if (tabIndex == 0) {
                    IconButton(onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) }) {
                        Icon(Icons.Outlined.InstallMobile, contentDescription = "本地刷入模块 ZIP")
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val res = InstalledModulesEngine.detectFileConflicts()
                            if (res.ok) conflictsDialog = res.data.orEmpty()
                            else vm.notify(res.message)
                        }
                    }) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = "文件冲突检测")
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val res = InstalledModulesEngine.exportSnapshot(ctx)
                            vm.notify(res.message)
                            res.data?.let { shareFile(ctx, it, "application/json") }
                        }
                    }) {
                        Icon(Icons.Outlined.Save, contentDescription = "导出换机快照")
                    }
                } else if (tabIndex == 1) {
                    IconButton(onClick = { showAddRepoDialog = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "添加自定义仓库")
                    }
                    IconButton(onClick = { vm.loadRepoModules() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新仓库")
                    }
                } else {
                    IconButton(onClick = { showAddScriptDialog = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "新建开机脚本")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("已安装", "模块仓库", "开机脚本").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = tabIndex == idx,
                    onClick = { tabIndex = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 3)
                ) {
                    Text(label)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (tabIndex) {
            0 -> {
                var showXposed by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !showXposed, onClick = { showXposed = false }, label = { Text("Root 模块") })
                        FilterChip(selected = showXposed, onClick = { showXposed = true }, label = { Text("Xposed 模块") })
                    }
                    if (!showXposed) {
                        TextButton(onClick = { zipPicker.launch(arrayOf("application/zip", "*/*")) }) {
                            Text("本地刷入 ZIP")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val filtered = installed.filter { it.isXposed == showXposed }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (showXposed) "未检测到已安装的 Xposed 模块。" else "暂无已安装 Root 模块，或当前未授予 Root 权限。",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(filtered, key = { it.id }) { mod ->
                        val remoteVer = repoVersionById[mod.id.lowercase()]
                        val hasUpdate = !remoteVer.isNullOrBlank() && mod.version.isNotBlank() && remoteVer != mod.version
                        OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(mod.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (hasUpdate) OmnixStatusPill("新版 $remoteVer", StatusTone.OK)
                                        if (mod.pendingRemove) OmnixStatusPill("待卸载", StatusTone.DANGER)
                                    }
                                    Text(
                                        "${mod.version} · ${mod.author}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!mod.isXposed) {
                                    OmnixLiquidToggle(
                                        checked = mod.enabled,
                                        onCheckedChange = { checked ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            scope.launch {
                                                val res = InstalledModulesEngine.setModuleEnabled(ctx, mod.id, checked)
                                                vm.notify(res.message)
                                                vm.loadInstalledModules()
                                            }
                                        }
                                    )
                                }
                            }
                            if (mod.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(mod.description, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            }
                            if (!mod.isXposed) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (mod.hasWebUi) {
                                        OutlinedButton(onClick = {
                                            WebUiActivity.launch(ctx, mod.id, mod.name, mod.webRootPath)
                                        }) {
                                            Icon(Icons.Outlined.Public, contentDescription = null)
                                            Spacer(Modifier.padding(2.dp))
                                            Text("WebUI")
                                        }
                                    }
                                    if (mod.hasAction) {
                                        OutlinedButton(onClick = {
                                            scope.launch {
                                                termTitle = "Action · ${mod.name}"
                                                termOutput = ""
                                                termRunning = true
                                                termSuccess = null
                                                val sb = StringBuilder()
                                                val res = InstalledModulesEngine.runModuleAction(ctx, mod.id) { line ->
                                                    sb.appendLine(line)
                                                    termOutput = sb.toString()
                                                }
                                                termRunning = false
                                                termSuccess = res.ok
                                            }
                                        }) {
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                            Text("Action")
                                        }
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            val res = InstalledModulesEngine.inspectModuleFiles(mod.id)
                                            if (res.ok) filesDialog = mod.name to res.data.orEmpty()
                                            else vm.notify(res.message)
                                        }
                                    }) {
                                        Icon(Icons.Outlined.FolderOpen, contentDescription = "文件透视")
                                    }
                                    IconButton(onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch {
                                            val res = InstalledModulesEngine.uninstallModule(ctx, mod.id)
                                            vm.notify(res.message)
                                            vm.loadInstalledModules()
                                        }
                                    }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "卸载")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                OmnixLiquidSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索模块名称、ID 或简介…"
                )
                Spacer(modifier = Modifier.height(10.dp))
                val shown = repo.filter {
                    searchQuery.isBlank() ||
                        it.name.contains(searchQuery, true) ||
                        it.id.contains(searchQuery, true) ||
                        it.description.contains(searchQuery, true)
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (shown.isEmpty()) {
                        item {
                            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                                Text("暂无匹配模块，请检查网络或点击右上角刷新仓库。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    items(shown, key = { "${it.sourceId}:${it.id}" }) { m ->
                        val cacheKey = "${m.sourceId}:${m.id}"
                        var translatedDesc by remember(cacheKey) {
                            mutableStateOf(com.dsh.omnix.core.engines.TranslationEngine.getCached(ctx, cacheKey))
                        }
                        var translating by remember(cacheKey) { mutableStateOf(false) }

                        OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("${m.version} · ${m.sourceName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (m.description.isNotBlank() && translatedDesc == null) {
                                        TextButton(enabled = !translating, onClick = {
                                            scope.launch {
                                                translating = true
                                                translatedDesc = com.dsh.omnix.core.engines.TranslationEngine.translateToZh(ctx, cacheKey, m.description)
                                                translating = false
                                            }
                                        }) { Text(if (translating) "…" else "译") }
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            vm.notify("正在下载 ${m.name}…")
                                            val res = ModuleRepoEngine.downloadModuleZip(ctx, m)
                                            if (res.ok && res.data != null) {
                                                downloadedZipToFlash = m.name to res.data!!
                                            } else {
                                                vm.notify(res.message)
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Outlined.Download, contentDescription = "下载")
                                    }
                                }
                            }
                            val displayDesc = translatedDesc ?: m.description
                            if (displayDesc.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(displayDesc, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (scripts.isEmpty()) {
                        item {
                            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                                Text("暂无 post-fs-data.d / service.d 开机脚本，点击右上角 + 可快速创建。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    items(scripts, key = { it.fullPath }) { item ->
                        OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    OmnixStatusPill(text = item.stage, tone = StatusTone.INFO)
                                }
                                OmnixLiquidToggle(
                                    checked = item.executable,
                                    onCheckedChange = { en ->
                                        scope.launch {
                                            val res = BootScriptEngine.toggleExecutable(ctx, item, en)
                                            vm.notify(res.message)
                                            vm.loadBootScripts()
                                        }
                                    }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    scope.launch {
                                        termTitle = "试运行 · ${item.name}"
                                        termOutput = ""
                                        termRunning = true
                                        termSuccess = null
                                        val res = BootScriptEngine.testRun(ctx, item)
                                        termOutput = res.data ?: res.detail
                                        termRunning = false
                                        termSuccess = res.ok
                                    }
                                }) { Text("试运行") }
                                TextButton(onClick = {
                                    scope.launch {
                                        val res = BootScriptEngine.deleteScript(ctx, item)
                                        vm.notify(res.message)
                                        vm.loadBootScripts()
                                    }
                                }) { Text("删除") }
                            }
                        }
                    }
                }
            }
        }
    }

    termTitle?.let { title ->
        TerminalOutputSheet(
            title = title,
            output = termOutput,
            running = termRunning,
            success = termSuccess,
            onDismiss = { termTitle = null },
            onCopied = { vm.notify(it) }
        )
    }

    downloadedZipToFlash?.let { (name, file) ->
        AlertDialog(
            onDismissRequest = { downloadedZipToFlash = null },
            title = { Text("下载完成") },
            text = { Text("已保存至：${file.absolutePath}\n\n是否立即通过本机 Root 后端刷入「$name」？") },
            confirmButton = {
                Button(onClick = {
                    downloadedZipToFlash = null
                    flashZipWithTerminal(name, file)
                }) { Text("立即刷入") }
            },
            dismissButton = { TextButton(onClick = { downloadedZipToFlash = null }) { Text("稍后") } }
        )
    }

    conflictsDialog?.let { list ->
        AlertDialog(
            onDismissRequest = { conflictsDialog = null },
            title = { Text("模块文件冲突检测") },
            text = {
                if (list.isEmpty()) Text("所有已启用模块之间未检测到系统文件覆盖冲突。")
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.take(20).forEach { c ->
                        Text("${c.relativePath}\n  ↳ 冲突模块：${c.moduleIds.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { conflictsDialog = null }) { Text("知道了") } }
        )
    }

    filesDialog?.let { (name, files) ->
        AlertDialog(
            onDismissRequest = { filesDialog = null },
            title = { Text("文件透视 · $name") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(files) { f -> Text(f, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(onClick = { filesDialog = null }) { Text("关闭") } }
        )
    }

    if (showAddRepoDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            title = { Text("添加自定义仓库源") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("仓库名称") })
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("JSON 订阅地址") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = ModuleRepoEngine.addCustomSource(ctx, name, url)
                    vm.notify(res.message)
                    showAddRepoDialog = false
                    vm.loadRepoModules()
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddRepoDialog = false }) { Text("取消") } }
        )
    }

    if (showAddScriptDialog) {
        var stage by remember { mutableStateOf("service.d") }
        var fileName by remember { mutableStateOf("custom.sh") }
        var content by remember { mutableStateOf("#!/system/bin/sh\n# 在此编写开机脚本\n") }
        AlertDialog(
            onDismissRequest = { showAddScriptDialog = false },
            title = { Text("新建开机脚本") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = stage == "service.d", onClick = { stage = "service.d" }, label = { Text("service.d") })
                        FilterChip(selected = stage == "post-fs-data.d", onClick = { stage = "post-fs-data.d" }, label = { Text("post-fs-data.d") })
                    }
                    OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("文件名") })
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("脚本内容") }, minLines = 4)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = BootScriptEngine.saveScript(ctx, stage, fileName, content, true)
                        vm.notify(res.message)
                        showAddScriptDialog = false
                        vm.loadBootScripts()
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddScriptDialog = false }) { Text("取消") } }
        )
    }
}
