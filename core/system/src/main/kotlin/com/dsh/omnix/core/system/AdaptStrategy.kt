package com.dsh.omnix.core.system

import android.content.Context
import android.os.Build

enum class FreezeChannel(val id: String, val label: String) {
    AUTO("auto", "自动适配"),
    PM("pm", "pm 直连"),
    CMD("cmd", "cmd package"),
    SELINUX_WINDOW("window", "SELinux 安全窗口"),
    TOOL("tool", "第三方冻结工具")
}

enum class AppStateAction(val label: String) {
    ENABLE("启用"),
    DISABLE("冻结 (disable-user)"),
    SUSPEND("暂停 (suspend)"),
    HIDE("隐藏 (hide)")
}

object AdaptStrategy {

    private const val PREF = "omnix_adapt"
    private const val KEY_FREEZE_OVERRIDE = "freeze_channel_override"

    fun getFreezeOverride(context: Context): FreezeChannel {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_FREEZE_OVERRIDE, FreezeChannel.AUTO.id)
        return FreezeChannel.entries.firstOrNull { it.id == raw } ?: FreezeChannel.AUTO
    }

    fun setFreezeOverride(context: Context, channel: FreezeChannel) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY_FREEZE_OVERRIDE, channel.id).apply()
    }

    fun resolveFreezeChannels(
        context: Context,
        rom: RomInfo,
        privilegeMode: PrivilegeMode
    ): List<FreezeChannel> {
        val override = getFreezeOverride(context)
        if (override != FreezeChannel.AUTO) {
            return listOf(override)
        }
        if (privilegeMode == PrivilegeMode.SHIZUKU) {
            return listOf(FreezeChannel.PM, FreezeChannel.CMD)
        }
        if (rom.vendor == RomVendor.HUAWEI) {
            return listOf(FreezeChannel.TOOL)
        }
        if (!rom.pmBlocked) {
            return listOf(FreezeChannel.PM, FreezeChannel.CMD, FreezeChannel.SELINUX_WINDOW)
        }
        return when (rom.vendor) {
            RomVendor.XIAOMI, RomVendor.OPPO, RomVendor.VIVO, RomVendor.HONOR ->
                listOf(FreezeChannel.SELINUX_WINDOW, FreezeChannel.CMD)
            else -> listOf(FreezeChannel.CMD, FreezeChannel.SELINUX_WINDOW)
        }
    }

    /**
     * Builds a single-command shell snippet for one or more packages so that SELinux window
     * is opened only ONCE per batch and verified before/after with getenforce.
     */
    fun buildAppActionScript(
        channel: FreezeChannel,
        packages: List<String>,
        action: AppStateAction
    ): String? {
        if (packages.isEmpty() || channel == FreezeChannel.TOOL) return null

        val innerCommands = packages.joinToString("; ") { pkg ->
            val qPkg = ShellExecutor.quote(pkg)
            when (action) {
                AppStateAction.ENABLE -> when (channel) {
                    FreezeChannel.CMD ->
                        "cmd package set-enabled-setting $qPkg default --user 0 2>&1; pm unsuspend --user 0 $qPkg 2>/dev/null; pm unhide --user 0 $qPkg 2>/dev/null"
                    else ->
                        "pm enable --user 0 $qPkg 2>&1; pm unsuspend --user 0 $qPkg 2>/dev/null; pm unhide --user 0 $qPkg 2>/dev/null"
                }
                AppStateAction.DISABLE -> when (channel) {
                    FreezeChannel.CMD ->
                        "cmd package set-enabled-setting $qPkg disabled-user --user 0 2>&1"
                    else ->
                        "pm disable-user --user 0 $qPkg 2>&1"
                }
                AppStateAction.SUSPEND ->
                    "pm suspend --user 0 $qPkg 2>&1"
                AppStateAction.HIDE ->
                    "pm hide --user 0 $qPkg 2>&1"
            }
        }

        return if (channel == FreezeChannel.SELINUX_WINDOW) {
            "ORIG=\$(getenforce 2>/dev/null); " +
                "setenforce 0 2>/dev/null; " +
                "$innerCommands; " +
                "RC=\$?; " +
                "if [ \"\$ORIG\" = \"Enforcing\" ]; then setenforce 1 2>/dev/null; fi; " +
                "AFTER=\$(getenforce 2>/dev/null); " +
                "echo \"__SELINUX_STATE__:\$ORIG->\$AFTER\"; " +
                "exit \$RC"
        } else {
            innerCommands
        }
    }

    fun buildComponentToggleScript(
        channel: FreezeChannel,
        componentName: String,
        enable: Boolean
    ): String {
        val qComp = ShellExecutor.quote(componentName)
        val cmd = if (enable) {
            "pm enable --user 0 $qComp 2>&1"
        } else {
            "pm disable --user 0 $qComp 2>&1"
        }
        return if (channel == FreezeChannel.SELINUX_WINDOW) {
            "ORIG=\$(getenforce 2>/dev/null); setenforce 0 2>/dev/null; " +
                "$cmd; RC=\$?; " +
                "if [ \"\$ORIG\" = \"Enforcing\" ]; then setenforce 1 2>/dev/null; fi; " +
                "exit \$RC"
        } else {
            cmd
        }
    }

    fun installModuleCmd(root: RootInfo, quotedZip: String): String? = when (root.kind) {
        RootKind.MAGISK -> root.magiskPath.takeIf { it.isNotEmpty() }?.let { "$it --install-module $quotedZip" }
        RootKind.KSU -> root.ksudPath.takeIf { it.isNotEmpty() }?.let { "$it module install $quotedZip" }
        RootKind.APATCH -> root.apdPath.takeIf { it.isNotEmpty() }?.let { "$it module install $quotedZip" }
        RootKind.NONE -> null
    }

    fun uninstallModuleCmd(root: RootInfo, quotedId: String): String? = when (root.kind) {
        RootKind.KSU -> root.ksudPath.takeIf { it.isNotEmpty() }?.let { "$it module uninstall $quotedId 2>&1" }
        RootKind.MAGISK -> root.magiskPath.takeIf { it.isNotEmpty() }?.let { "$it --remove-modules -n $quotedId 2>&1" }
        RootKind.APATCH -> root.apdPath.takeIf { it.isNotEmpty() }?.let { "$it module uninstall $quotedId 2>&1" }
        RootKind.NONE -> null
    }

    fun quirks(rom: RomInfo, root: RootInfo, priv: PrivilegeMode): List<String> = buildList {
        when (rom.vendor) {
            RomVendor.XIAOMI -> add("HyperOS / MIUI：pm 在 Root 域受 SELinux 限制，冻结与组件控制自动切换 SELinux 安全窗口")
            RomVendor.OPPO -> add("ColorOS / 一加 / realme：package 服务拦截直连，自动降级至安全窗口或 cmd")
            RomVendor.VIVO -> add("OriginOS / iQOO：package 服务拦截直连，自动降级至安全窗口")
            RomVendor.HONOR -> add("MagicOS：package 服务拦截直连，自动降级至安全窗口")
            RomVendor.HUAWEI -> add("EMUI / HarmonyOS：系统限制 package 服务，建议使用 Shizuku 或第三方冻结工具")
            RomVendor.SAMSUNG -> add("One UI：所有 pm 命令自动附带 --user 0 参数")
            else -> add("${rom.romName}：标准 AOSP 接口直连可用")
        }
        if (rom.isAbDevice) {
            add("A/B 无缝更新设备（当前槽位 ${rom.slotSuffix.replace("_", "").uppercase()}）")
        } else {
            add("单槽设备（非 A/B 分区布局）")
        }
        if (rom.isDynamicPartitions) add("动态分区（Super）布局，系统分区只读挂载")
        if (!rom.blockByNameDir.startsWith("/dev/block/by-name")) {
            add("非标准分区节点目录：${rom.blockByNameDir}")
        }
        when (priv) {
            PrivilegeMode.ROOT -> add("当前通道：Root 满血（${root.label}）")
            PrivilegeMode.SHIZUKU -> add("当前通道：Shizuku（支持应用冻结、组件禁用、AppOps、DEX 优化、APK 安装）")
            PrivilegeMode.NONE -> add("当前通道：基础模式（支持模块仓库、APK 纯导出、硬件与电池观测）")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            add("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})：支持完整 AGSL 液态玻璃渲染")
        } else if (Build.VERSION.SDK_INT >= 31) {
            add("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})：自动切换硬件毛玻璃渲染")
        } else {
            add("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})：自动切换纯净高效实色渲染")
        }
    }
}
