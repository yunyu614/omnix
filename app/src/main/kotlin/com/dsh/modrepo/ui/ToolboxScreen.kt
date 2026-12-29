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
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WifiPassword
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.omnix.core.designsystem.LocalIsExpandedScreen
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone

data class ToolEntry(
    val group: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val icon: ImageVector,
    val route: String
)

private val allTools = listOf(
    // 玩机资源与基础
    ToolEntry("玩机资源与基础", "玩机资源库（管理器 / LSPosed）", "官方直链一键下载安装 Root 管理器、LSPosed、Zygisk、Shizuku", "全模式", Icons.Outlined.Archive, "tool/catalog"),
    // 应用治理
    ToolEntry("应用治理", "应用冻结与状态控制", "冻结 / 暂停 / 隐藏，多通道自动适配与批量单窗口", "Root / Shizuku", Icons.Outlined.AcUnit, "tool/freeze"),
    ToolEntry("应用治理", "组件级禁用 (IFW / PM)", "Activity/Service/Receiver/Provider 双引擎拦截与还原", "Root / Shizuku", Icons.Outlined.Tune, "tool/components"),
    ToolEntry("应用治理", "AppOps 深度权限", "管控后台运行、剪贴板、唤醒锁与自启权限", "Root / Shizuku", Icons.Outlined.Shield, "tool/appops"),
    ToolEntry("应用治理", "纯 APK 导出与增强安装", "仅导出纯 .apk / .apks（不碰数据）+ 降级/分包安装", "全模式", Icons.Outlined.Archive, "tool/apk"),
    // 刷机与分区
    ToolEntry("刷机与分区", "分区、字库与 Payload", "本地 Payload 提取、Magic 头校验刷写、EFS/NVRAM 备份", "Root", Icons.Outlined.Security, "tool/partitions"),
    ToolEntry("刷机与分区", "高级重启与救砖指南", "Recovery / Bootloader / Fastbootd / 安全模式 + 防砖指引", "Root", Icons.Outlined.PowerSettingsNew, "tool/reboot"),
    // 系统与网络
    ToolEntry("系统与网络", "Systemless Hosts", "自动部署跨后端挂载模块、规则订阅、黑白名单与即时暂停", "Root", Icons.Outlined.Dns, "tool/hosts"),
    ToolEntry("系统与网络", "机型伪装 (Spoof)", "预设库、原值备份回读校验、PIF 冲突检测与持久化模块", "Root", Icons.Outlined.Smartphone, "tool/spoof"),
    ToolEntry("系统与网络", "DEX2OAT 编译优化", "全机型原生 cmd package compile 提速", "Root / Shizuku", Icons.Outlined.Memory, "tool/dexopt"),
    ToolEntry("系统与网络", "Wi-Fi 密码查看", "跨 Android 8–16 自动读取已保存 Wi-Fi 凭据", "Root", Icons.Outlined.WifiPassword, "tool/wifi"),
    // 诊断与观测
    ToolEntry("诊断与观测", "环境体检与硬件电池", "Root/Zygisk/SELinux 透明体检 + 纯只读电池健康", "全模式", Icons.AutoMirrored.Outlined.FactCheck, "tool/diagnostics"),
    ToolEntry("诊断与观测", "实时日志工作台", "Logcat / dmesg / SELinux avc: denied / 崩溃日志", "Root / Shizuku", Icons.Outlined.BugReport, "tool/logcat"),
    ToolEntry("诊断与观测", "安全残留清理", "仅清理 tmp / tombstones / ANR / dropbox 安全目录", "Root", Icons.Outlined.CleaningServices, "tool/cleaner"),
    ToolEntry("诊断与观测", "操作审计记录", "查看历史关键系统操作时间线与执行状态", "全模式", Icons.Outlined.History, "tool/audit")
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
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("工具箱", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索工具：Hosts、组件、伪装、DEX、分区…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        grouped.forEach { (groupName, entries) ->
            item {
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (isExpanded) {
                items(entries.chunked(2).size) { rowIdx ->
                    val pair = entries.chunked(2)[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
    OmnixTonalCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(tool.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    OmnixStatusPill(text = tool.badge, tone = StatusTone.INFO)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
