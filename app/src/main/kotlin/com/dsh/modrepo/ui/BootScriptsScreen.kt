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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dsh.modrepo.ui.components.TerminalOutputSheet
import com.dsh.omnix.core.designsystem.OmnixIconBadge
import com.dsh.omnix.core.designsystem.OmnixLiquidToggle
import com.dsh.omnix.core.designsystem.OmnixStatusPill
import com.dsh.omnix.core.designsystem.OmnixTonalCard
import com.dsh.omnix.core.designsystem.StatusTone
import com.dsh.omnix.core.engines.BootScriptEngine
import kotlinx.coroutines.launch

@Composable
fun BootScriptsScreen(vm: OmnixViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val scripts by vm.bootScripts.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var termTitle by remember { mutableStateOf<String?>(null) }
    var termOutput by remember { mutableStateOf("") }
    var termRunning by remember { mutableStateOf(false) }
    var termSuccess by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) { vm.loadBootScripts() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        ToolTopBar(
            title = "开机脚本管理",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = "新建开机脚本")
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OmnixIconBadge(icon = Icons.Outlined.Terminal, tint = cs.primary, size = 40.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("post-fs-data.d & service.d", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "管理 /data/adb/ 下的 Root 开机自启脚本，开关控制可执行权限（chmod +x/-x）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (scripts.isEmpty()) {
                item {
                    OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "暂无开机脚本，点击右上角 + 可快速创建。",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            items(scripts, key = { it.fullPath }) { item ->
                OmnixTonalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OmnixStatusPill(text = item.stage, tone = StatusTone.INFO)
                                OmnixStatusPill(
                                    text = if (item.executable) "已启用" else "已禁用",
                                    tone = if (item.executable) StatusTone.OK else StatusTone.WARN
                                )
                            }
                        }
                        OmnixLiquidToggle(
                            checked = item.executable,
                            onCheckedChange = { en ->
                                scope.launch {
                                    val res = BootScriptEngine.toggleExecutable(ctx, item, en)
                                    vm.notify(res.message)
                                    vm.loadBootScripts()
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            scope.launch {
                                termTitle = "试运行 · ${item.name}"
                                termOutput = ""
                                termRunning = true
                                termSuccess = null
                                val res = BootScriptEngine.testRun(ctx, item)
                                termOutput = res.data ?: res.detail
                                termRunning = false
                                termSuccess = res.ok
                            }
                        }) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text("试运行")
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val res = BootScriptEngine.deleteScript(ctx, item)
                                vm.notify(res.message)
                                vm.loadBootScripts()
                            }
                        }) {
                            Icon(Icons.Outlined.Delete, contentDescription = null)
                            Spacer(Modifier.padding(2.dp))
                            Text("删除")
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

    if (showAddDialog) {
        var stage by remember { mutableStateOf("service.d") }
        var fileName by remember { mutableStateOf("custom.sh") }
        var content by remember { mutableStateOf("#!/system/bin/sh\n# 在此编写开机脚本\n") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("新建开机脚本") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = stage == "service.d", onClick = { stage = "service.d" }, label = { Text("service.d") })
                        FilterChip(selected = stage == "post-fs-data.d", onClick = { stage = "post-fs-data.d" }, label = { Text("post-fs-data.d") })
                    }
                    OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("文件名") })
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("脚本内容") }, minLines = 4)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = BootScriptEngine.saveScript(ctx, stage, fileName, content, true)
                        vm.notify(res.message)
                        showAddDialog = false
                        vm.loadBootScripts()
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("取消") } }
        )
    }
}
