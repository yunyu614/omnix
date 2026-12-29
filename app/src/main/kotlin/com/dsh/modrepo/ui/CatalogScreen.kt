package com.dsh.modrepo.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.omnix.core.designsystem.OmnixIconBadge
import com.dsh.omnix.core.designsystem.OmnixLiquidButton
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
    val cs = MaterialTheme.colorScheme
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

    fun openExternalUrl(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            vm.notify("无法打开链接：$url")
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar("同源生态与玩机资源库", onBack)
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCat == null,
                    onClick = { selectedCat = null },
                    label = { Text("全部") }
                )
                CatalogCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCat == cat,
                        onClick = { selectedCat = cat },
                        label = { Text(cat.label) }
                    )
                }
            }
        }

        val shown = itemsList.filter { selectedCat == null || it.category == selectedCat }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shown, key = { it.id }) { item ->
                val isBusy = busyId == item.id
                val (badgeIcon, badgeTint) = when (item.category) {
                    CatalogCategory.AUTHOR_ECOSYSTEM -> Icons.Outlined.AutoAwesome to cs.primary
                    CatalogCategory.ROOT_MANAGER -> Icons.Outlined.Security to Color(0xFF0D9488)
                    CatalogCategory.FRAMEWORK_MODULE -> Icons.Outlined.Extension to Color(0xFF7C3AED)
                    CatalogCategory.TOOL_APP -> Icons.Outlined.Build to Color(0xFFD97706)
                }

                OmnixTonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        OmnixIconBadge(icon = badgeIcon, tint = badgeTint, size = 42.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                when {
                                    item.installedVersion.isNotBlank() ->
                                        OmnixStatusPill("已装 ${item.installedVersion}", StatusTone.OK)
                                    item.webUrl.isNotBlank() ->
                                        OmnixStatusPill("在线工作台", StatusTone.OK)
                                    item.isModuleZip ->
                                        OmnixStatusPill("模块 ZIP", StatusTone.INFO)
                                    else ->
                                        OmnixStatusPill("应用 APK", StatusTone.INFO)
                                }
                            }
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "GitHub · ${item.githubRepo}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary.copy(alpha = 0.85f)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (item.webUrl.isNotBlank()) {
                            OmnixLiquidButton(
                                onClick = { openExternalUrl(item.webUrl) },
                                accent = true
                            ) {
                                Icon(
                                    Icons.Outlined.Public,
                                    contentDescription = null,
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "打开在线工作台",
                                    color = cs.onPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OmnixLiquidButton(
                                onClick = { openExternalUrl("https://github.com/${item.githubRepo}") },
                                accent = false
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = cs.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "仓库",
                                    color = cs.onSurface,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        } else {
                            OmnixLiquidButton(
                                enabled = busyId == null,
                                accent = true,
                                onClick = {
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
                                }
                            ) {
                                Icon(
                                    Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        isBusy -> "拉取中…"
                                        item.isModuleZip -> "下载并刷入"
                                        else -> "下载并安装"
                                    },
                                    color = cs.onPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (item.packageName.isNotEmpty() && item.installedVersion.isNotBlank()) {
                                OmnixLiquidButton(
                                    onClick = {
                                        val launch = ctx.packageManager.getLaunchIntentForPackage(item.packageName)
                                        if (launch != null) ctx.startActivity(launch)
                                        else vm.notify("无法打开 ${item.name}")
                                    },
                                    accent = false
                                ) {
                                    Text(
                                        text = "打开应用",
                                        color = cs.onSurface,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            } else {
                                OmnixLiquidButton(
                                    onClick = { openExternalUrl("https://github.com/${item.githubRepo}") },
                                    accent = false
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = cs.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "主页",
                                        color = cs.onSurface,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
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
}
