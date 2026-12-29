package com.dsh.modrepo.ui

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dsh.omnix.core.designsystem.AppearanceStore
import com.dsh.omnix.core.designsystem.OmnixAppearanceConfig
import com.dsh.omnix.core.designsystem.OmnixPalette
import com.dsh.omnix.core.engines.AppGovernanceEngine
import com.dsh.omnix.core.engines.BootScriptEngine
import com.dsh.omnix.core.engines.BootScriptItem
import com.dsh.omnix.core.engines.DeviceSpoofEngine
import com.dsh.omnix.core.engines.InstalledModule
import com.dsh.omnix.core.engines.InstalledModulesEngine
import com.dsh.omnix.core.engines.ManagedApp
import com.dsh.omnix.core.engines.ModuleRepoEngine
import com.dsh.omnix.core.engines.RepoModule
import com.dsh.omnix.core.engines.SpoofStatus
import com.dsh.omnix.core.engines.SystemlessHostsEngine
import com.dsh.omnix.core.engines.HostsStatus
import com.dsh.omnix.core.system.AdaptStrategy
import com.dsh.omnix.core.system.BatteryHealthInfo
import com.dsh.omnix.core.system.HardwareProfile
import com.dsh.omnix.core.system.IntegrityCheckItem
import com.dsh.omnix.core.system.PrivilegeManager
import com.dsh.omnix.core.system.PrivilegeMode
import com.dsh.omnix.core.system.PrivilegeState
import com.dsh.omnix.core.system.RomDetector
import com.dsh.omnix.core.system.RomInfo
import com.dsh.omnix.core.system.RootDetector
import com.dsh.omnix.core.system.RootInfo
import com.dsh.omnix.core.system.SystemDiagnostics
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class EnvDashboardState(
    val loading: Boolean = true,
    val privilege: PrivilegeState = PrivilegeState(),
    val root: RootInfo = RootInfo(),
    val rom: RomInfo = RomInfo(),
    val hardware: HardwareProfile? = null,
    val battery: BatteryHealthInfo? = null,
    val quirks: List<String> = emptyList(),
    val integrityItems: List<IntegrityCheckItem> = emptyList()
)

class OmnixViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx get() = getApplication<Application>()

    private val _appearance = MutableStateFlow(AppearanceStore.load(ctx))
    val appearance: StateFlow<OmnixAppearanceConfig> = _appearance.asStateFlow()

    private val _env = MutableStateFlow(EnvDashboardState())
    val env: StateFlow<EnvDashboardState> = _env.asStateFlow()

    private val _installedModules = MutableStateFlow<List<InstalledModule>>(emptyList())
    val installedModules: StateFlow<List<InstalledModule>> = _installedModules.asStateFlow()

    private val _repoModules = MutableStateFlow<List<RepoModule>>(emptyList())
    val repoModules: StateFlow<List<RepoModule>> = _repoModules.asStateFlow()

    private val _repoLoading = MutableStateFlow(false)
    val repoLoading: StateFlow<Boolean> = _repoLoading.asStateFlow()

    private val _repoSources = MutableStateFlow(ModuleRepoEngine.getAllSources(application))
    val repoSources: StateFlow<List<com.dsh.omnix.core.engines.RepoSource>> = _repoSources.asStateFlow()

    private val _bootScripts = MutableStateFlow<List<BootScriptItem>>(emptyList())
    val bootScripts: StateFlow<List<BootScriptItem>> = _bootScripts.asStateFlow()

    private val _apps = MutableStateFlow<List<ManagedApp>>(emptyList())
    val apps: StateFlow<List<ManagedApp>> = _apps.asStateFlow()

    private val _hostsStatus = MutableStateFlow<HostsStatus?>(null)
    val hostsStatus: StateFlow<HostsStatus?> = _hostsStatus.asStateFlow()

    private val _spoofStatus = MutableStateFlow<SpoofStatus?>(null)
    val spoofStatus: StateFlow<SpoofStatus?> = _spoofStatus.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar = _snackbar.asSharedFlow()

    init {
        refreshEnvironment(force = false)
        // Hydrate repo cache immediately so repository screen opens instantaneously
        val cached = ModuleRepoEngine.loadCachedModules(application)
        if (cached.isNotEmpty()) _repoModules.value = cached
    }

    fun notify(msg: String) {
        _snackbar.tryEmit(msg)
    }

    fun updateAppearance(transform: (OmnixAppearanceConfig) -> OmnixAppearanceConfig) {
        val next = transform(_appearance.value)
        _appearance.value = next
        AppearanceStore.save(ctx, next)
    }

    fun switchAppIcon(palette: OmnixPalette) {
        val pm = ctx.packageManager
        val pkg = ctx.packageName
        OmnixPalette.entries.forEach { p ->
            val state = if (p == palette) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, "$pkg${p.iconAlias}"),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
        updateAppearance { it.copy(palette = palette) }
        notify("已切换主题与桌面图标：${palette.label}")
    }

    fun refreshEnvironment(force: Boolean = false, preferredPrivilege: PrivilegeMode? = null) {
        viewModelScope.launch {
            _env.value = _env.value.copy(loading = true)
            val priv = PrivilegeManager.refresh(ctx, preferredPrivilege ?: _env.value.privilege.preferredChannel)
            val root = RootDetector.detect(ctx, force)
            val rom = RomDetector.detect(ctx, force)
            val hw = SystemDiagnostics.readHardwareProfile(ctx)
            val batt = SystemDiagnostics.readBatteryHealth(ctx)
            val integrity = SystemDiagnostics.runIntegrityCheck(ctx, rom, root)
            val quirks = AdaptStrategy.quirks(rom, root, priv.mode)
            _env.value = EnvDashboardState(
                loading = false,
                privilege = priv,
                root = root,
                rom = rom,
                hardware = hw,
                battery = batt,
                quirks = quirks,
                integrityItems = integrity
            )
        }
    }

    fun requestShizuku() {
        val ok = PrivilegeManager.requestShizukuPermission()
        if (!ok) {
            notify("未检测到正在运行的 Shizuku 服务，请先启动 Shizuku")
        } else {
            notify("已请求 Shizuku 授权，授权后点击刷新")
        }
    }

    fun loadInstalledModules() {
        viewModelScope.launch {
            val res = InstalledModulesEngine.listModules(ctx)
            if (res.ok) _installedModules.value = res.data.orEmpty()
            else notify(res.message)
        }
    }

    fun refreshRepoSources() {
        _repoSources.value = ModuleRepoEngine.getAllSources(ctx)
    }

    fun toggleRepoSource(sourceId: String, enabled: Boolean) {
        ModuleRepoEngine.setSourceEnabled(ctx, sourceId, enabled)
        refreshRepoSources()
    }

    fun removeCustomRepoSource(sourceId: String) {
        ModuleRepoEngine.removeCustomSource(ctx, sourceId)
        refreshRepoSources()
    }

    fun loadRepoModules(silent: Boolean = false) {
        viewModelScope.launch {
            _repoLoading.value = true
            refreshRepoSources()
            val res = ModuleRepoEngine.fetchModules(ctx)
            _repoLoading.value = false
            if (res.ok && res.data != null) {
                _repoModules.value = res.data!!.modules
                if (!silent) notify(res.message)
            } else {
                notify(res.message)
            }
        }
    }

    fun loadBootScripts() {
        viewModelScope.launch {
            val res = BootScriptEngine.listScripts()
            if (res.ok) _bootScripts.value = res.data.orEmpty()
            else notify(res.message)
        }
    }

    fun loadApps(includeSystem: Boolean = true) {
        viewModelScope.launch {
            _apps.value = AppGovernanceEngine.listInstalledApps(ctx, includeSystem)
        }
    }

    fun refreshHosts() {
        viewModelScope.launch {
            _hostsStatus.value = SystemlessHostsEngine.inspectStatus(ctx)
        }
    }

    fun refreshSpoof() {
        viewModelScope.launch {
            _spoofStatus.value = DeviceSpoofEngine.inspectStatus(ctx)
        }
    }
}
