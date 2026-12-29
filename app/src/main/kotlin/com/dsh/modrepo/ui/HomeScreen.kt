package com.dsh.modrepo.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.omnix.core.designsystem.LocalAmbientBackdrop
import com.dsh.omnix.core.designsystem.LocalGlassTier
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixGlassSurface
import com.dsh.omnix.core.designsystem.OmnixHeroCard
import com.dsh.omnix.core.designsystem.OmnixIconBadge
import com.dsh.omnix.core.designsystem.OmnixLiquidButton
import com.dsh.omnix.core.designsystem.OmnixLiquidToggle
import com.dsh.omnix.core.designsystem.OmnixSectionHeader
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.SystemUpdateBlocker
import com.dsh.omnix.core.engines.SystemUpdaterStatus
import com.dsh.omnix.core.system.PrivilegeMode
import com.kyant.shapes.Capsule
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
    val cs = MaterialTheme.colorScheme

    var otaStatus by remember { mutableStateOf<SystemUpdaterStatus?>(null) }
    LaunchedEffect(env.rom.romName) {
        otaStatus = SystemUpdateBlocker.inspect(ctx)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 14.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Modern Editorial Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Omnix",
                            style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.5).sp),
                            fontWeight = FontWeight.ExtraBold
                        )
                        OmnixStatusPill(text = "v3.0", tone = StatusTone.INFO)
                    }
                    Text(
                        text = "多机型 Android Root & Shizuku 液态玻璃工作台",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }

                OmnixGlassSurface(
                    modifier = Modifier
                        .size(42.dp)
                        .clickable { vm.refreshEnvironment(force = true) },
                    backdrop = LocalAmbientBackdrop.current,
                    shape = Capsule(),
                    tintColor = cs.surface,
                    blurRadius = 14.dp,
                    refractionHeight = 7.dp,
                    refractionAmount = 14.dp
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "刷新环境",
                        tint = cs.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .align(Alignment.Center)
                    )
                }
            }
        }

        // Signature Liquid Glass Hero Device Card
        item {
            OmnixHeroCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = env.hardware?.let { "${it.brand} ${it.model}" } ?: "正在检测设备…",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${env.rom.romName} · Android ${env.hardware?.androidVersion ?: "-"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant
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
                        OmnixLiquidButton(
                            onClick = { vm.requestShizuku() },
                            modifier = Modifier.fillMaxWidth(),
                            accent = true
                        ) {
                            Text(
                                text = "未检测到 Root — 连接 Shizuku 通道",
                                color = cs.onPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Author Ecosystem Spotlight Banner (FreezerX / AutoPurge-Pro / LC Store / HyperKit / AdBlock-Hub / GKD-Hub)
        item {
            OmnixTonalCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onNavigate("tool/catalog") },
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OmnixIconBadge(
                        icon = Icons.Outlined.AutoAwesome,
                        tint = cs.primary,
                        size = 44.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "同源生态 · 自研全家桶",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            OmnixStatusPill(text = "6 款直达", tone = StatusTone.OK)
                        }
                        Text(
                            text = "FreezerX 墓碑 · AutoPurge-Pro · LC Store · HyperKit · AdBlock / GKD",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant
                    )
                }
            }
        }

        // One-tap System Update Blocker (prevents accidental OTA losing Root)
        otaStatus?.takeIf { it.packages.isNotEmpty() }?.let { ota ->
            item {
                OmnixTonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            OmnixIconBadge(
                                icon = Icons.Outlined.SystemUpdate,
                                tint = Color(0xFFD97706),
                                size = 40.dp
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "一键冻结系统更新",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "防误触 OTA 掉 Root · ${ota.vendorLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        OmnixLiquidToggle(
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

        // Bento Telemetry Strip
        item {
            val batt = env.battery
            val hw = env.hardware
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BatterySummaryCard(batt, Modifier.weight(1f)) { onNavigate("tool/diagnostics") }
                HardwareSummaryCard(hw, Modifier.weight(1f)) { onNavigate("tool/diagnostics") }
            }
        }

        // Quick Actions Bento Grid
        item {
            OmnixSectionHeader(title = "常用直达", subtitle = "高频玩机功能一键进入")
            Spacer(modifier = Modifier.height(8.dp))
            val quickItems = listOf(
                QuickTileSpec("同源资源库", Icons.Outlined.Apps, Color(0xFF2563EB), "tool/catalog"),
                QuickTileSpec("Payload 提取", Icons.Outlined.Security, Color(0xFF0D9488), "tool/partitions"),
                QuickTileSpec("应用冻结", Icons.Outlined.AcUnit, Color(0xFF0284C7), "tool/freeze"),
                QuickTileSpec("机型伪装", Icons.Outlined.Smartphone, Color(0xFF7C3AED), "tool/spoof"),
                QuickTileSpec("Hosts 屏蔽", Icons.Outlined.Dns, Color(0xFF16A34A), "tool/hosts"),
                QuickTileSpec("组件禁用", Icons.Outlined.Tune, Color(0xFFD97706), "tool/components"),
                QuickTileSpec("高级重启", Icons.Outlined.PowerSettingsNew, Color(0xFFDC2626), "tool/reboot"),
                QuickTileSpec("实时日志", Icons.Outlined.BugReport, Color(0xFF4F46E5), "tool/logcat")
            )
            val cols = if (isExpanded) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                quickItems.chunked(cols).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { spec ->
                            QuickActionTile(
                                spec = spec,
                                onClick = { onNavigate(spec.route) },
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
            OmnixSectionHeader(title = "本机多机型适配策略")
            Spacer(modifier = Modifier.height(6.dp))
            OmnixTonalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    env.quirks.forEach { q ->
                        Text(
                            text = "• $q",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private data class QuickTileSpec(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val route: String
)

@Composable
private fun BatterySummaryCard(
    batt: com.dsh.omnix.core.system.BatteryHealthInfo?,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    OmnixTonalCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(15.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OmnixIconBadge(
                icon = Icons.Outlined.BatteryChargingFull,
                tint = Color(0xFF16A34A),
                size = 32.dp
            )
            Text(
                text = "电池状态",
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (batt != null) "${batt.level}% · ${batt.temperatureC}°C" else "读取中…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = buildString {
                if (batt?.healthPercent != null) append("健康 ${batt.healthPercent}% ")
                if (batt?.cycleCount != null) append("· ${batt.cycleCount}次循环")
                if (isEmpty()) append(batt?.status ?: "纯只读观测")
            },
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HardwareSummaryCard(
    hw: com.dsh.omnix.core.system.HardwareProfile?,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    OmnixTonalCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(15.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OmnixIconBadge(
                icon = Icons.Outlined.Memory,
                tint = Color(0xFF2563EB),
                size = 32.dp
            )
            Text(
                text = "内存与存储",
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = hw?.totalRamGb ?: "读取中…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = hw?.storageSummary?.ifBlank { "查看硬件详情" } ?: "查看硬件详情",
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickActionTile(
    spec: QuickTileSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OmnixTonalCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OmnixIconBadge(
                icon = spec.icon,
                tint = spec.tint,
                size = 36.dp
            )
            Text(
                text = spec.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
