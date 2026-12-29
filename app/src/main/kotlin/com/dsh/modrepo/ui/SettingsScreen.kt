package com.dsh.modrepo.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.omnix.core.designsystem.GlassRenderTier
import com.dsh.omnix.core.designsystem.NavBarStyle
import com.dsh.omnix.core.designsystem.OmnixPalette
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.ThemeMode
import com.dsh.omnix.core.system.AdaptStrategy
import com.dsh.omnix.core.system.FreezeChannel
import com.dsh.omnix.core.system.PrivilegeMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: OmnixViewModel,
    contentPadding: PaddingValues,
    onNavigate: (String) -> Unit
) {
    val ctx = LocalContext.current
    val cfg by vm.appearance.collectAsState()
    val env by vm.env.collectAsState()
    var freezeOverride by remember { mutableStateOf(AdaptStrategy.getFreezeOverride(ctx)) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("设置", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        // Glass Render Tier (3-tier hardware adaptation)
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("液态玻璃与渲染挡位（多机型性能适配）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                GlassRenderTier.entries.forEach { tier ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.updateAppearance { it.copy(glassTier = tier) } }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = cfg.glassTier == tier, onClick = { vm.updateAppearance { it.copy(glassTier = tier) } })
                        Column {
                            Text(tier.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(tier.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Adaptive Navigation Bar Style
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("竖屏底栏样式（平板/横屏自动切侧边轨）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                NavBarStyle.entries.forEach { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.updateAppearance { it.copy(navBarStyle = style) } }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = cfg.navBarStyle == style, onClick = { vm.updateAppearance { it.copy(navBarStyle = style) } })
                        Column {
                            Text(style.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(style.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Theme Mode, Dynamic Color, 8 Palettes + Launcher Icon
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("色彩与桌面图标", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = cfg.themeMode == mode,
                            onClick = { vm.updateAppearance { it.copy(themeMode = mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Material You 动态取色", style = MaterialTheme.typography.bodyMedium)
                            Text("跟随系统壁纸生成配色", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = cfg.dynamicColor,
                            onCheckedChange = { en -> vm.updateAppearance { it.copy(dynamicColor = en) } }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("主题色板（同步切换桌面图标）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OmnixPalette.entries.forEach { p ->
                        val selected = cfg.palette == p
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { vm.switchAppIcon(p) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.seed)
                                    .then(
                                        if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                                        else Modifier
                                    )
                            )
                            Text(p.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Privilege & Freeze Channel Overrides
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("权限与冻结通道偏好", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Text("权限通道（当前：${env.privilege.mode.label}）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilterChip(
                        selected = env.privilege.preferredChannel == null,
                        onClick = { vm.refreshEnvironment(force = true, preferredPrivilege = null) },
                        label = { Text("自动") }
                    )
                    FilterChip(
                        selected = env.privilege.preferredChannel == PrivilegeMode.SHIZUKU,
                        onClick = { vm.refreshEnvironment(force = true, preferredPrivilege = PrivilegeMode.SHIZUKU) },
                        label = { Text("优先 Shizuku") }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("应用冻结通道覆盖", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    listOf(FreezeChannel.AUTO, FreezeChannel.PM, FreezeChannel.CMD, FreezeChannel.SELINUX_WINDOW).forEach { ch ->
                        FilterChip(
                            selected = freezeOverride == ch,
                            onClick = {
                                freezeOverride = ch
                                AdaptStrategy.setFreezeOverride(ctx, ch)
                                vm.notify("已将冻结通道设为：${ch.label}")
                            },
                            label = { Text(ch.label) }
                        )
                    }
                }
            }
        }

        // Omnix Config Backup / Restore
        item {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        }
                        val r = com.dsh.omnix.core.engines.ConfigBackupEngine.importConfig(ctx, text)
                        vm.notify(r.message)
                    }
                }
            }
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("Omnix 配置备份与还原", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "一键导出或导入自定义仓库源、冻结场景分组、Hosts 订阅与黑白名单、自定义伪装方案。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(onClick = {
                        scope.launch {
                            val r = com.dsh.omnix.core.engines.ConfigBackupEngine.exportConfig(ctx)
                            vm.notify(r.message)
                            r.data?.let { com.dsh.modrepo.ui.components.shareFile(ctx, it, "application/json") }
                        }
                    }) { Text("导出配置 JSON") }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        importLauncher.launch(arrayOf("application/json", "*/*"))
                    }) { Text("导入配置 (SAF)") }
                }
            }
        }

        // Diagnostics & Audit shortcuts
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth(), onClick = { onNavigate("tool/audit") }) {
                Text("查看操作审计日志", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("所有冻结、伪装、Hosts、组件拦截与分区操作记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text("关于 Omnix v3.0.0", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "原生 Kotlin + Jetpack Compose + AndroidLiquidGlass 重构版。\n面向多机型 Android Root & Shizuku 用户的统一系统工作台。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
