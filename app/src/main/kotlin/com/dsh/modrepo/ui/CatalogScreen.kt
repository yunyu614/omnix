package com.dsh.modrepo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.AppGovernanceEngine
import com.dsh.omnix.core.engines.CatalogCategory
import com.dsh.omnix.core.engines.CatalogEntry
import com.dsh.omnix.core.engines.EssentialCatalogEngine
import com.dsh.omnix.core.engines.InstalledModulesEngine
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EssentialCatalogScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var itemsList by remember { mutableStateOf<List<CatalogEntry>>(emptyList()) }
    var selectedCat by remember { mutableStateOf<CatalogCategory?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }

    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    fun reload() {
        scope.launch {
            itemsList = EssentialCatalogEngine.loadWithInstalledStatus(ctx)
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("玩机资源库（管理器 / LSPosed / 必备）", onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = selectedCat == null, onClick = { selectedCat = null }, label = { Text("全部") })
                CatalogCategory.entries.forEach { cat ->
                    FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat.label) })
                }
            }
        }
        val shown = itemsList.filter { selectedCat == null || it.category == selectedCat }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(shown, key = { it.id }) { item ->
                val isBusy = busyId == item.id
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (item.installedVersion.isNotBlank()) {
                                    OmnixStatusPill("已装 ${item.installedVersion}", StatusTone.OK)
                                } else {
                                    OmnixStatusPill(if (item.isModuleZip) "模块 ZIP" else "应用 APK", StatusTone.INFO)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("官方源：${item.githubRepo}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = busyId == null, onClick = {
                            scope.launch {
                                busyId = item.id
                                vm.notify("正在从 GitHub 拉取 ${item.name} 最新版…")
                                val dl = EssentialCatalogEngine.downloadLatestAsset(ctx, item)
                                busyId = null
                                if (!dl.ok || dl.data == null) {
                                    vm.notify(dl.message)
                                    return@launch
                                }
                                val file = dl.data!!
                                if (item.isModuleZip) {
                                    termTitle = "刷入 · ${item.name}"
                                    termOutput = "已下载：${file.name}\n开始刷入…\n"
                                    termRunning = true
                                    termSuccess = null
                                    val sb = StringBuilder(termOutput)
                                    val r = InstalledModulesEngine.flashModuleZip(ctx, file.absolutePath) { line ->
                                        sb.appendLine(line)
                                        termOutput = sb.toString()
                                    }
                                    termRunning = false
                                    termSuccess = r.ok
                                    vm.notify(r.message)
                                    reload()
                                } else {
                                    val inst = AppGovernanceEngine.installPackageFile(ctx, file)
                                    vm.notify(inst.message)
                                    reload()
                                }
                            }
                        }) {
                            Text(
                                when {
                                    isBusy -> "拉取中…"
                                    item.isModuleZip -> "一键下载并刷入"
                                    else -> "一键下载并安装"
                                }
                            )
                        }
                        if (item.packageName.isNotEmpty() && item.installedVersion.isNotBlank()) {
                            OutlinedButton(onClick = {
                                val launch = ctx.packageManager.getLaunchIntentForPackage(item.packageName)
                                if (launch != null) ctx.startActivity(launch)
                                else vm.notify("无法打开 ${item.name}")
                            }) { Text("打开") }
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
