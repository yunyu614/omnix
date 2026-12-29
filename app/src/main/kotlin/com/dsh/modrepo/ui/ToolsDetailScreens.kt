package com.dsh.modrepo.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.modrepo.ui.components.AppIconImage
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.modrepo.ui.components.copyText
import com.dsh.modrepo.ui.components.shareFile
import com.dsh.modrepo.ui.components.sharePlainText
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.AppGovernanceEngine
import com.dsh.omnix.core.engines.AppOpEntry
import com.dsh.omnix.core.engines.DexCompileMode
import com.dsh.omnix.core.engines.FlashPartitionEngine
import com.dsh.omnix.core.engines.FreezePresetStore
import com.dsh.omnix.core.engines.ManagedApp
import com.dsh.omnix.core.engines.PartitionItem
import com.dsh.omnix.core.engines.PayloadEntry
import com.dsh.omnix.core.engines.RebootTarget
import com.dsh.omnix.core.engines.SafetyTier
import com.dsh.omnix.core.system.AppStateAction
import com.dsh.omnix.core.system.AuditEntry
import com.dsh.omnix.core.system.AuditLogger
import com.dsh.omnix.core.system.CleanableTarget
import com.dsh.omnix.core.system.SystemDiagnostics
import com.dsh.omnix.core.system.WifiCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppFreezeScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val apps by vm.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var onlyFrozen by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var presets by remember { mutableStateOf(FreezePresetStore.listGroups(ctx)) }
    var showSaveGroupDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.loadApps(includeSystem = true) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "应用冻结与场景分组",
            onBack = onBack,
            actions = {
                if (selected.isNotEmpty()) {
                    IconButton(onClick = { showSaveGroupDialog = true }) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = "存为场景分组")
                    }
                }
            }
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索应用名称或包名…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (presets.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    presets.forEach { grp ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val r = AppGovernanceEngine.applyAppAction(ctx, grp.packages, AppStateAction.DISABLE)
                                    vm.notify("场景「${grp.name}」：${r.message}")
                                    vm.loadApps(true)
                                }
                            },
                            label = { Text("一键冻：${grp.name} (${grp.packages.size})") },
                            trailingIcon = {
                                IconButton(onClick = {
                                    FreezePresetStore.deleteGroup(ctx, grp.id)
                                    presets = FreezePresetStore.listGroups(ctx)
                                }) { Icon(Icons.Outlined.Delete, contentDescription = "删除分组") }
                            }
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !onlyFrozen, onClick = { onlyFrozen = false }, label = { Text("全部") })
                FilterChip(selected = onlyFrozen, onClick = { onlyFrozen = true }, label = { Text("已冻结 / 暂停") })
                if (selected.isNotEmpty()) {
                    Button(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            val r = AppGovernanceEngine.applyAppAction(ctx, selected.toList(), AppStateAction.DISABLE)
                            vm.notify(r.message)
                            selected.clear()
                            vm.loadApps(true)
                        }
                    }) { Text("批量冻结 (${selected.size})") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val r = AppGovernanceEngine.applyAppAction(ctx, selected.toList(), AppStateAction.SUSPEND)
                            vm.notify(r.message)
                            selected.clear()
                            vm.loadApps(true)
                        }
                    }) { Text("暂停") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val r = AppGovernanceEngine.applyAppAction(ctx, selected.toList(), AppStateAction.ENABLE)
                            vm.notify(r.message)
                            selected.clear()
                            vm.loadApps(true)
                        }
                    }) { Text("解冻") }
                }
            }
        }
        val shown = apps.filter { app ->
            (!onlyFrozen || !app.enabled || app.suspended) &&
                (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(shown, key = { it.packageName }) { app ->
                val isChecked = app.packageName in selected
                OmnixTonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { if (isChecked) selected.remove(app.packageName) else selected.add(app.packageName) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Checkbox(checked = isChecked, onCheckedChange = {
                            if (it) selected.add(app.packageName) else selected.remove(app.packageName)
                        })
                        AppIconImage(app.packageName, size = 38.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        val (statusText, tone) = when {
                            !app.enabled -> "已冻结" to StatusTone.WARN
                            app.suspended -> "已暂停" to StatusTone.INFO
                            app.safetyTier == SafetyTier.DANGER -> "核心勿动" to StatusTone.DANGER
                            else -> "正常" to StatusTone.OK
                        }
                        OmnixStatusPill(statusText, tone)
                    }
                }
            }
        }
    }

    if (showSaveGroupDialog) {
        var groupName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveGroupDialog = false },
            title = { Text("保存冻结场景分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将当前选中的 ${selected.size} 个应用存为场景分组（同步支持下拉快捷磁贴一键触发）。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = groupName, onValueChange = { groupName = it }, label = { Text("分组名称（如 游戏清理组）") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    FreezePresetStore.saveGroup(ctx, groupName, selected.toList())
                    presets = FreezePresetStore.listGroups(ctx)
                    vm.notify("已保存冻结分组")
                    showSaveGroupDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showSaveGroupDialog = false }) { Text("取消") } }
        )
    }
}

@Composable
fun ApkExportInstallScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val apps by vm.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var pickedFile by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<AppGovernanceEngine.ApkArchivePreview?>(null) }
    var allowDowngrade by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var lastExported by remember { mutableStateOf<File?>(null) }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val cached = withContext(Dispatchers.IO) {
                    val seg = uri.lastPathSegment?.substringAfterLast('/')?.replace(Regex("[^A-Za-z0-9._-]"), "_") ?: "package.apk"
                    val ext = seg.substringAfterLast('.', "apk")
                    val dst = File(ctx.cacheDir, "install_${System.currentTimeMillis()}.$ext")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dst.outputStream().use { out -> input.copyTo(out) }
                    }
                    dst
                }
                pickedFile = cached
                preview = AppGovernanceEngine.inspectApkArchive(ctx, cached)
                if (preview?.isDowngrade == true) allowDowngrade = true
            }
        }
    }

    LaunchedEffect(Unit) { vm.loadApps(includeSystem = true) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("纯 APK 导出与增强安装", onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("增强型本地安装器（支持 .apk / .apks / .xapk / .apkm）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { apkPicker.launch(arrayOf("*/*")) }) {
                        Text("选择本地安装包 (SAF)")
                    }
                    preview?.let { p ->
                        Spacer(Modifier.height(10.dp))
                        Text("${p.appLabel} (${p.versionName})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${p.packageName} · ${SystemDiagnostics.formatBytes(p.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (p.installedVersionName != null) {
                            Spacer(Modifier.height(4.dp))
                            OmnixStatusPill(
                                text = if (p.isDowngrade) "降级安装（当前 ${p.installedVersionName}）" else "覆盖/升级（当前 ${p.installedVersionName}）",
                                tone = if (p.isDowngrade) StatusTone.WARN else StatusTone.INFO
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = allowDowngrade, onCheckedChange = { allowDowngrade = it })
                                Text("允许降级安装 (-d)", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(enabled = !installing && pickedFile != null, onClick = {
                                scope.launch {
                                    installing = true
                                    val r = AppGovernanceEngine.installPackageFile(ctx, pickedFile!!, allowDowngrade = allowDowngrade)
                                    vm.notify(r.message)
                                    installing = false
                                }
                            }) { Text(if (installing) "安装中…" else "开始安装") }
                        }
                    }
                }
            }
            lastExported?.let { file ->
                item {
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("最近导出：${file.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(file.absolutePath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            IconButton(onClick = { shareFile(ctx, file, "application/vnd.android.package-archive") }) {
                                Icon(Icons.Outlined.Share, contentDescription = "分享 APK")
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("筛选要纯导出的应用（仅导出纯 APK / .apks，不碰数据）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val shown = apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
            items(shown, key = { it.packageName }) { app ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppIconImage(app.packageName, size = 38.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${app.versionName} · ${SystemDiagnostics.formatBytes(app.apkSizeBytes)} · ${app.primaryAbi} · API ${app.targetSdk}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                val r = AppGovernanceEngine.exportPureApk(ctx, app.packageName)
                                vm.notify(r.message)
                                if (r.ok) lastExported = r.data
                            }
                        }) { Text(if (app.isSplit) "导出 .apks" else "导出 .apk") }
                    }
                }
            }
        }
    }
}

@Composable
fun AppOpsScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val isExpanded = LocalIsExpandedScreen.current
    val scope = rememberCoroutineScope()
    val apps by vm.apps.collectAsState()
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<ManagedApp?>(null) }
    var ops by remember { mutableStateOf<List<AppOpEntry>>(emptyList()) }

    LaunchedEffect(Unit) { vm.loadApps(includeSystem = false) }

    @Composable
    fun AppList(modifier: Modifier) {
        Column(modifier = modifier) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("选择应用查看 AppOps 权限…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            val shown = apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.packageName }) { app ->
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth(), onClick = {
                        selected = app
                        scope.launch {
                            val r = AppGovernanceEngine.getAppOps(app.packageName)
                            if (r.ok) ops = r.data.orEmpty() else vm.notify(r.message)
                        }
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppIconImage(app.packageName, size = 36.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun OpsDetail(app: ManagedApp, modifier: Modifier) {
        LazyColumn(modifier = modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ops, key = { it.op }) { entry ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("${entry.label} (${entry.op})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("allow" to "允许", "ignore" to "忽略", "deny" to "拒绝").forEach { (m, lbl) ->
                            FilterChip(
                                selected = entry.mode.equals(m, true),
                                onClick = {
                                    scope.launch {
                                        val r = AppGovernanceEngine.setAppOp(ctx, app.packageName, entry.op, m)
                                        vm.notify(r.message)
                                        ops = AppGovernanceEngine.getAppOps(app.packageName).data.orEmpty()
                                    }
                                },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        val cur = selected
        ToolTopBar(
            title = if (!isExpanded && cur != null) cur.label else "AppOps 深度权限",
            onBack = { if (!isExpanded && cur != null) selected = null else onBack() }
        )
        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                AppList(Modifier.weight(0.42f).fillMaxHeight())
                if (cur != null) OpsDetail(cur, Modifier.weight(0.58f).fillMaxHeight())
                else Column(Modifier.weight(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("在左侧选择一个应用管理其 AppOps 权限", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            if (cur == null) AppList(Modifier.fillMaxSize())
            else OpsDetail(cur, Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartitionsPayloadScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var partitions by remember { mutableStateOf<List<PartitionItem>>(emptyList()) }
    var recommendedBoot by remember { mutableStateOf("init_boot") }
    var useOnlineUrl by remember { mutableStateOf(true) }
    var sourceInput by remember { mutableStateOf("") }
    var parsing by remember { mutableStateOf(false) }
    var payloadEntries by remember { mutableStateOf<List<PayloadEntry>>(emptyList()) }
    val selectedPayloadParts = remember { mutableStateListOf<String>() }

    // Terminal output sheet for extraction
    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    // Partition flash 4-gate confirmation state
    var pendingFlashPart by remember { mutableStateOf<PartitionItem?>(null) }
    var flashConfirm by remember { mutableStateOf<Pair<PartitionItem, File>?>(null) }
    var flashAutoBackup by remember { mutableStateOf(true) }

    val recommendedBase = remember(recommendedBoot) {
        recommendedBoot.removeSuffix("_a").removeSuffix("_b")
    }

    fun parseSource(src: String) {
        scope.launch {
            parsing = true
            payloadEntries = emptyList()
            selectedPayloadParts.clear()
            val r = FlashPartitionEngine.listPayloadPartitions(ctx, src)
            if (r.ok) {
                val list = r.data.orEmpty()
                payloadEntries = list
                list.firstOrNull { it.name == recommendedBase && !it.isIncremental }?.let {
                    selectedPayloadParts.add(it.name)
                }
                vm.notify(r.message)
            } else {
                vm.notify(r.message)
            }
            parsing = false
        }
    }

    val payloadSafPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                parsing = true
                vm.notify("正在读取本地包…")
                val cached = withContext(Dispatchers.IO) {
                    val dst = File(ctx.cacheDir, "payload_input_${System.currentTimeMillis()}.bin")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dst.outputStream().use { out -> input.copyTo(out) }
                    }
                    dst
                }
                sourceInput = cached.absolutePath
                parseSource(cached.absolutePath)
            }
        }
    }

    val flashImgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val part = pendingFlashPart
        if (uri != null && part != null) {
            scope.launch {
                val cached = withContext(Dispatchers.IO) {
                    val dst = File(ctx.cacheDir, "flash_${part.name}_${System.currentTimeMillis()}.img")
                    ctx.contentResolver.openInputStream(uri)?.use { input ->
                        dst.outputStream().use { out -> input.copyTo(out) }
                    }
                    dst
                }
                flashConfirm = part to cached
            }
        }
    }

    LaunchedEffect(Unit) {
        recommendedBoot = FlashPartitionEngine.detectRecommendedRootPartition(ctx)
        val r = FlashPartitionEngine.listPartitions(ctx)
        if (r.ok) partitions = r.data.orEmpty()
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("分区、字库与 Payload", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val envState by vm.env.collectAsState()
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("OTA 升级保 Root 三步引导", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "① 本机推荐修补分区：$recommendedBoot\n" +
                            "② 下方贴全量包直链（或选本地包）解析并一键提取 $recommendedBase.img\n" +
                            "③ 打开本机 Root 管理器修补提取出的镜像，再在下方分区列表安全刷写",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (envState.root.managerPackage.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                val launch = ctx.packageManager.getLaunchIntentForPackage(envState.root.managerPackage)
                                if (launch != null) ctx.startActivity(launch)
                                else vm.notify("未找到已安装的 Root 管理器")
                            }) { Text("打开 ${envState.root.name}") }
                        }
                        Button(onClick = {
                            scope.launch {
                                val r = FlashPartitionEngine.backupCriticalPartitions(ctx)
                                vm.notify(r.message)
                            }
                        }) { Text("备份关键 EFS/NVRAM") }
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Payload 在线直链 / 本地按需提取", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "输入 ROM 全量包 http(s) 直链即可通过 HTTP Range 列出全部分区并按需提取，无需下载完整大包。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = useOnlineUrl, onClick = { useOnlineUrl = true }, label = { Text("在线直链 (URL)") })
                        FilterChip(selected = !useOnlineUrl, onClick = { useOnlineUrl = false }, label = { Text("本地文件 (SAF)") })
                    }
                    Spacer(Modifier.height(8.dp))
                    if (useOnlineUrl) {
                        OutlinedTextField(
                            value = sourceInput,
                            onValueChange = { sourceInput = it },
                            label = { Text("粘贴 ROM 全量包或 payload.bin 直链 URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(enabled = !parsing && sourceInput.isNotBlank(), onClick = { parseSource(sourceInput) }) {
                            Text(if (parsing) "正在解析分区表…" else "解析可提取分区")
                        }
                    } else {
                        Button(enabled = !parsing, onClick = { payloadSafPicker.launch(arrayOf("*/*")) }) {
                            Text(if (parsing) "读取解析中…" else "选择本地 ZIP / payload.bin")
                        }
                    }

                    if (payloadEntries.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(
                                selected = recommendedBase in selectedPayloadParts,
                                onClick = {
                                    if (recommendedBase !in selectedPayloadParts && payloadEntries.any { it.name == recommendedBase }) {
                                        selectedPayloadParts.add(recommendedBase)
                                    }
                                },
                                label = { Text("选中本机推荐 ($recommendedBase)") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val common = setOf("init_boot", "boot", "vendor_boot", "dtbo", "vbmeta")
                                    payloadEntries.filter { it.name in common && !it.isIncremental }.forEach {
                                        if (it.name !in selectedPayloadParts) selectedPayloadParts.add(it.name)
                                    }
                                },
                                label = { Text("常用引导分区") }
                            )
                            FilterChip(selected = false, onClick = { selectedPayloadParts.clear() }, label = { Text("清空选择") })
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = selectedPayloadParts.isNotEmpty(),
                            onClick = {
                                scope.launch {
                                    termTitle = "Payload 提取 (${selectedPayloadParts.size} 个分区)"
                                    termOutput = "目标分区：${selectedPayloadParts.joinToString(", ")}\n"
                                    termRunning = true
                                    termSuccess = null
                                    val sb = StringBuilder(termOutput)
                                    val r = FlashPartitionEngine.extractPayloadPartitions(
                                        ctx, sourceInput, selectedPayloadParts.toList()
                                    ) { line ->
                                        sb.appendLine(line)
                                        termOutput = sb.toString()
                                    }
                                    termRunning = false
                                    termSuccess = r.ok
                                    if (!r.ok && r.detail.isNotBlank()) {
                                        sb.appendLine(r.detail)
                                        termOutput = sb.toString()
                                    }
                                    vm.notify(r.message)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("提取已选分区 (${selectedPayloadParts.size})") }
                    }
                }
            }

            if (payloadEntries.isNotEmpty()) {
                item {
                    Text(
                        "解析结果（共 ${payloadEntries.size} 个分区，勾选按需提取）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(payloadEntries, key = { "pay:${it.name}" }) { entry ->
                    val checked = entry.name in selectedPayloadParts
                    OmnixTonalCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (!entry.isIncremental) {
                                if (checked) selectedPayloadParts.remove(entry.name) else selectedPayloadParts.add(entry.name)
                            }
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(
                                checked = checked,
                                enabled = !entry.isIncremental,
                                onCheckedChange = { c ->
                                    if (c) selectedPayloadParts.add(entry.name) else selectedPayloadParts.remove(entry.name)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(entry.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (entry.name == recommendedBase) OmnixStatusPill("本机推荐", StatusTone.OK)
                                    if (entry.isIncremental) OmnixStatusPill("增量包需旧镜像", StatusTone.WARN)
                                }
                                Text(entry.sizeHuman, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (partitions.isNotEmpty()) {
                item {
                    Text("本机物理分区（共 ${partitions.size} 个）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
            }
            items(partitions, key = { it.name }) { part ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(part.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (part.isCritical) OmnixStatusPill("关键字库", StatusTone.WARN)
                            }
                            Text(SystemDiagnostics.formatBytes(part.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    vm.notify("正在备份 ${part.name}…")
                                    val r = FlashPartitionEngine.backupPartition(ctx, part)
                                    vm.notify(r.message)
                                }
                            }) { Text("备份") }
                            TextButton(onClick = {
                                pendingFlashPart = part
                                flashImgPicker.launch(arrayOf("*/*"))
                            }) { Text("刷写") }
                        }
                    }
                }
            }
        }
    }

    flashConfirm?.let { (part, imgFile) ->
        AlertDialog(
            onDismissRequest = { flashConfirm = null },
            title = { Text("高危操作确认 · 刷写 ${part.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("目标分区：${part.name} (${SystemDiagnostics.formatBytes(part.sizeBytes)})", style = MaterialTheme.typography.bodySmall)
                    Text("待刷镜像：${imgFile.name} (${SystemDiagnostics.formatBytes(imgFile.length())})", style = MaterialTheme.typography.bodySmall)
                    Text("写入前将强制执行 Magic Header 镜像头校验与容量检查。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("刷前自动备份原分区（强烈推荐）", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = flashAutoBackup, onCheckedChange = { flashAutoBackup = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    flashConfirm = null
                    scope.launch {
                        vm.notify("正在校验并刷写 ${part.name}…")
                        val r = FlashPartitionEngine.flashPartitionSafely(ctx, part, imgFile, flashAutoBackup)
                        vm.notify(r.message)
                    }
                }) { Text("确认校验并写入") }
            },
            dismissButton = { TextButton(onClick = { flashConfirm = null }) { Text("取消") } }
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
}

@Composable
fun RebootRescueScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var guides by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var confirmTarget by remember { mutableStateOf<RebootTarget?>(null) }

    LaunchedEffect(Unit) { guides = FlashPartitionEngine.rescueGuide(ctx) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("高级重启与救砖指南", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(RebootTarget.entries) { target ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth(), onClick = { confirmTarget = target }) {
                    Text(target.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(target.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Text("本机救砖安全网指引", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
            items(guides) { (title, body) ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    confirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            title = { Text("确认执行：${target.label}") },
            text = { Text(target.desc) },
            confirmButton = {
                Button(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    confirmTarget = null
                    scope.launch {
                        val r = FlashPartitionEngine.reboot(ctx, target)
                        vm.notify(r.message)
                    }
                }) { Text("立即执行") }
            },
            dismissButton = { TextButton(onClick = { confirmTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
fun DexOptScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val apps by vm.apps.collectAsState()
    var compileAll by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var pickedPkg by remember { mutableStateOf<String?>(null) }
    var selectedMode by remember { mutableStateOf(DexCompileMode.SPEED_PROFILE) }

    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) { vm.loadApps(includeSystem = false) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("DEX2OAT 编译优化", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = compileAll, onClick = { compileAll = true }, label = { Text("优化全部应用 (-a)") })
                        FilterChip(selected = !compileAll, onClick = { compileAll = false }, label = { Text("选择单个应用") })
                    }
                    Spacer(Modifier.height(8.dp))
                    DexCompileMode.entries.forEach { m ->
                        FilterChip(
                            selected = selectedMode == m,
                            onClick = { selectedMode = m },
                            label = { Text("${m.label} — ${m.desc}") },
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        enabled = compileAll || pickedPkg != null,
                        onClick = {
                            scope.launch {
                                val target = if (compileAll) null else pickedPkg
                                termTitle = "DEX2OAT · ${target ?: "全部应用"}"
                                termOutput = "正在执行 ${selectedMode.label}…\n"
                                termRunning = true
                                termSuccess = null
                                val sb = StringBuilder(termOutput)
                                val r = AppGovernanceEngine.compileDex(ctx, target, selectedMode) { line ->
                                    sb.appendLine(line)
                                    termOutput = sb.toString()
                                }
                                termRunning = false
                                termSuccess = r.ok
                                if (r.data?.isNotBlank() == true) termOutput = sb.appendLine(r.data).toString()
                                vm.notify(r.message)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("开始 DEX 编译优化") }
                }
            }
            if (!compileAll) {
                item {
                    OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("搜索要优化的应用…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                val shown = apps.filter { search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true) }
                items(shown, key = { it.packageName }) { app ->
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth(), onClick = { pickedPkg = app.packageName }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppIconImage(app.packageName, size = 36.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (pickedPkg == app.packageName) OmnixStatusPill("已选", StatusTone.OK)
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
}

@Composable
fun DiagnosticsScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val env by vm.env.collectAsState()

    fun buildSanitizedReport(): String = buildString {
        appendLine("=== Omnix V3.0 脱敏环境诊断报告 ===")
        appendLine("设备：${env.hardware?.brand} ${env.hardware?.model} (${env.hardware?.device})")
        appendLine("ROM：${env.rom.romName} | Android ${env.hardware?.androidVersion} (API ${env.hardware?.sdkInt})")
        appendLine("内核：${env.hardware?.kernelVersion}")
        appendLine("权限通道：${env.privilege.mode.label} | Root：${env.root.label}")
        appendLine("分区布局：${if (env.rom.isAbDevice) "A/B (${env.rom.slotSuffix})" else "单槽"} | 节点：${env.rom.blockByNameDir}")
        appendLine("--- 体检项 ---")
        env.integrityItems.forEach { appendLine("• ${it.name}: ${it.value} [${it.status}]") }
        appendLine("--- 适配策略 ---")
        env.quirks.forEach { appendLine("• $it") }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "环境体检与硬件电池",
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    copyText(ctx, "Omnix 诊断报告", buildSanitizedReport())
                    vm.notify("已复制脱敏诊断报告")
                }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "复制脱敏报告") }
                IconButton(onClick = {
                    sharePlainText(ctx, "Omnix 环境诊断报告", buildSanitizedReport())
                }) { Icon(Icons.Outlined.Share, contentDescription = "分享脱敏报告") }
            }
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Root 与完整性透明体检", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
            items(env.integrityItems) { item ->
                val tone = when (item.status) {
                    "OK" -> StatusTone.OK
                    "WARN" -> StatusTone.WARN
                    else -> StatusTone.INFO
                }
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OmnixStatusPill(item.value, tone)
                    }
                    if (item.hint.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(item.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            env.hardware?.let { hw ->
                item {
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        Text("硬件档案", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("机型：${hw.brand} ${hw.model} (${hw.device})", style = MaterialTheme.typography.bodySmall)
                        Text("系统：Android ${hw.androidVersion} (API ${hw.sdkInt}) · 安全补丁 ${hw.securityPatch}", style = MaterialTheme.typography.bodySmall)
                        Text("内核：${hw.kernelVersion}", style = MaterialTheme.typography.bodySmall)
                        Text("SoC：${hw.socHardware} · ABI：${hw.supportedAbis}", style = MaterialTheme.typography.bodySmall)
                        Text("内存：${hw.totalRamGb} · 存储：${hw.storageSummary} · Widevine：${hw.widevineLevel}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            env.battery?.let { b ->
                item {
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        Text("电池健康（纯只读观测）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text("电量：${b.level}% (${b.status}) · 温度：${b.temperatureC}°C · 电压：${b.voltageMv} mV", style = MaterialTheme.typography.bodySmall)
                        Text("电流：${b.currentMa?.let { "${it} mA" } ?: "不可读"} · 功率：${b.powerWatts?.let { "%.2f W".format(it) } ?: "不可读"}", style = MaterialTheme.typography.bodySmall)
                        Text("循环次数：${b.cycleCount ?: "节点未公开"} · 健康度：${b.healthPercent?.let { "$it%" } ?: "节点未公开"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogcatScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf("logcat") }
    var filter by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }

    fun load() {
        scope.launch {
            val r = SystemDiagnostics.readLogs(source, filter)
            if (r.ok) lines = r.data.orEmpty() else vm.notify(r.message)
        }
    }
    LaunchedEffect(source) { load() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "实时日志工作台",
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    copyText(ctx, "Omnix Logcat", lines.joinToString("\n"))
                    vm.notify("已复制 ${lines.size} 行日志")
                }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "复制日志") }
            }
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("logcat" to "Logcat", "avc" to "SELinux AVC", "crash" to "崩溃日志", "dmesg" to "dmesg 内核").forEach { (id, lbl) ->
                    FilterChip(selected = source == id, onClick = { source = id }, label = { Text(lbl) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = filter, onValueChange = { filter = it }, placeholder = { Text("关键词 / 包名过滤") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { load() }) { Text("刷新") }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(lines) { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
fun WifiPasswordsScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<WifiCredential>>(emptyList()) }
    LaunchedEffect(Unit) {
        val r = SystemDiagnostics.readWifiPasswords()
        if (r.ok) list = r.data.orEmpty() else vm.notify(r.message)
    }
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("Wi-Fi 密码查看", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list) { w ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(w.ssid, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                OmnixStatusPill(w.security, StatusTone.INFO)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("密码：${w.password}", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                        }
                        Row {
                            IconButton(onClick = {
                                copyText(ctx, w.ssid, w.password)
                                vm.notify("已复制「${w.ssid}」密码")
                            }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "复制密码") }
                            IconButton(onClick = {
                                val wifiUri = "WIFI:T:WPA;S:${w.ssid};P:${w.password};;"
                                sharePlainText(ctx, "Wi-Fi: ${w.ssid}", "SSID: ${w.ssid}\n密码: ${w.password}\n标准配置串: $wifiUri")
                            }) { Icon(Icons.Outlined.Share, contentDescription = "分享 Wi-Fi 配置") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SafeCleanerScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var targets by remember { mutableStateOf<List<CleanableTarget>>(emptyList()) }
    LaunchedEffect(Unit) {
        val r = SystemDiagnostics.scanSafeCleanTargets()
        if (r.ok) targets = r.data.orEmpty() else vm.notify(r.message)
    }
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("安全残留清理", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Button(onClick = {
                    scope.launch {
                        val r = SystemDiagnostics.cleanTargets(ctx, targets)
                        vm.notify(r.message)
                        targets = SystemDiagnostics.scanSafeCleanTargets().data.orEmpty()
                    }
                }) { Text("一键清理全部安全缓存") }
            }
            items(targets, key = { it.id }) { t ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(t.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OmnixStatusPill(SystemDiagnostics.formatBytes(t.sizeBytes), StatusTone.INFO)
                    }
                }
            }
        }
    }
}

@Composable
fun AuditLogScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()) }

    LaunchedEffect(Unit) { entries = AuditLogger.readAll(ctx) }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("操作审计记录", onBack, actions = {
            OutlinedButton(onClick = {
                scope.launch {
                    AuditLogger.clear(ctx)
                    entries = emptyList()
                    vm.notify("已清空审计记录")
                }
            }) { Text("清空") }
        })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries) { e ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("[${e.category}] ${e.action} · ${e.target}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OmnixStatusPill(if (e.ok) "成功" else "失败", if (e.ok) StatusTone.OK else StatusTone.DANGER)
                    }
                    Text("${fmt.format(Date(e.timestamp))} · ${e.privilege} · ${e.summary}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
