package com.dsh.modrepo.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.modrepo.ui.components.AppIconImage
import com.dsh.modrepo.ui.components.RemoteIconImage
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.modrepo.ui.components.shareFile
import com.dsh.modrepo.webui.WebUiActivity
import com.dsh.omnix.core.designsystem.OmnixIconBadge
import com.dsh.omnix.core.designsystem.OmnixLiquidButton
import com.dsh.omnix.core.designsystem.OmnixLiquidSearchBar
import com.dsh.omnix.core.designsystem.OmnixLiquidToggle
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.AppGovernanceEngine
import com.dsh.omnix.core.engines.InstalledModulesEngine
import com.dsh.omnix.core.engines.ModuleFileConflict
import com.dsh.omnix.core.engines.ModuleRepoEngine
import com.dsh.omnix.core.engines.RepoModule
import com.dsh.omnix.core.engines.RepoModuleDetail
import com.dsh.omnix.core.engines.TranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesScreen(
    vm: OmnixViewModel,
    contentPadding: PaddingValues
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) }
    val installed by vm.installedModules.collectAsState()
    val repo by vm.repoModules.collectAsState()
    val repoLoading by vm.repoLoading.collectAsState()
    val repoSources by vm.repoSources.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedSourceId by remember { mutableStateOf<String?>(null) }

    var conflictsDialog by remember { mutableStateOf<List<ModuleFileConflict>?>(null) }
    var filesDialog by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showAddRepoDialog by remember { mutableStateOf(false) }
    var downloadedZipToFlash by remember { mutableStateOf<Pair<String, File>?>(null) }
    var detailTarget by remember { mutableStateOf<RepoModule?>(null) }
    var busyDownloadId by remember { mutableStateOf<String?>(null) }

    // Unified streaming terminal sheet state
    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) {
            vm.notify("该模块未提供主页链接")
            return
        }
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            vm.notify("无法打开链接：$url")
        }
    }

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

    fun downloadAndHandleModule(m: RepoModule, overrideUrl: String = "") {
        scope.launch {
            busyDownloadId = "${m.sourceId}:${m.id}"
            vm.notify("正在解析并下载 ${m.name}…")
            val res = ModuleRepoEngine.downloadModuleAsset(ctx, m, overrideUrl)
            busyDownloadId = null
            if (!res.ok || res.data == null) {
                vm.notify(res.message)
                return@launch
            }
            val file = res.data!!
            if (m.isXposed || file.name.endsWith(".apk", true)) {
                val inst = AppGovernanceEngine.installPackageFile(ctx, file)
                vm.notify(inst.message)
                vm.loadInstalledModules()
            } else {
                downloadedZipToFlash = m.name to file
            }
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
            1 -> if (repo.isEmpty()) vm.loadRepoModules(silent = true)
        }
    }

    val repoVersionById = remember(repo) { repo.associate { it.id.lowercase() to it.version } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "模块中心",
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.4).sp),
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (tabIndex == 0) "已安装 ${installed.size} 个模块" else "聚合 ${repo.size} 个在线模块",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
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
                } else {
                    IconButton(onClick = { showSourcesDialog = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "仓库源管理")
                    }
                    IconButton(onClick = { vm.loadRepoModules() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新仓库")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("已安装", "模块仓库").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = tabIndex == idx,
                    onClick = { tabIndex = idx },
                    shape = SegmentedButtonDefaults.itemShape(idx, 2)
                ) {
                    Text(label, fontWeight = FontWeight.SemiBold)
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
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (showXposed) "未检测到已安装的 Xposed 模块。" else "暂无已安装 Root 模块，或当前未授予 Root 权限。",
                                    color = cs.onSurfaceVariant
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
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (mod.isXposed && mod.packageName.isNotBlank()) {
                                    AppIconImage(mod.packageName, size = 40.dp)
                                } else {
                                    OmnixIconBadge(icon = Icons.Outlined.Extension, tint = cs.primary, size = 40.dp)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            mod.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (hasUpdate) OmnixStatusPill("新版 $remoteVer", StatusTone.OK)
                                        if (mod.pendingRemove) OmnixStatusPill("待卸载", StatusTone.DANGER)
                                    }
                                    Text(
                                        "${mod.version} · ${mod.author}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(mod.description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3)
                            }
                            if (!mod.isXposed) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (mod.hasWebUi) {
                                        OutlinedButton(onClick = {
                                            WebUiActivity.launch(ctx, mod.id, mod.name, mod.webRootPath)
                                        }) {
                                            Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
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
                if (repoLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                }
                OmnixLiquidSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索模块名称、包名、作者或简介…"
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Per-source filter chips with live counts
                val countsBySource = remember(repo) { repo.groupingBy { it.sourceId }.eachCount() }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = selectedSourceId == null,
                            onClick = { selectedSourceId = null },
                            label = { Text("全部 (${repo.size})") }
                        )
                    }
                    items(repoSources.filter { it.enabled }, key = { it.id }) { src ->
                        val cnt = countsBySource[src.id] ?: 0
                        FilterChip(
                            selected = selectedSourceId == src.id,
                            onClick = { selectedSourceId = src.id },
                            label = { Text("${src.name} ($cnt)") }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                val shown = remember(repo, selectedSourceId, searchQuery) {
                    repo.filter { m ->
                        (selectedSourceId == null || m.sourceId == selectedSourceId) &&
                            (searchQuery.isBlank() ||
                                m.name.contains(searchQuery, true) ||
                                m.id.contains(searchQuery, true) ||
                                m.author.contains(searchQuery, true) ||
                                m.description.contains(searchQuery, true))
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (shown.isEmpty()) {
                        item {
                            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    if (repoLoading) "正在同步 KernelSU / LSPosed / Alt 仓库…"
                                    else "暂无匹配模块，点击右上角刷新或检查仓库源设置。",
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(shown, key = { "${it.sourceId}:${it.id}" }) { m ->
                        val cacheKey = "${m.sourceId}:${m.id}"
                        var translatedDesc by remember(cacheKey) {
                            mutableStateOf(TranslationEngine.getCached(ctx, cacheKey))
                        }
                        var translating by remember(cacheKey) { mutableStateOf(false) }
                        val accentTint = when (m.sourceId) {
                            "ksu" -> Color(0xFF2563EB)
                            "lsp" -> Color(0xFF7C3AED)
                            "ksun" -> Color(0xFF0D9488)
                            "alt" -> Color(0xFFD97706)
                            else -> cs.primary
                        }

                        OmnixTonalCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { detailTarget = m },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                RemoteIconImage(
                                    url = m.iconUrl,
                                    fallbackTitle = m.name,
                                    accentTint = accentTint,
                                    size = 44.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = m.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.padding(horizontal = 3.dp))
                                        OmnixStatusPill(
                                            text = if (m.isXposed) "Xposed" else m.sourceName,
                                            tone = if (m.isXposed) StatusTone.WARN else StatusTone.INFO
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            if (m.version.isNotBlank()) append("${m.version} · ")
                                            append(m.author)
                                            if (m.stars > 0) append(" · ★ ${m.stars}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val displayDesc = translatedDesc ?: m.description
                                    if (displayDesc.isNotBlank()) {
                                        Text(
                                            text = displayDesc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "点击查看详情与更新日志",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.primary.copy(alpha = 0.85f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (m.description.isNotBlank() && translatedDesc == null && !TranslationEngine.containsMostlyChinese(m.description)) {
                                        TextButton(enabled = !translating, onClick = {
                                            scope.launch {
                                                translating = true
                                                translatedDesc = TranslationEngine.translateToZh(ctx, cacheKey, m.description)
                                                translating = false
                                            }
                                        }) { Text(if (translating) "…" else "译") }
                                    }
                                    val isDlBusy = busyDownloadId == cacheKey
                                    IconButton(
                                        enabled = busyDownloadId == null,
                                        onClick = { downloadAndHandleModule(m) }
                                    ) {
                                        if (isDlBusy) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.Download, contentDescription = "下载")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rich Module Detail ModalBottomSheet
    detailTarget?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var detail by remember(target) { mutableStateOf<RepoModuleDetail?>(null) }
        var loadingDetail by remember(target) { mutableStateOf(true) }
        val cacheKey = "${target.sourceId}:${target.id}"
        var translatedDesc by remember(cacheKey) { mutableStateOf(TranslationEngine.getCached(ctx, cacheKey)) }

        LaunchedEffect(target) {
            loadingDetail = true
            detail = ModuleRepoEngine.fetchModuleDetail(target).data
            loadingDetail = false
        }

        ModalBottomSheet(
            onDismissRequest = { detailTarget = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RemoteIconImage(
                        url = target.iconUrl,
                        fallbackTitle = target.name,
                        accentTint = cs.primary,
                        size = 54.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(target.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${target.id} · ${target.author}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OmnixStatusPill(target.sourceName, StatusTone.INFO)
                            if (target.version.isNotBlank()) OmnixStatusPill(target.version, StatusTone.OK)
                            if (target.stars > 0) OmnixStatusPill("★ ${target.stars}", StatusTone.WARN)
                        }
                    }
                }

                val desc = translatedDesc ?: target.description
                if (desc.isNotBlank()) {
                    Text(desc, style = MaterialTheme.typography.bodyMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    val dlUrl = detail?.resolvedDownloadUrl.orEmpty()
                    val isDlBusy = busyDownloadId == cacheKey
                    OmnixLiquidButton(
                        enabled = busyDownloadId == null,
                        accent = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            detailTarget = null
                            downloadAndHandleModule(target, dlUrl)
                        }
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(16.dp))
                        Text(
                            text = when {
                                isDlBusy -> "下载中…"
                                target.isXposed -> "下载并安装 APK"
                                else -> "下载并刷入 ZIP"
                            },
                            color = cs.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OmnixLiquidButton(
                        accent = false,
                        onClick = {
                            openExternalUrl(detail?.resolvedHomepageUrl.orEmpty().ifBlank { target.homepageUrl })
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = cs.onSurface, modifier = Modifier.size(16.dp))
                        Text("主页", color = cs.onSurface, style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (loadingDetail) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.padding(6.dp))
                        Text("正在加载更新日志与发布版本…", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                } else {
                    val d = detail
                    if (d != null && d.releases.isNotEmpty()) {
                        HorizontalDivider()
                        Text("最新发布版本", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        d.releases.take(3).forEach { rel ->
                            OmnixTonalCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    detailTarget = null
                                    downloadAndHandleModule(target.copy(version = rel.version), rel.downloadUrl)
                                },
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        rel.title.ifBlank { rel.version },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(rel.publishedAt, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                                if (rel.changelog.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(rel.changelog, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 6)
                                }
                            }
                        }
                    }
                    if (!d?.readme.isNullOrBlank()) {
                        HorizontalDivider()
                        Text("模块说明 (README)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(d.readme, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Repository Source Management Dialog
    if (showSourcesDialog) {
        AlertDialog(
            onDismissRequest = { showSourcesDialog = false },
            title = { Text("仓库源管理") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    repoSources.forEach { src ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(src.url, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!src.builtIn) {
                                    IconButton(onClick = { vm.removeCustomRepoSource(src.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "删除源", modifier = Modifier.size(18.dp))
                                    }
                                }
                                OmnixLiquidToggle(
                                    checked = src.enabled,
                                    onCheckedChange = { en -> vm.toggleRepoSource(src.id, en) }
                                )
                            }
                        }
                    }
                    TextButton(onClick = {
                        showSourcesDialog = false
                        showAddRepoDialog = true
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.padding(2.dp))
                        Text("添加自定义 JSON 仓库源")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSourcesDialog = false
                    vm.loadRepoModules()
                }) { Text("保存并刷新") }
            },
            dismissButton = { TextButton(onClick = { showSourcesDialog = false }) { Text("关闭") } }
        )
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
}
