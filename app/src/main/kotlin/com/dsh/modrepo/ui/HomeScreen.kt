package com.dsh.modrepo.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.omnix.core.designsystem.LocalGlassTier
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixHeroCard
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.SystemUpdateBlocker
import com.dsh.omnix.core.engines.SystemUpdaterStatus
import com.dsh.omnix.core.system.PrivilegeMode
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    vm: OmnixViewModel,
    contentPadding: PaddingValues,
    onNavigate: (String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val env by vm.env.collectAsState()
    val isExpanded = LocalIsExpandedScreen.current
    val glassTier = LocalGlassTier.current

    var otaStatus by remember { mutableStateOf<SystemUpdaterStatus?>(null) }
    LaunchedEffect(env.rom.romName) {
        otaStatus = SystemUpdateBlocker.inspect(ctx)
    }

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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Omnix",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "多机型 Android Root & Shizuku 系统工作台 · v3.0",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { vm.refreshEnvironment(force = true) }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新环境")
                }
            }
        }

        // Content-safe Hero Environment Card (never recurses parent LayerBackdrop!)
        item {
            OmnixHeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = env.hardware?.let { "${it.brand} ${it.model}" } ?: "正在检测设备…",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${env.rom.romName} · Android ${env.hardware?.androidVersion ?: "-"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val tone = when (env.privilege.mode) {
                            PrivilegeMode.ROOT -> StatusTone.OK
                            PrivilegeMode.SHIZUKU -> StatusTone.INFO
                            PrivilegeMode.NONE -> StatusTone.WARN
                        }
                        OmnixStatusPill(text = env.privilege.mode.label, tone = tone)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OmnixStatusPill(
                            text = env.root.label,
                            tone = if (env.privilege.rootGranted) StatusTone.OK else StatusTone.INFO
                        )
                        OmnixStatusPill(
                            text = if (env.rom.isAbDevice) "A/B (${env.rom.slotSuffix.trim('_').uppercase()})" else "单槽",
                            tone = StatusTone.INFO
                        )
                        OmnixStatusPill(text = glassTier.label, tone = StatusTone.INFO)
                    }

                    if (env.privilege.mode == PrivilegeMode.NONE) {
                        FilledTonalButton(
                            onClick = { vm.requestShizuku() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("未检测到 Root — 点击连接 Shizuku 通道")
                        }
                    }
                }
            }
        }

        // One-tap System Update Blocker (prevents accidental OTA losing Root)
        otaStatus?.takeIf { it.packages.isNotEmpty() }?.let { ota ->
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("一键冻结系统更新（防掉 Root）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${ota.vendorLabel} · ${ota.packages.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Switch(
                            checked = ota.allFrozen,
                            onCheckedChange = { freeze ->
                                scope.launch {
                                    val r = SystemUpdateBlocker.setSystemUpdateFrozen(ctx, freeze)
                                    vm.notify(r.message)
                                    otaStatus = SystemUpdateBlocker.inspect(ctx)
                                }
                            }
                        )
                    }
                }
            }
        }

        // Telemetry strip
        item {
            val batt = env.battery
            val hw = env.hardware
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BatterySummaryCard(batt, Modifier.weight(1f)) { onNavigate("tool/diagnostics") }
                HardwareSummaryCard(hw, Modifier.weight(1f)) { onNavigate("tool/diagnostics") }
            }
        }

        // Quick Actions
        item {
            Text(
                text = "常用直达",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            val quickItems = listOf(
                Triple("玩机资源库", Icons.Outlined.Apps, "tool/catalog"),
                Triple("Payload 在线提取", Icons.Outlined.Security, "tool/partitions"),
                Triple("应用冻结", Icons.Outlined.Extension, "tool/freeze"),
                Triple("机型伪装", Icons.Outlined.Smartphone, "tool/spoof"),
                Triple("Systemless Hosts", Icons.Outlined.Dns, "tool/hosts"),
                Triple("组件禁用", Icons.Outlined.Tune, "tool/components"),
                Triple("高级重启", Icons.Outlined.PowerSettingsNew, "tool/reboot"),
                Triple("实时日志", Icons.Outlined.BugReport, "tool/logcat")
            )
            val cols = if (isExpanded) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                quickItems.chunked(cols).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { (title, icon, route) ->
                            QuickActionTile(
                                title = title,
                                icon = icon,
                                onClick = { onNavigate(route) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(cols - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        // Device Adaptation Quirks
        item {
            OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "本机多机型适配策略",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                env.quirks.forEach { q ->
                    Text(
                        text = "• $q",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BatterySummaryCard(
    batt: com.dsh.omnix.core.system.BatteryHealthInfo?,
    modifier: Modifier,
    onClick: () -> Unit
) {
    OmnixTonalCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text("电池健康 (只读)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (batt != null) "${batt.level}% · ${batt.temperatureC}°C" else "读取中…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = buildString {
                if (batt?.healthPercent != null) append("健康 ${batt.healthPercent}% ")
                if (batt?.cycleCount != null) append("· ${batt.cycleCount}次循环")
                if (isEmpty()) append(batt?.status ?: "")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun HardwareSummaryCard(
    hw: com.dsh.omnix.core.system.HardwareProfile?,
    modifier: Modifier,
    onClick: () -> Unit
) {
    OmnixTonalCard(modifier = modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Memory, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text("硬件与存储", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = hw?.totalRamGb ?: "读取中…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = hw?.storageSummary ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OmnixTonalCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
