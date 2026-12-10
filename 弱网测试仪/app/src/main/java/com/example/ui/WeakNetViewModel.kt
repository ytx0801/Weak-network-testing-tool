package com.example.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.WeakNetRepository
import com.example.data.local.NetworkProfileEntity
import com.example.data.local.ProbeHistoryEntity
import com.example.data.local.WeakNetDatabase
import com.example.data.preferences.EnginePreferencesRepository
import com.example.data.preferences.EngineSettings
import com.example.data.probe.HttpTimingResult
import com.example.data.probe.NetworkProbeRunner
import com.example.data.probe.PingBatchResult
import com.example.data.probe.PingSample
import com.example.model.NetworkConditionConfig
import com.example.model.VpnTelemetryState
import com.example.vpn.WeakNetEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
)

data class ProbeUiState(
    val targetInput: String = "https://www.baidu.com",
    val isRunningPing: Boolean = false,
    val isRunningHttp: Boolean = false,
    val livePingSamples: List<PingSample> = emptyList(),
    val pingResult: PingBatchResult? = null,
    val httpResult: HttpTimingResult? = null,
    val statusNote: String? = null,
)

class WeakNetViewModel(application: Application) : AndroidViewModel(application) {
    private val database = WeakNetDatabase.getInstance(application)
    private val preferences = EnginePreferencesRepository(application)
    private val repository = WeakNetRepository(database.weakNetDao(), preferences)
    private val probeRunner = NetworkProbeRunner()

    val profiles: StateFlow<List<NetworkProfileEntity>> = repository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val probeHistory: StateFlow<List<ProbeHistoryEntity>> = repository.probeHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val engineSettings: StateFlow<EngineSettings> = repository.engineSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EngineSettings())

    val activeConfig: StateFlow<NetworkConditionConfig> = WeakNetEngine.config
    val telemetry: StateFlow<VpnTelemetryState> = WeakNetEngine.telemetry

    private val _isCustomModified = MutableStateFlow(false)
    val isCustomModified: StateFlow<Boolean> = _isCustomModified.asStateFlow()

    private val _probeState = MutableStateFlow(ProbeUiState())
    val probeState: StateFlow<ProbeUiState> = _probeState.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureBuiltInPresetsSeeded()
            val settings = repository.engineSettings.first()
            val list = repository.profiles.first { it.isNotEmpty() }
            val matched = list.find { it.id == settings.selectedProfileId } ?: list.first()
            if (!WeakNetEngine.telemetry.value.isRunning) {
                WeakNetEngine.updateConfig(
                    matched.toConditionConfig(
                        mtu = settings.mtu,
                        blockIpv6 = settings.blockIpv6,
                        allowedPackages = settings.allowedPackages,
                    )
                )
            }
        }
        viewModelScope.launch {
            combine(
                repository.engineSettings,
                WeakNetEngine.config,
            ) { settings, current ->
                current.copy(
                    mtu = settings.mtu,
                    blockIpv6 = settings.blockIpv6,
                    allowedPackages = settings.allowedPackages,
                )
            }.collect { synced ->
                if (synced != WeakNetEngine.config.value) {
                    WeakNetEngine.updateConfig(synced)
                }
            }
        }
        loadLauncherApps()
    }

    fun selectPreset(profile: NetworkProfileEntity) {
        viewModelScope.launch {
            repository.updateSelectedProfileId(profile.id)
            val settings = engineSettings.value
            WeakNetEngine.updateConfig(
                profile.toConditionConfig(
                    mtu = settings.mtu,
                    blockIpv6 = settings.blockIpv6,
                    allowedPackages = settings.allowedPackages,
                )
            )
            _isCustomModified.value = false
        }
    }

    fun updateLiveCondition(transform: (NetworkConditionConfig) -> NetworkConditionConfig) {
        val current = WeakNetEngine.config.value
        val updated = transform(current)
        val displayName = if (updated.profileName.endsWith(" (已调整)")) {
            updated.profileName
        } else if (updated.profileId != 0L) {
            "${updated.profileName} (已调整)"
        } else {
            updated.profileName
        }
        WeakNetEngine.updateConfig(updated.copy(profileName = displayName))
        _isCustomModified.value = true
    }

    fun resetLiveParameters() {
        val currentId = engineSettings.value.selectedProfileId
        val matched = profiles.value.find { it.id == currentId }
        if (matched != null) {
            selectPreset(matched)
        } else {
            WeakNetEngine.updateConfig(
                NetworkConditionConfig(
                    mtu = engineSettings.value.mtu,
                    blockIpv6 = engineSettings.value.blockIpv6,
                    allowedPackages = engineSettings.value.allowedPackages,
                )
            )
            _isCustomModified.value = false
        }
    }

    fun saveCurrentAsPreset(name: String, description: String, category: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val cfg = WeakNetEngine.config.value
        viewModelScope.launch {
            val entity = NetworkProfileEntity(
                name = trimmed,
                description = description.ifBlank { "自定义弱网参数场景" },
                category = category.ifBlank { "自定义" },
                isBuiltIn = false,
                uplinkDelayMs = cfg.uplinkDelayMs,
                downlinkDelayMs = cfg.downlinkDelayMs,
                jitterMs = cfg.jitterMs,
                uplinkLossPercent = cfg.uplinkLossPercent,
                downlinkLossPercent = cfg.downlinkLossPercent,
                uplinkBandwidthKbps = cfg.uplinkBandwidthKbps,
                downlinkBandwidthKbps = cfg.downlinkBandwidthKbps,
                burstLossEnabled = cfg.burstLossEnabled,
                dnsDelayMs = cfg.dnsDelayMs,
            )
            val newId = repository.saveCustomProfile(entity)
            repository.updateSelectedProfileId(newId)
            WeakNetEngine.updateConfig(cfg.copy(profileId = newId, profileName = trimmed))
            _isCustomModified.value = false
            _snackbarMessage.value = "已保存预设「$trimmed」"
        }
    }

    fun createOrUpdateCustomProfile(profile: NetworkProfileEntity) {
        viewModelScope.launch {
            if (profile.id == 0L) {
                val id = repository.saveCustomProfile(profile)
                _snackbarMessage.value = "已创建预设「${profile.name}」"
                if (WeakNetEngine.config.value.profileId == 0L) {
                    repository.updateSelectedProfileId(id)
                }
            } else {
                repository.updateCustomProfile(profile)
                if (WeakNetEngine.config.value.profileId == profile.id) {
                    val s = engineSettings.value
                    WeakNetEngine.updateConfig(profile.toConditionConfig(s.mtu, s.blockIpv6, s.allowedPackages))
                    _isCustomModified.value = false
                }
                _snackbarMessage.value = "已更新预设「${profile.name}」"
            }
        }
    }

    fun duplicateProfileAsCustom(source: NetworkProfileEntity) {
        viewModelScope.launch {
            val copy = source.copy(
                id = 0L,
                name = "${source.name} 副本",
                category = "自定义",
                isBuiltIn = false,
                createdAtMillis = System.currentTimeMillis(),
            )
            repository.saveCustomProfile(copy)
            _snackbarMessage.value = "已复制为自定义预设"
        }
    }

    fun deleteCustomProfile(profile: NetworkProfileEntity) {
        if (profile.isBuiltIn) return
        viewModelScope.launch {
            repository.deleteCustomProfile(profile.id)
            if (WeakNetEngine.config.value.profileId == profile.id) {
                profiles.value.firstOrNull()?.let { selectPreset(it) }
            }
            _snackbarMessage.value = "已删除预设「${profile.name}」"
        }
    }

    fun updateProbeTarget(target: String) {
        _probeState.update { it.copy(targetInput = target) }
    }

    fun runPingProbe() {
        if (_probeState.value.isRunningPing) return
        val target = _probeState.value.targetInput.ifBlank { "1.1.1.1" }
        _probeState.update {
            it.copy(
                isRunningPing = true,
                livePingSamples = emptyList(),
                pingResult = null,
                statusNote = "正在执行 10 次 TCP 往返探针...",
            )
        }
        viewModelScope.launch {
            val result = probeRunner.runTcpPingBatch(target, rounds = 10) { sample ->
                _probeState.update { state ->
                    state.copy(livePingSamples = state.livePingSamples + sample)
                }
            }
            _probeState.update {
                it.copy(
                    isRunningPing = false,
                    pingResult = result,
                    statusNote = "探针完成：平均 ${result.avgRttMs}ms，丢包 ${result.lossPercent.toInt()}%",
                )
            }
            repository.saveProbeHistory(
                ProbeHistoryEntity(
                    targetHost = "${result.host}:${result.port}",
                    profileName = WeakNetEngine.config.value.profileName,
                    probeType = "TCP PING",
                    avgRttMs = result.avgRttMs,
                    minRttMs = result.minRttMs,
                    maxRttMs = result.maxRttMs,
                    lossPercent = result.lossPercent,
                    httpStatusCode = null,
                    totalDurationMs = result.avgRttMs.toLong(),
                    bytesTransferred = 0L,
                )
            )
        }
    }

    fun runHttpProbe() {
        if (_probeState.value.isRunningHttp) return
        val target = _probeState.value.targetInput.ifBlank { "https://www.baidu.com" }
        _probeState.update {
            it.copy(
                isRunningHttp = true,
                httpResult = null,
                statusNote = "正在测算 DNS / TCP / TLS / TTFB 耗时...",
            )
        }
        viewModelScope.launch {
            val result = probeRunner.runHttpTimingTest(target)
            _probeState.update {
                it.copy(
                    isRunningHttp = false,
                    httpResult = result,
                    statusNote = if (result.error == null) {
                        "HTTP ${result.statusCode} · 总耗时 ${result.totalMs}ms"
                    } else {
                        "请求异常：${result.error}"
                    },
                )
            }
            repository.saveProbeHistory(
                ProbeHistoryEntity(
                    targetHost = result.url,
                    profileName = WeakNetEngine.config.value.profileName,
                    probeType = "HTTP",
                    avgRttMs = result.tcpConnectMs.toInt(),
                    minRttMs = result.dnsMs.toInt(),
                    maxRttMs = result.ttfbMs.toInt(),
                    lossPercent = if (result.error != null) 100f else 0f,
                    httpStatusCode = result.statusCode,
                    totalDurationMs = result.totalMs,
                    bytesTransferred = result.bytesRead,
                )
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearProbeHistory()
            _snackbarMessage.value = "已清空诊断记录"
        }
    }

    fun updateMtu(mtu: Int) {
        viewModelScope.launch { repository.updateMtu(mtu) }
    }

    fun updateBlockIpv6(block: Boolean) {
        viewModelScope.launch { repository.updateBlockIpv6(block) }
    }

    fun togglePackageAllowed(packageName: String) {
        val current = engineSettings.value.allowedPackages.toMutableList()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        viewModelScope.launch { repository.updateAllowedPackages(current) }
    }

    fun clearAllowedPackages() {
        viewModelScope.launch { repository.updateAllowedPackages(emptyList()) }
    }

    fun resetEngineSettings() {
        viewModelScope.launch {
            repository.resetEngineSettings()
            _snackbarMessage.value = "已恢复引擎默认设置"
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    private fun loadLauncherApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = getApplication<Application>().packageManager
                val selfPkg = getApplication<Application>().packageName
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .mapNotNull { resolveInfo ->
                        val pkg = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == selfPkg) return@mapNotNull null
                        val label = resolveInfo.loadLabel(pm)?.toString() ?: pkg
                        InstalledAppItem(pkg, label)
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }
            _installedApps.value = apps
        }
    }
}
