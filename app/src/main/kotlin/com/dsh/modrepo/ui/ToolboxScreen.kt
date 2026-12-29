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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WifiPassword
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixIconBadge
import com.dsh.omnix.core.designsystem.OmnixLiquidSearchBar
import com.dsh.omnix.core.designsystem.OmnixSectionHeader
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone

data class ToolEntry(
    val group: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val icon: ImageVector,
    val tint: Color,
    val route: String
)

private val allTools = listOf(
    // 同源生态与资源
    ToolEntry("同源生态与资源", "同源生态与玩机资源库", "FreezerX / AutoPurge / LC Store / HyperKit / AdBlock & GKD / LSPosed", "全模式", Icons.Outlined.AutoAwesome, Color(0xFF2563EB), "tool/catalog"),
    // 应用治理
    ToolEntry("应用治理", "应用冻结与状态控制", "冻结 / 暂停 / 隐藏，多通道自动适配与批量单窗口", "Root / Shizuku", Icons.Outlined.AcUnit, Color(0xFF0284C7), "tool/freeze"),
    ToolEntry("应用治理", "组件级禁用 (IFW / PM)", "Activity / Service / Receiver / Provider 双引擎拦截与还原", "Root / Shizuku", Icons.Outlined.Tune, Color(0xFFD97706), "tool/components"),
    ToolEntry("应用治理", "AppOps 深度权限", "管控后台运行、剪贴板、唤醒锁与自启权限", "Root / Shizuku", Icons.Outlined.Shield, Color(0xFF0D9488), "tool/appops"),
    ToolEntry("应用治理", "纯 APK 导出与增强安装", "仅导出纯 .apk / .apks（不碰数据）+ 降级/分包安装", "全模式", Icons.Outlined.Archive, Color(0xFF4F46E5), "tool/apk"),
    // 刷机与分区
    ToolEntry("刷机与分区", "分区、字库与 Payload", "在线 URL / 本地 Payload 提取、Magic 头校验刷写、EFS 备份", "Root", Icons.Outlined.Security, Color(0xFF059669), "tool/partitions"),
    ToolEntry("刷机与分区", "高级重启与保 Root 指南", "Recovery / Bootloader / Fastbootd / 安全模式 + 3 步防砖", "Root", Icons.Outlined.PowerSettingsNew, Color(0xFFDC2626), "tool/reboot"),
    ToolEntry("刷机与分区", "开机脚本管理", "管理 post-fs-data.d / service.d 自启脚本、权限开关与试运行", "Root", Icons.Outlined.Tune, Color(0xFF0D9488), "tool/bootscripts"),
    // 系统与网络
    ToolEntry("系统与网络", "Systemless Hosts", "跨后端挂载模块、规则订阅、黑白名单与即时暂停", "Root", Icons.Outlined.Dns, Color(0xFF16A34A), "tool/hosts"),
    ToolEntry("系统与网络", "机型伪装 (Spoof)", "场景预设库、原值备份回读校验、PIF 冲突检测与持久化", "Root", Icons.Outlined.Smartphone, Color(0xFF7C3AED), "tool/spoof"),
    ToolEntry("系统与网络", "DEX2OAT 编译优化", "全机型原生 cmd package compile 提速", "Root / Shizuku", Icons.Outlined.Memory, Color(0xFF0284C7), "tool/dexopt"),
    ToolEntry("系统与网络", "Wi-Fi 密码查看", "跨 Android 8–16 自动读取已保存 Wi-Fi 凭据", "Root", Icons.Outlined.WifiPassword, Color(0xFF2563EB), "tool/wifi"),
    // 诊断与观测
    ToolEntry("诊断与观测", "环境体检与硬件电池", "Root / Zygisk / SELinux 透明体检 + 纯只读电池健康", "全模式", Icons.AutoMirrored.Outlined.FactCheck, Color(0xFF0D9488), "tool/diagnostics"),
    ToolEntry("诊断与观测", "实时日志工作台", "Logcat / dmesg / SELinux avc: denied / 崩溃日志", "Root / Shizuku", Icons.Outlined.BugReport, Color(0xFF4F46E5), "tool/logcat"),
    ToolEntry("诊断与观测", "安全残留清理", "仅清理 tmp / tombstones / ANR / dropbox 安全目录", "Root", Icons.Outlined.CleaningServices, Color(0xFFD97706), "tool/cleaner"),
    ToolEntry("诊断与观测", "操作审计记录", "查看历史关键系统操作时间线与执行状态", "全模式", Icons.Outlined.History, Color(0xFF64748B), "tool/audit")
)

@Composable
fun ToolboxScreen(
    contentPadding: PaddingValues,
    onNavigate: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val isExpanded = LocalIsExpandedScreen.current

    val filtered = remember(query) {
        if (query.isBlank()) allTools
        else allTools.filter {
            it.title.contains(query, true) || it.subtitle.contains(query, true) || it.group.contains(query, true)
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.group } }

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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "工具箱",
                        style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.4).sp),
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "共 ${allTools.size} 项原生系统治理与诊断工具",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OmnixLiquidSearchBar(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索工具：Hosts、组件、伪装、DEX、分区…"
                )
            }
        }

        grouped.forEach { (groupName, entries) ->
            item {
                OmnixSectionHeader(
                    title = groupName,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (isExpanded) {
                items(entries.chunked(2).size) { rowIdx ->
                    val pair = entries.chunked(2)[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { tool ->
                            ToolRowCard(tool, onClick = { onNavigate(tool.route) }, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            } else {
                items(entries.size) { idx ->
                    val tool = entries[idx]
                    ToolRowCard(tool, onClick = { onNavigate(tool.route) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ToolRowCard(
    tool: ToolEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OmnixTonalCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OmnixIconBadge(icon = tool.icon, tint = tool.tint, size = 42.dp)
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
                        text = tool.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    OmnixStatusPill(text = tool.badge, tone = StatusTone.INFO)
                }
                Text(
                    text = tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
