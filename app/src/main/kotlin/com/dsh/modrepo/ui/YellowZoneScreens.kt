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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.dsh.modrepo.ui.components.AppIconImage
import com.dsh.modrepo.ui.components.shareFile
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixLiquidSearchBar
import com.dsh.omnix.core.designsystem.OmnixLiquidToggle
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.AppComponentItem
import com.dsh.omnix.core.engines.ComponentControlEngine
import com.dsh.omnix.core.engines.ComponentControlMode
import com.dsh.omnix.core.engines.ComponentKind
import com.dsh.omnix.core.engines.ComponentSmartTagger
import com.dsh.omnix.core.engines.DeviceSpoofEngine
import com.dsh.omnix.core.engines.HostsSource
import com.dsh.omnix.core.engines.ManagedApp
import com.dsh.omnix.core.engines.SystemlessHostsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent
        )
    )
}

/* ========================= 1. Systemless Hosts ========================= */

@Composable
fun SystemlessHostsScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val status by vm.hostsStatus.collectAsState()
    var sources by remember { mutableStateOf(SystemlessHostsEngine.getSources(ctx)) }
    var whitelistText by remember { mutableStateOf(SystemlessHostsEngine.getWhitelist(ctx).joinToString("\n")) }
    var blacklistText by remember { mutableStateOf(SystemlessHostsEngine.getBlacklist(ctx).joinToString("\n")) }
    var busy by remember { mutableStateOf(false) }
    var showAddSource by remember { mutableStateOf(false) }

    // Domain lookup & instant whitelist
    var queryDomain by remember { mutableStateOf("") }
    var domainCheckResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(Unit) { vm.refreshHosts() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "Systemless Hosts",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAddSource = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "添加规则源")
                }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(status?.backendLabel ?: "正在探测挂载后端…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("挂载文件：${status?.hostsFilePath ?: "-"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OmnixStatusPill(
                            text = if (status?.isActive == true) "已拦截 ${status?.blockedCount} 条" else "未启用 / 已暂停",
                            tone = if (status?.isActive == true) StatusTone.OK else StatusTone.WARN
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status?.moduleInstalled == false) {
                            Button(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    val r = SystemlessHostsEngine.ensureSystemlessModule(ctx)
                                    vm.notify(r.message)
                                    vm.refreshHosts()
                                    busy = false
                                }
                            }) { Text("一键部署挂载模块") }
                        }
                        Button(enabled = !busy, onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                busy = true
                                SystemlessHostsEngine.setWhitelist(ctx, whitelistText.lines())
                                SystemlessHostsEngine.setBlacklist(ctx, blacklistText.lines())
                                val r = SystemlessHostsEngine.updateAndApply(ctx)
                                vm.notify(r.message)
                                vm.refreshHosts()
                                busy = false
                            }
                        }) {
                            Icon(Icons.Outlined.Sync, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text(if (busy) "更新中…" else "拉取并应用")
                        }
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                val r = SystemlessHostsEngine.setPaused(ctx, pause = status?.isActive == true)
                                vm.notify(r.message)
                                vm.refreshHosts()
                                busy = false
                            }
                        }) {
                            Text(if (status?.isActive == true) "暂停拦截" else "恢复拦截")
                        }
                    }
                }
            }

            // Domain lookup & instant whitelist card
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("域名拦截查询与秒放行", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = queryDomain,
                            onValueChange = { queryDomain = it },
                            placeholder = { Text("输入域名，如 ad.example.com") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            scope.launch {
                                val r = SystemlessHostsEngine.checkDomainStatus(ctx, queryDomain)
                                if (r.ok) domainCheckResult = (r.data == true) to r.message
                                else vm.notify(r.message)
                            }
                        }) { Icon(Icons.Outlined.Search, contentDescription = "查询") }
                    }
                    domainCheckResult?.let { (blocked, msg) ->
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            if (blocked) {
                                TextButton(onClick = {
                                    scope.launch {
                                        val r = SystemlessHostsEngine.quickWhitelistDomain(ctx, queryDomain)
                                        vm.notify(r.message)
                                        whitelistText = SystemlessHostsEngine.getWhitelist(ctx).joinToString("\n")
                                        domainCheckResult = false to "已放行：${queryDomain.trim().lowercase()}"
                                        vm.refreshHosts()
                                    }
                                }) { Text("一键加白放行") }
                            }
                        }
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("远程规则订阅源", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    sources.forEach { src ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = src.enabled,
                                onCheckedChange = { checked ->
                                    sources = sources.map { if (it.id == src.id) it.copy(enabled = checked) else it }
                                    SystemlessHostsEngine.saveSources(ctx, sources)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(src.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("自定义白名单 / 黑名单（每行一个域名）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = whitelistText,
                        onValueChange = { whitelistText = it },
                        label = { Text("白名单（强制放行）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = blacklistText,
                        onValueChange = { blacklistText = it },
                        label = { Text("黑名单（强制拦截）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    if (showAddSource) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSource = false },
            title = { Text("添加 Hosts 订阅源") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") })
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("规则直链 URL") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (url.startsWith("http")) {
                        sources = sources + HostsSource("custom_${System.currentTimeMillis()}", name.ifBlank { "自定义源" }, url.trim(), true, false)
                        SystemlessHostsEngine.saveSources(ctx, sources)
                        showAddSource = false
                    }
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddSource = false }) { Text("取消") } }
        )
    }
}

/* ========================= 2. Component Control (IFW + PM + Smart Tags + Dual-Pane) ========================= */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComponentControlScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isExpanded = LocalIsExpandedScreen.current
    val scope = rememberCoroutineScope()
    val allApps by vm.apps.collectAsState()

    var allowSystemUnlock by remember { mutableStateOf(false) }
    var searchApp by remember { mutableStateOf("") }
    var selectedApp by remember { mutableStateOf<ManagedApp?>(null) }
    var controlMode by remember { mutableStateOf(ComponentControlMode.IFW) }
    var selectedKind by remember { mutableStateOf<ComponentKind?>(null) }
    var onlySmartTagged by remember { mutableStateOf(false) }
    var compSearch by remember { mutableStateOf("") }
    var components by remember { mutableStateOf<List<AppComponentItem>>(emptyList()) }

    LaunchedEffect(Unit) { vm.loadApps(includeSystem = true) }

    fun reloadComponents(pkg: String) {
        scope.launch {
            val res = ComponentControlEngine.inspectComponents(ctx, pkg)
            if (res.ok) components = res.data.orEmpty()
            else vm.notify(res.message)
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
                val r = ComponentControlEngine.importRulesJson(ctx, text)
                vm.notify(r.message)
                selectedApp?.let { reloadComponents(it.packageName) }
            }
        }
    }

    @Composable
    fun AppListPane(modifier: Modifier) {
        Column(modifier = modifier) {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OmnixLiquidSearchBar(
                    value = searchApp,
                    onValueChange = { searchApp = it },
                    placeholder = "搜索要管理组件的应用…"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("解锁系统应用（谨慎操作）", style = MaterialTheme.typography.bodySmall)
                    OmnixLiquidToggle(checked = allowSystemUnlock, onCheckedChange = { allowSystemUnlock = it })
                }
            }
            val shown = allApps.filter { app ->
                (allowSystemUnlock || !app.isSystem) &&
                    (searchApp.isBlank() || app.label.contains(searchApp, true) || app.packageName.contains(searchApp, true))
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.packageName }) { app ->
                    OmnixTonalCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            selectedApp = app
                            reloadComponents(app.packageName)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconImage(app.packageName, size = 38.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (app.isSystem) OmnixStatusPill("系统", StatusTone.WARN)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ComponentDetailPane(app: ManagedApp, modifier: Modifier) {
        Column(modifier = modifier) {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComponentControlMode.entries.forEach { m ->
                        FilterChip(
                            selected = controlMode == m,
                            onClick = { controlMode = m },
                            label = { Text(m.label) }
                        )
                    }
                }
                Text(controlMode.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OmnixLiquidSearchBar(
                    value = compSearch,
                    onValueChange = { compSearch = it },
                    placeholder = "过滤组件类名（如 Ad / Push / Splash）…"
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = onlySmartTagged, onClick = { onlySmartTagged = !onlySmartTagged }, label = { Text("仅看疑似广告/推送/自启") })
                    FilterChip(selected = selectedKind == null, onClick = { selectedKind = null }, label = { Text("全部 (${components.size})") })
                    ComponentKind.entries.forEach { k ->
                        val cnt = components.count { it.kind == k }
                        FilterChip(selected = selectedKind == k, onClick = { selectedKind = k }, label = { Text("${k.label} ($cnt)") })
                    }
                }
            }
            val shownComps = components.filter { comp ->
                val tags = ComponentSmartTagger.detectTags(comp.className)
                (!onlySmartTagged || tags.isNotEmpty()) &&
                    (selectedKind == null || comp.kind == selectedKind) &&
                    (compSearch.isBlank() || comp.className.contains(compSearch, true))
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shownComps, key = { "${it.kind}:${it.className}" }) { comp ->
                    val tags = remember(comp.className) { ComponentSmartTagger.detectTags(comp.className) }
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(comp.simpleName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(comp.className, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    OmnixStatusPill(comp.kind.label, StatusTone.INFO)
                                    tags.forEach { t -> OmnixStatusPill(t.label, StatusTone.WARN) }
                                    if (comp.ifwBlocked) OmnixStatusPill("IFW 已拦截", StatusTone.WARN)
                                    if (!comp.pmEnabled) OmnixStatusPill("PM 已禁用", StatusTone.DANGER)
                                }
                            }
                            OmnixLiquidToggle(
                                checked = !comp.isBlocked,
                                onCheckedChange = { enable ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        val r = ComponentControlEngine.toggleComponent(ctx, comp, block = !enable, preferredMode = controlMode)
                                        vm.notify(r.message)
                                        reloadComponents(app.packageName)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        val currentApp = selectedApp
        ToolTopBar(
            title = if (!isExpanded && currentApp != null) currentApp.label else "组件级禁用 (IFW / PM)",
            onBack = { if (!isExpanded && currentApp != null) selectedApp = null else onBack() },
            actions = {
                IconButton(onClick = { importPicker.launch(arrayOf("application/json", "*/*")) }) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = "导入规则 JSON")
                }
                if (currentApp != null) {
                    IconButton(onClick = {
                        scope.launch {
                            val r = ComponentControlEngine.exportRules(ctx, currentApp.packageName)
                            vm.notify(r.message)
                            r.data?.let { shareFile(ctx, it, "application/json") }
                        }
                    }) { Icon(Icons.Outlined.Save, contentDescription = "导出规则") }
                    IconButton(onClick = {
                        scope.launch {
                            val r = ComponentControlEngine.restoreAllForPackage(ctx, currentApp.packageName)
                            vm.notify(r.message)
                            reloadComponents(currentApp.packageName)
                        }
                    }) { Icon(Icons.Outlined.Restore, contentDescription = "一键还原") }
                }
            }
        )

        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                AppListPane(Modifier.weight(0.42f).fillMaxHeight())
                if (currentApp != null) {
                    ComponentDetailPane(currentApp, Modifier.weight(0.58f).fillMaxHeight())
                } else {
                    Column(
                        modifier = Modifier.weight(0.58f).fillMaxHeight().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("在左侧选择一个应用即可实时管理其四大组件", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            if (currentApp == null) AppListPane(Modifier.fillMaxSize())
            else ComponentDetailPane(currentApp, Modifier.fillMaxSize())
        }
    }
}

/* ========================= 3. Device Spoof (Presets + Custom Saved Profiles + PIF Friendly) ========================= */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceSpoofScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val status by vm.spoofStatus.collectAsState()

    val editableProps = remember { mutableStateMapOf<String, String>() }
    var customPresets by remember { mutableStateOf(DeviceSpoofEngine.getCustomPresets(ctx)) }
    var persistentModule by remember { mutableStateOf(false) }
    var pifFriendly by remember { mutableStateOf(true) }
    var customKey by remember { mutableStateOf("") }
    var customVal by remember { mutableStateOf("") }
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshSpoof() }
    LaunchedEffect(status) {
        status?.currentProps?.forEach { (k, v) ->
            if (!editableProps.containsKey(k)) editableProps[k] = v
        }
        status?.let { persistentModule = it.persistentModuleInstalled }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "机型伪装 (Spoof)",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showSaveProfileDialog = true }) {
                    Icon(Icons.Outlined.Save, contentDescription = "保存当前为自定义方案")
                }
                IconButton(onClick = {
                    scope.launch {
                        busy = true
                        val r = DeviceSpoofEngine.restoreOriginal(ctx)
                        vm.notify(r.message)
                        editableProps.clear()
                        vm.refreshSpoof()
                        busy = false
                    }
                }) { Icon(Icons.Outlined.Restore, contentDescription = "一键还原原值") }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (status?.conflictingModules?.isNotEmpty() == true) {
                item {
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        OmnixStatusPill("检测到潜在属性冲突模块", StatusTone.WARN)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "本机已安装：${status?.conflictingModules?.joinToString(", ")}。建议保持下方「PIF 友好模式」开启，跳过 fingerprint 覆写以避免破坏完整性模块。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("按用途一键选机型预设", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    DeviceSpoofEngine.presets.groupBy { it.usageCategory }.forEach { (cat, list) ->
                        Text(cat, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            list.forEach { preset ->
                                FilterChip(
                                    selected = editableProps["ro.product.model"] == preset.props["ro.product.model"],
                                    onClick = {
                                        preset.props.forEach { (k, v) -> editableProps[k] = v }
                                        vm.notify("已填充【$cat】${preset.title}：${preset.subtitle}")
                                    },
                                    label = { Text(preset.title) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (customPresets.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("我保存的自定义方案", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        customPresets.forEach { cp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        cp.props.forEach { (k, v) -> editableProps[k] = v }
                                        vm.notify("已加载方案：${cp.title}")
                                    },
                                    label = { Text("${cp.title} (${cp.props.size}项)") }
                                )
                                IconButton(onClick = {
                                    DeviceSpoofEngine.deleteCustomPreset(ctx, cp.id)
                                    customPresets = DeviceSpoofEngine.getCustomPresets(ctx)
                                }) { Icon(Icons.Outlined.Delete, contentDescription = "删除方案") }
                            }
                        }
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PIF / TrickyStore 友好模式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("跳过 ro.build.fingerprint 与 description，防止和完整性模块打架", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OmnixLiquidToggle(checked = pifFriendly, onCheckedChange = { pifFriendly = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("生成持久化 Root 模块 (omnix_spoof)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("开启后重启自动保持；关闭则仅临时生效，重启自动恢复", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OmnixLiquidToggle(checked = persistentModule, onCheckedChange = { persistentModule = it })
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy, onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                busy = true
                                val r = DeviceSpoofEngine.applySpoof(ctx, editableProps.toMap(), persistentModule, pifFriendly)
                                vm.notify(r.message)
                                vm.refreshSpoof()
                                busy = false
                            }
                        }) { Text(if (busy) "写入并校验中…" else "写入并回读校验") }
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                val r = DeviceSpoofEngine.restoreOriginal(ctx)
                                vm.notify(r.message)
                                editableProps.clear()
                                vm.refreshSpoof()
                                busy = false
                            }
                        }) { Text("还原原值") }
                    }
                }
            }

            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("系统属性编辑器（首次写入前自动备份原值）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    val keys = (DeviceSpoofEngine.standardKeys + editableProps.keys).distinct()
                    keys.forEach { key ->
                        OutlinedTextField(
                            value = editableProps[key].orEmpty(),
                            onValueChange = { editableProps[key] = it },
                            label = { Text(key) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = customKey, onValueChange = { customKey = it }, label = { Text("自定义键") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = customVal, onValueChange = { customVal = it }, label = { Text("值") }, singleLine = true, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            if (customKey.isNotBlank()) {
                                editableProps[customKey.trim()] = customVal.trim()
                                customKey = ""
                                customVal = ""
                            }
                        }) { Icon(Icons.Outlined.Add, contentDescription = "添加属性") }
                    }
                }
            }
        }
    }

    if (showSaveProfileDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveProfileDialog = false },
            title = { Text("保存为自定义伪装方案") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("方案名称（如 吃鸡高帧率）") }) },
            confirmButton = {
                Button(onClick = {
                    DeviceSpoofEngine.saveCustomPreset(ctx, name, editableProps.toMap())
                    customPresets = DeviceSpoofEngine.getCustomPresets(ctx)
                    vm.notify("已保存自定义方案")
                    showSaveProfileDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showSaveProfileDialog = false }) { Text("取消") } }
        )
    }
}
