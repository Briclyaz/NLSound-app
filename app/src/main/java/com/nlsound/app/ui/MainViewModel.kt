package com.nlsound.app.ui

import android.app.Application
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.app.service.IntegrityNotificationHelper
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.app.ui.theme.AppUiStyle
import com.nlsound.app.ui.theme.RefreshRateMode
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AudioCapabilityExtractor
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.audio.ProfileSerializer
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.root.AcdbDiscoveryResult
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.IntegrityReport
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.PublicBackupStatus
import com.nlsound.core.root.RepairCulpritStrategy
import com.nlsound.core.root.RootBackend
import com.nlsound.core.root.RootStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class SplashStage(val progress: Float) {
    CHECKING_ROOT(0.16f),
    CONNECTING_SERVICE(0.36f),
    SCANNING_HARDWARE(0.62f),
    PROBING_DOLBY(0.82f),
    LOADING_CONFIG(0.94f),
    READY(1.0f),
}

sealed interface UiMessage {
    data class Res(@param:StringRes val resId: Int, val args: List<Any> = emptyList()) : UiMessage
    data class Raw(val text: String) : UiMessage
}

data class PendingBackupConfirmation(
    val plan: PatchPlan,
    val trigger: TransactionTrigger,
    val summary: String,
    val hotRestartAudio: Boolean,
    val isApplying: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val currentFile: String = "",
    val errorText: String? = null,
)

data class AppUiState(
    val isInitializing: Boolean = true,
    val splashStage: SplashStage = SplashStage.CHECKING_ROOT,
    val isScanningHardware: Boolean = false,
    val isApplying: Boolean = false,
    val isBuildingPlan: Boolean = false,
    val isRefreshingDiagnostics: Boolean = false,
    val isCheckingRemoteAcdb: Boolean = false,
    val liveDiagnosticsPolling: Boolean = false,
    val rootStatus: RootStatus = RootStatus(),
    val hardware: DeviceHardwareProfile = DeviceHardwareProfile(),
    val activeConfig: TweakConfig = TweakConfig(),
    val draftConfig: TweakConfig = TweakConfig(),
    val pendingPlan: PatchPlan? = null,
    val showPlanReviewSheet: Boolean = false,
    val pendingBackupConfirmation: PendingBackupConfirmation? = null,
    val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    val history: List<AuditTransactionDetail> = emptyList(),
    val publicBackupStatus: PublicBackupStatus = PublicBackupStatus(),
    val integrityReport: IntegrityReport = IntegrityReport(),
    val isCheckingIntegrity: Boolean = false,
    val isRepairingIntegrity: Boolean = false,
    val showIntegritySheet: Boolean = false,
    val integrityNotificationsEnabled: Boolean = true,
    val uiStyle: AppUiStyle = AppUiStyle.MATERIAL_EXPRESSIVE,
    val miuixUseMonet: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val themePreset: AppThemePreset = AppThemePreset.MIDNIGHT_CORAL,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.MAX_HIGH,
    val hapticsEnabled: Boolean = true,
    val expertMode: Boolean = false,
    val languageTag: String = "",
    val lastSupportPackFile: File? = null,
) {
    val pendingSystemChangeCount: Int
        get() = draftConfig.diffCountFrom(activeConfig)

    val isRootBlocked: Boolean
        get() = !isInitializing && !rootStatus.isRootGranted && !rootStatus.isDemoMode
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NLSoundApplication
    private val container = app.container
    private val prefs = app.getSharedPreferences("nlsound_v2_prefs", Context.MODE_PRIVATE)

    private var backend: RootBackend = container.createRealBackend()
    private var pollingJob: Job? = null
    private var livePipelineJob: Job? = null
    private var playbackCallbackDebounceJob: Job? = null
    private var planDebounceJob: Job? = null
    private var cachedPrePatchedAcdbName: String? = null
    private var cachedPrePatchedAcdb: Map<String, ByteArray> = emptyMap()
    private val stockBytesCache = ConcurrentHashMap<String, ByteArray>()
    private val missingStockPaths = ConcurrentHashMap.newKeySet<String>()
    private var isAppForeground: Boolean = true
    private var isPipelineVisible: Boolean = true
    private var liveRefreshInFlight: Boolean = false
    private var lastIntegrityCheckAtMs: Long = 0L

    private val audioManager: AudioManager? =
        app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            triggerDebouncedLivePipelineRefresh()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            triggerDebouncedLivePipelineRefresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            triggerDebouncedLivePipelineRefresh()
        }
    }

    private val _uiState = MutableStateFlow(loadInitialPreferences())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    val dax: DaxTuneStateHolder = DaxTuneStateHolder(
        context = app,
        scope = viewModelScope,
        initialBackend = backend,
        onBanner = { msg -> _messages.tryEmit(UiMessage.Raw(msg)) },
        onModuleMutated = { refreshManifestAfterDolbyMutation() },
    ).apply {
        setExpertMode(_uiState.value.expertMode)
    }

    init {
        viewModelScope.launch {
            container.auditDao.observeAll().collect { entities ->
                val details = entities.map(AuditMapper::toDetail)
                _uiState.update { it.copy(history = details) }
            }
        }
        runCatching {
            audioManager?.registerAudioPlaybackCallback(playbackCallback, mainHandler)
            audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        }
        bootstrapEnvironment()
    }

    private fun loadInitialPreferences(): AppUiState {
        val theme = runCatching {
            AppThemeMode.valueOf(prefs.getString("theme_mode", AppThemeMode.DARK.name)!!)
        }.getOrDefault(AppThemeMode.DARK)
        val savedStyle = prefs.getString("ui_style", null)
        val savedPreset = prefs.getString("theme_preset", null)
        val uiStyle = when {
            savedStyle != null -> runCatching { AppUiStyle.valueOf(savedStyle) }.getOrDefault(AppUiStyle.MATERIAL_EXPRESSIVE)
            savedPreset == "MIUIX_HYPEROS" -> AppUiStyle.MIUIX
            else -> AppUiStyle.MATERIAL_EXPRESSIVE
        }
        val miuixUseMonet = prefs.getBoolean("miuix_use_monet", false)
        val preset = if (savedPreset != null && savedPreset != "MIUIX_HYPEROS") {
            runCatching { AppThemePreset.valueOf(savedPreset) }.getOrDefault(AppThemePreset.MIDNIGHT_CORAL)
        } else if (prefs.getBoolean("use_dynamic_color", false)) {
            AppThemePreset.DYNAMIC_MONET
        } else {
            AppThemePreset.MIDNIGHT_CORAL
        }
        val rr = runCatching {
            RefreshRateMode.valueOf(prefs.getString("refresh_rate", RefreshRateMode.MAX_HIGH.name)!!)
        }.getOrDefault(RefreshRateMode.MAX_HIGH)
        return AppUiState(
            uiStyle = uiStyle,
            miuixUseMonet = miuixUseMonet,
            themeMode = theme,
            themePreset = preset,
            refreshRateMode = rr,
            hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
            expertMode = prefs.getBoolean("expert_mode", false),
            integrityNotificationsEnabled = prefs.getBoolean(IntegrityNotificationHelper.PREF_NOTIFICATIONS_ENABLED, true),
            languageTag = prefs.getString("language_tag", "").orEmpty(),
        )
    }

    private fun clearStockFileCache() {
        stockBytesCache.clear()
        missingStockPaths.clear()
    }

    private suspend fun readCachedStockBytes(path: String): ByteArray? {
        stockBytesCache[path]?.let { return it }
        if (path in missingStockPaths) return null
        val bytes = withContext(Dispatchers.IO) {
            container.baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false)
        }
        if (bytes != null) {
            stockBytesCache[path] = bytes
        } else {
            missingStockPaths.add(path)
        }
        return bytes
    }

    fun bootstrapEnvironment() {
        viewModelScope.launch {
            clearStockFileCache()
            _uiState.update { it.copy(isInitializing = true, splashStage = SplashStage.CHECKING_ROOT) }
            backend.release()
            backend = container.createRealBackend()
            val status = backend.detectRootStatus()
            if (!status.isRootGranted) {
                _uiState.update {
                    it.copy(
                        rootStatus = status,
                        splashStage = SplashStage.READY,
                        isInitializing = false,
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(rootStatus = status, splashStage = SplashStage.CONNECTING_SERVICE) }
            dax.attachBackend(backend)

            _uiState.update { it.copy(splashStage = SplashStage.SCANNING_HARDWARE, isScanningHardware = true) }
            val hw = backend.scanHardwareProfile(remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName)

            _uiState.update { it.copy(hardware = hw, splashStage = SplashStage.PROBING_DOLBY) }
            val (activeCfg, backupStatus) = coroutineScope {
                val daxJob = async { dax.refreshAllAndAwait() }
                val activeJob = async(Dispatchers.IO) {
                    container.transactionExecutor.loadActiveConfig(backend)
                        .sanitizedForHardware(hw, _uiState.value.expertMode)
                }
                val backupJob = async(Dispatchers.IO) {
                    container.publicBackupManager.inspectStatus(backend)
                }
                daxJob.await()
                _uiState.update { it.copy(splashStage = SplashStage.LOADING_CONFIG) }
                activeJob.await() to backupJob.await()
            }
            val rules = withContext(Dispatchers.Default) {
                AudioCapabilityExtractor.synthesizeDynamicAlsaRules(activeCfg, hw)
            }
            val diag = backend.collectDiagnostics(rules, activeCfg)

            _uiState.update {
                it.copy(
                    isScanningHardware = false,
                    isRefreshingDiagnostics = false,
                    rootStatus = status,
                    hardware = hw,
                    activeConfig = activeCfg,
                    draftConfig = activeCfg,
                    publicBackupStatus = backupStatus,
                    diagnostics = diag,
                    pendingPlan = null,
                    splashStage = SplashStage.READY,
                    isInitializing = false,
                )
            }
            runIntegrityCheck(silent = true)
            if (hw.inventory.acdbFiles.isNotEmpty() && hw.capabilities.remoteAcdbArchiveName.isNullOrBlank()) {
                checkRemoteAcdb(silent = true)
            }
        }
    }

    fun enterDemoMode() {
        viewModelScope.launch {
            clearStockFileCache()
            backend.release()
            backend = container.createDemoBackend()
            val status = backend.detectRootStatus()
            dax.attachBackend(backend)
            _uiState.update { it.copy(rootStatus = status, isInitializing = false, splashStage = SplashStage.READY) }
            refreshHardwareAndState()
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_mode_enabled))
        }
    }

    fun refreshHardwareAndState(remoteAcdbName: String? = _uiState.value.hardware.capabilities.remoteAcdbArchiveName) {
        viewModelScope.launch {
            clearStockFileCache()
            _uiState.update { it.copy(isScanningHardware = true) }
            val (hw, backupStatus, status) = coroutineScope {
                val hwJob = async { backend.scanHardwareProfile(remoteAcdbArchiveName = remoteAcdbName) }
                val backupJob = async(Dispatchers.IO) { container.publicBackupManager.inspectStatus(backend) }
                val statusJob = async { backend.detectRootStatus() }
                Triple(hwJob.await(), backupJob.await(), statusJob.await())
            }
            val activeCfg = withContext(Dispatchers.IO) {
                container.transactionExecutor.loadActiveConfig(backend)
                    .sanitizedForHardware(hw, _uiState.value.expertMode)
            }

            _uiState.update {
                it.copy(
                    isScanningHardware = false,
                    rootStatus = status,
                    hardware = hw,
                    activeConfig = activeCfg,
                    draftConfig = activeCfg,
                    publicBackupStatus = backupStatus,
                    pendingPlan = null,
                )
            }
            dax.refreshAll()
            refreshDiagnostics()
            runIntegrityCheck(silent = true)
            if (hw.inventory.acdbFiles.isNotEmpty() && hw.capabilities.remoteAcdbArchiveName.isNullOrBlank()) {
                checkRemoteAcdb(silent = true)
            }
        }
    }

    fun computeAudioPipelineSnapshot(): AudioPipelineSnapshot {
        val state = _uiState.value
        val activeDolbyProfile = dax.workingDocument?.profiles
            ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
        val health = dax.buildEffectiveHealthReport(state.activeConfig, state.draftConfig)
        return InfographicMath.buildAudioPipeline(
            diag = state.diagnostics,
            dolbyDetected = dax.isDolbyDetected,
            dolbyEnabled = dax.dolbyProcessingEnabled,
            dolbyProfileLabel = activeDolbyProfile,
            dolbyBroken = health.severity == DolbyHealthSeverity.BROKEN,
            dolbyDegraded = health.severity == DolbyHealthSeverity.DEGRADED,
            codecLabel = state.hardware.codecChip?.chipModel.orEmpty(),
            ampLabel = state.hardware.ampChip?.chipModel.orEmpty(),
        )
    }

    // --- System Draft Editing & Live Plan ---

    fun updateDraft(transform: (TweakConfig) -> TweakConfig) {
        val st = _uiState.value
        val next = transform(st.draftConfig).sanitizedForHardware(st.hardware, st.expertMode)
        _uiState.update { it.copy(draftConfig = next) }
        schedulePlanRebuild()
    }

    fun resetDraftToStock() {
        _uiState.update { it.copy(draftConfig = TweakConfig()) }
        schedulePlanRebuild()
    }

    fun discardDraftChanges() {
        _uiState.update { it.copy(draftConfig = it.activeConfig, pendingPlan = null, showPlanReviewSheet = false) }
    }

    private fun schedulePlanRebuild() {
        planDebounceJob?.cancel()
        planDebounceJob = viewModelScope.launch {
            delay(320L)
            rebuildPendingPlan()
        }
    }

    suspend fun rebuildPendingPlan(): PatchPlan? {
        val st = _uiState.value
        if (st.draftConfig == st.activeConfig) {
            _uiState.update { it.copy(pendingPlan = null, isBuildingPlan = false) }
            return null
        }
        _uiState.update { it.copy(isBuildingPlan = true) }
        val meta = withContext(Dispatchers.IO) { container.baselineStore.loadMeta(backend) }
        val acdbBytes = if (st.draftConfig.acdbMode == AcdbModeOption.PREPATCHED_GITHUB) {
            ensurePrePatchedAcdbDownloaded(st.hardware.capabilities.remoteAcdbArchiveName)
        } else {
            emptyMap()
        }
        val plan = withContext(Dispatchers.Default) {
            container.patchPlanner.buildPlan(
                hw = st.hardware,
                previousConfig = st.activeConfig,
                targetConfig = st.draftConfig,
                baselineMeta = meta,
                expertMode = st.expertMode,
                prePatchedAcdbFiles = acdbBytes,
                stockReader = ::readCachedStockBytes,
            )
        }
        _uiState.update { it.copy(pendingPlan = plan, isBuildingPlan = false) }
        return plan
    }

    fun openPlanReviewSheet() {
        viewModelScope.launch {
            rebuildPendingPlan()
            _uiState.update { it.copy(showPlanReviewSheet = true) }
        }
    }

    fun closePlanReviewSheet() {
        _uiState.update { it.copy(showPlanReviewSheet = false) }
    }

    fun requestApplyPendingPlan(summary: String, hotRestartAudio: Boolean) {
        viewModelScope.launch {
            val plan = _uiState.value.pendingPlan ?: rebuildPendingPlan() ?: return@launch
            if (backend.isReadOnlyDemo) {
                _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
                _uiState.update { it.copy(showPlanReviewSheet = false) }
                return@launch
            }
            val filePaths = plan.fileChanges.filter { it.action != "REMOVED_OVERLAY" }.map { it.originalPath }
            if (filePaths.isEmpty()) {
                executePlanDirectly(plan, TransactionTrigger.MANUAL, summary, hotRestartAudio)
            } else {
                _uiState.update {
                    it.copy(
                        showPlanReviewSheet = false,
                        pendingBackupConfirmation = PendingBackupConfirmation(
                            plan = plan,
                            trigger = TransactionTrigger.MANUAL,
                            summary = summary,
                            hotRestartAudio = hotRestartAudio,
                            progressTotal = filePaths.size,
                        ),
                    )
                }
            }
        }
    }

    fun dismissBackupConfirmation() {
        _uiState.update { it.copy(pendingBackupConfirmation = null) }
    }

    fun confirmBackupAndApply() {
        val pending = _uiState.value.pendingBackupConfirmation ?: return
        if (pending.isApplying) return
        viewModelScope.launch {
            val filePaths = pending.plan.fileChanges.filter { it.action != "REMOVED_OVERLAY" }.map { it.originalPath }
            _uiState.update {
                it.copy(
                    pendingBackupConfirmation = pending.copy(isApplying = true, errorText = null, progressDone = 0, progressTotal = filePaths.size),
                )
            }
            val backupRes = container.publicBackupManager.backupFilesBeforeApply(
                backend = backend,
                filePaths = filePaths,
                deviceCodename = _uiState.value.hardware.deviceCodename,
                reason = pending.summary,
                onProgress = { done, total, path ->
                    _uiState.update { cur ->
                        cur.copy(
                            pendingBackupConfirmation = cur.pendingBackupConfirmation?.copy(
                                progressDone = done,
                                progressTotal = total,
                                currentFile = path,
                            ),
                        )
                    }
                },
            )
            if (!backupRes.success) {
                _uiState.update { cur ->
                    cur.copy(
                        pendingBackupConfirmation = cur.pendingBackupConfirmation?.copy(
                            isApplying = false,
                            errorText = backupRes.errorMessage ?: "Backup failed",
                        ),
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(pendingBackupConfirmation = null) }
            executePlanDirectly(pending.plan, pending.trigger, pending.summary, pending.hotRestartAudio)
        }
    }

    private suspend fun executePlanDirectly(
        plan: PatchPlan,
        trigger: TransactionTrigger,
        summary: String,
        hotRestartAudio: Boolean,
        cleanRebuild: Boolean = false,
    ) {
        _uiState.update { it.copy(isApplying = true, showPlanReviewSheet = false) }
        val res = container.transactionExecutor.execute(
            backend = backend,
            plan = plan,
            trigger = trigger,
            summary = summary,
            hotRestartAudio = hotRestartAudio,
            cleanRebuild = cleanRebuild,
        )
        val backupStatus = container.publicBackupManager.inspectStatus(backend)
        val rootStatus = backend.detectRootStatus()
        _uiState.update {
            it.copy(
                isApplying = false,
                activeConfig = if (res.success) plan.targetConfig else it.activeConfig,
                draftConfig = if (res.success) plan.targetConfig else it.draftConfig,
                pendingPlan = null,
                publicBackupStatus = backupStatus,
                rootStatus = rootStatus,
            )
        }
        if (res.success) {
            clearStockFileCache()
            _messages.tryEmit(
                when {
                    trigger == TransactionTrigger.CLEAN_REAPPLY -> UiMessage.Res(R.string.msg_reapply_done_reboot)
                    plan.requiresReboot -> UiMessage.Res(R.string.msg_applied_reboot_recommended)
                    else -> UiMessage.Res(R.string.msg_applied_success)
                },
            )
            val refreshedHw = backend.scanHardwareProfile(
                remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName,
            )
            _uiState.update { it.copy(hardware = refreshedHw) }
            dax.refreshAll()
            refreshDiagnostics()
            if (cleanRebuild) {
                runIntegrityCheck(silent = true)
            }
        } else {
            _messages.tryEmit(UiMessage.Raw(res.errorMessage ?: "Apply failed"))
        }
    }

    // --- Dynamic Remote ACDB Discovery (Zero Static Catalog) ---

    fun checkRemoteAcdbAvailability() {
        checkRemoteAcdb(silent = false)
    }

    private fun checkRemoteAcdb(silent: Boolean) {
        val candidates = _uiState.value.hardware.allCodenameCandidates
        if (_uiState.value.isCheckingRemoteAcdb) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingRemoteAcdb = true) }
            val result = container.acdbFetcher.discoverRemoteArchive(candidates)
            val archive = (result as? AcdbDiscoveryResult.Found)?.archiveName
            val savedPrePatched = if (!archive.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    container.transactionExecutor.loadActiveConfig(backend).acdbMode == AcdbModeOption.PREPATCHED_GITHUB
                }
            } else {
                false
            }
            _uiState.update { st ->
                val updatedActive = if (savedPrePatched) st.activeConfig.copy(acdbMode = AcdbModeOption.PREPATCHED_GITHUB) else st.activeConfig
                val updatedDraft = if (savedPrePatched && st.draftConfig == st.activeConfig) updatedActive else st.draftConfig
                val keepPreviousArchive = result is AcdbDiscoveryResult.NetworkError && !st.hardware.capabilities.remoteAcdbArchiveName.isNullOrBlank()
                val resolvedArchive = if (keepPreviousArchive) st.hardware.capabilities.remoteAcdbArchiveName else archive
                st.copy(
                    isCheckingRemoteAcdb = false,
                    activeConfig = updatedActive,
                    draftConfig = updatedDraft,
                    hardware = st.hardware.copy(
                        capabilities = st.hardware.capabilities.copy(
                            supportsPrePatchedAcdb = !resolvedArchive.isNullOrBlank(),
                            remoteAcdbArchiveName = resolvedArchive,
                        ),
                    ),
                )
            }
            if (!silent) {
                when (result) {
                    is AcdbDiscoveryResult.Found ->
                        _messages.tryEmit(UiMessage.Res(R.string.msg_acdb_found, listOf(result.archiveName)))
                    AcdbDiscoveryResult.NotFound ->
                        _messages.tryEmit(UiMessage.Res(R.string.msg_acdb_not_found))
                    is AcdbDiscoveryResult.NetworkError -> {
                        val reason = when {
                            result.httpCode != null -> "HTTP ${result.httpCode}"
                            result.detail.isNotBlank() -> result.detail.take(64)
                            else -> "offline"
                        }
                        _messages.tryEmit(UiMessage.Res(R.string.msg_acdb_network_error, listOf(reason)))
                    }
                }
            }
        }
    }

    private suspend fun ensurePrePatchedAcdbDownloaded(archiveName: String?): Map<String, ByteArray> {
        if (archiveName.isNullOrBlank()) return emptyMap()
        if (cachedPrePatchedAcdbName == archiveName && cachedPrePatchedAcdb.isNotEmpty()) {
            return cachedPrePatchedAcdb
        }
        val res = container.acdbFetcher.fetchAcdbArchive(archiveName)
        return res.fold(
            onSuccess = { files ->
                cachedPrePatchedAcdbName = archiveName
                cachedPrePatchedAcdb = files
                files
            },
            onFailure = { err ->
                _messages.tryEmit(
                    UiMessage.Res(
                        R.string.msg_acdb_network_error,
                        listOf(err.message?.take(64) ?: "download failed"),
                    ),
                )
                emptyMap()
            },
        )
    }

    // --- Conflict Resolution, Rollback & Full Stock Restore ---

    fun disableConflictingModule(moduleId: String) {
        viewModelScope.launch {
            val ok = backend.disableConflictingModule(moduleId)
            val status = backend.detectRootStatus()
            _uiState.update { it.copy(rootStatus = status) }
            if (ok) {
                _messages.tryEmit(UiMessage.Res(R.string.msg_conflict_disabled, listOf(moduleId)))
            }
        }
    }

    fun undoTransaction(tx: AuditTransactionDetail) {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val res = container.rollbackCoordinator.undoTransaction(
                backend = backend,
                hw = _uiState.value.hardware,
                transaction = tx,
                expertMode = _uiState.value.expertMode,
            )
            _uiState.update { it.copy(isApplying = false) }
            if (res.success) {
                refreshHardwareAndState()
                _messages.tryEmit(UiMessage.Res(R.string.msg_rollback_done))
            } else {
                res.errorMessage?.let { _messages.tryEmit(UiMessage.Raw(it)) }
            }
        }
    }

    fun restoreToTransaction(tx: AuditTransactionDetail) {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val res = container.rollbackCoordinator.restoreToTransactionState(
                backend = backend,
                hw = _uiState.value.hardware,
                transaction = tx,
                expertMode = _uiState.value.expertMode,
            )
            _uiState.update { it.copy(isApplying = false) }
            if (res.success) {
                refreshHardwareAndState()
                _messages.tryEmit(UiMessage.Res(R.string.msg_rollback_done))
            } else {
                res.errorMessage?.let { _messages.tryEmit(UiMessage.Raw(it)) }
            }
        }
    }

    fun fullStockRestore() {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val res = container.rollbackCoordinator.fullStockRestore(backend, _uiState.value.hardware)
            _uiState.update { it.copy(isApplying = false) }
            if (res.success) {
                refreshHardwareAndState()
                _messages.tryEmit(UiMessage.Res(R.string.msg_full_stock_restored))
            } else {
                res.errorMessage?.let { _messages.tryEmit(UiMessage.Raw(it)) }
            }
        }
    }

    /**
     * Rebuilds all currently active system audio tweaks from pristine stock backups in a single
     * atomic pass: prunes stale overlays/props/packages from previous app versions, preserves
     * Dolby Atmos DAX3, and regenerates unified module scripts so only ONE reboot is needed.
     */
    fun reapplyActiveTweaksFromScratch(summary: String) {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        val st = _uiState.value
        if (st.isApplying || st.activeConfig.isAllStock) return
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            clearStockFileCache()
            val targetConfig = st.activeConfig.sanitizedForHardware(st.hardware, st.expertMode)
            if (targetConfig.isAllStock) {
                _uiState.update { it.copy(isApplying = false) }
                return@launch
            }
            val meta = withContext(Dispatchers.IO) { container.baselineStore.loadMeta(backend) }
            val acdbBytes = if (targetConfig.acdbMode == AcdbModeOption.PREPATCHED_GITHUB) {
                val archiveName = st.hardware.capabilities.remoteAcdbArchiveName
                    ?: (container.acdbFetcher.discoverRemoteArchive(st.hardware.allCodenameCandidates) as? AcdbDiscoveryResult.Found)?.archiveName
                ensurePrePatchedAcdbDownloaded(archiveName)
            } else {
                emptyMap()
            }
            val plan = withContext(Dispatchers.Default) {
                container.patchPlanner.buildPlan(
                    hw = st.hardware,
                    previousConfig = TweakConfig(),
                    targetConfig = targetConfig,
                    baselineMeta = meta,
                    expertMode = st.expertMode,
                    prePatchedAcdbFiles = acdbBytes,
                    stockReader = { path ->
                        container.baselineStore.readPristineOriginalBytes(
                            backend = backend,
                            systemPath = path,
                            captureIfMissing = false,
                        )
                    },
                ).copy(requiresReboot = true)
            }
            executePlanDirectly(
                plan = plan,
                trigger = TransactionTrigger.CLEAN_REAPPLY,
                summary = summary,
                hotRestartAudio = false,
                cleanRebuild = true,
            )
        }
    }

    fun toggleUsbMicFixQuick(summary: String) {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            val st = _uiState.value
            val target = st.activeConfig.copy(usbDacMicFix = !st.activeConfig.usbDacMicFix)
            val meta = container.baselineStore.loadMeta(backend)
            val plan = container.patchPlanner.buildPlan(
                hw = st.hardware,
                previousConfig = st.activeConfig,
                targetConfig = target,
                baselineMeta = meta,
                expertMode = st.expertMode,
                stockReader = { path -> container.baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
            )
            executePlanDirectly(plan, TransactionTrigger.USB_MIC_TILE, summary, hotRestartAudio = true)
        }
    }

    // --- Real-time Pipeline Reactivity & Diagnostics ---

    fun updateLivePipelineVisibility(foreground: Boolean, pipelineScreenVisible: Boolean) {
        val wasForeground = isAppForeground
        val changed = isAppForeground != foreground || isPipelineVisible != pipelineScreenVisible
        isAppForeground = foreground
        isPipelineVisible = pipelineScreenVisible
        if (!wasForeground && foreground && !_uiState.value.isInitializing && _uiState.value.rootStatus.isRootGranted) {
            val now = System.currentTimeMillis()
            if (now - lastIntegrityCheckAtMs >= 20_000L) {
                runIntegrityCheck(silent = true)
            }
        }
        if (!changed) return

        livePipelineJob?.cancel()
        if (foreground && pipelineScreenVisible) {
            livePipelineJob = viewModelScope.launch {
                // Immediate catch-up on resume / tab switch
                refreshLivePipelineSilently()
                while (isActive) {
                    delay(2500L)
                    refreshLivePipelineSilently()
                }
            }
        }
    }

    private fun triggerDebouncedLivePipelineRefresh() {
        if (!isAppForeground || !isPipelineVisible) return
        playbackCallbackDebounceJob?.cancel()
        playbackCallbackDebounceJob = viewModelScope.launch {
            delay(280L)
            refreshLivePipelineSilently()
        }
    }

    private suspend fun refreshLivePipelineSilently() {
        val st = _uiState.value
        if (st.isInitializing || st.isRootBlocked || liveRefreshInFlight) return
        liveRefreshInFlight = true
        try {
            val updated = backend.collectLivePipelineDiagnostics(
                activeConfig = st.activeConfig,
                previous = st.diagnostics,
            )
            _uiState.update { it.copy(diagnostics = updated) }
        } finally {
            liveRefreshInFlight = false
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingDiagnostics = true) }
            val st = _uiState.value
            val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(st.activeConfig, st.hardware)
            val diag = backend.collectDiagnostics(rules, st.activeConfig)
            _uiState.update { it.copy(diagnostics = diag, isRefreshingDiagnostics = false) }
        }
    }

    fun toggleLiveDiagnosticsPolling(enabled: Boolean) {
        _uiState.update { it.copy(liveDiagnosticsPolling = enabled) }
        pollingJob?.cancel()
        if (enabled) {
            pollingJob = viewModelScope.launch {
                while (isActive) {
                    refreshDiagnostics()
                    delay(3000L)
                }
            }
        }
    }

    fun restartAudioStack() {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            val ok = container.companionManager.restartAudioStack(backend)
            _messages.tryEmit(UiMessage.Res(if (ok) R.string.msg_audio_restarted else R.string.msg_action_failed))
            delay(600L)
            refreshDiagnostics()
        }
    }

    fun rebootDevice() {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch { container.companionManager.rebootDevice(backend) }
    }

    fun exportSupportPack(onReady: (File) -> Unit) {
        viewModelScope.launch {
            val res = container.supportPackBuilder.build(backend, _uiState.value.hardware, dax.env)
            if (res.success && res.shareableFile != null) {
                _uiState.update { it.copy(lastSupportPackFile = res.shareableFile) }
                _messages.tryEmit(UiMessage.Res(R.string.msg_support_pack_saved, listOf(res.publicPath ?: res.shareableFile!!.name)))
                onReady(res.shareableFile!!)
            } else {
                _messages.tryEmit(UiMessage.Raw(res.error ?: "Support pack error"))
            }
        }
    }

    // --- System Profile JSON Export / Import ---

    fun exportSystemProfileToUri(uri: Uri) {
        viewModelScope.launch {
            val st = _uiState.value
            val json = ProfileSerializer.exportToJson(st.draftConfig, st.hardware.model.ifBlank { st.hardware.deviceCodename })
            val ok = runCatching {
                app.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }.isSuccess
            _messages.tryEmit(UiMessage.Res(if (ok) R.string.msg_profile_exported else R.string.msg_action_failed))
        }
    }

    fun importSystemProfileFromUri(uri: Uri) {
        viewModelScope.launch {
            val raw = runCatching {
                app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            val parsed = raw?.let { ProfileSerializer.importFromJson(it).getOrNull() }
            if (parsed != null) {
                val st = _uiState.value
                _uiState.update { it.copy(draftConfig = parsed.config.sanitizedForHardware(st.hardware, st.expertMode)) }
                schedulePlanRebuild()
                _messages.tryEmit(UiMessage.Res(R.string.msg_profile_imported))
            } else {
                _messages.tryEmit(UiMessage.Res(R.string.msg_profile_invalid))
            }
        }
    }

    // --- Integrity Guard & Self-Healing ---

    fun openIntegritySheet() {
        _uiState.update { it.copy(showIntegritySheet = true) }
    }

    fun closeIntegritySheet() {
        _uiState.update { it.copy(showIntegritySheet = false) }
    }

    fun runIntegrityCheck(silent: Boolean = false) {
        if (backend.isReadOnlyDemo) {
            _uiState.update { it.copy(integrityReport = IntegrityReport(status = IntegrityStatus.IDLE)) }
            return
        }
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isCheckingIntegrity = true) }
            lastIntegrityCheckAtMs = System.currentTimeMillis()
            val report = withContext(Dispatchers.IO) {
                val guard = container.integrityGuard
                val manifest = guard.loadManifest(backend)
                val currentFp = backend.getProp("ro.build.fingerprint")
                val checkOem = manifest.romFingerprint.isNotBlank() &&
                    currentFp.isNotBlank() &&
                    manifest.romFingerprint != currentFp
                val probe = backend.collectIntegrityProbe(
                    targetPaths = manifest.managedTargets.map { it.targetPath },
                    managedPropKeys = manifest.managedProps.keys.toList(),
                    checkOemStock = checkOem,
                )
                guard.verify(backend, _uiState.value.activeConfig, probe)
            }
            if (!report.hasAlert) {
                IntegrityNotificationHelper.cancelAlert(app)
            }
            _uiState.update { it.copy(integrityReport = report, isCheckingIntegrity = false) }
            if (!silent) {
                _messages.tryEmit(
                    UiMessage.Res(
                        if (report.hasAlert) R.string.integrity_msg_issues_found else R.string.integrity_msg_healthy,
                    ),
                )
            }
        }
    }

    private fun refreshManifestAfterDolbyMutation() {
        if (backend.isReadOnlyDemo) return
        viewModelScope.launch(Dispatchers.IO) {
            val romFp = backend.getProp("ro.build.fingerprint")
            container.integrityGuard.captureAndSaveManifest(
                backend = backend,
                activeConfig = _uiState.value.activeConfig,
                romFingerprint = romFp,
            )
            runIntegrityCheck(silent = true)
        }
    }

    fun repairIntegrity(strategy: RepairCulpritStrategy) {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRepairingIntegrity = true) }
            val st = _uiState.value
            val result = withContext(Dispatchers.IO) {
                val bootId = backend.readText("/proc/sys/kernel/random/boot_id")?.trim().orEmpty()
                val romFp = backend.getProp("ro.build.fingerprint")
                container.integrityGuard.repairIntegrity(
                    backend = backend,
                    hw = st.hardware,
                    activeConfig = st.activeConfig,
                    report = st.integrityReport,
                    strategy = strategy,
                    expertMode = st.expertMode,
                    currentRomFingerprint = romFp,
                    currentBootId = bootId,
                    baselineStore = container.baselineStore,
                    planner = container.patchPlanner,
                    executor = container.transactionExecutor,
                    companionManager = container.companionManager,
                )
            }
            _uiState.update { it.copy(isRepairingIntegrity = false, showIntegritySheet = false) }
            if (result.success) {
                IntegrityNotificationHelper.cancelAlert(app)
                clearStockFileCache()
                _messages.tryEmit(
                    UiMessage.Res(
                        if (result.requiresReboot) R.string.integrity_msg_repaired_reboot else R.string.integrity_msg_repaired_ok,
                    ),
                )
                refreshHardwareAndState()
            } else {
                _messages.tryEmit(UiMessage.Raw(result.errorMessage ?: "Repair failed"))
            }
        }
    }

    fun rebaseAfterOta() {
        if (backend.isReadOnlyDemo) {
            _messages.tryEmit(UiMessage.Res(R.string.msg_demo_readonly))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRepairingIntegrity = true) }
            val st = _uiState.value
            val result = withContext(Dispatchers.IO) {
                val bootId = backend.readText("/proc/sys/kernel/random/boot_id")?.trim().orEmpty()
                val romFp = backend.getProp("ro.build.fingerprint")
                container.integrityGuard.rebaseAfterOta(
                    backend = backend,
                    hw = st.hardware,
                    activeConfig = st.activeConfig,
                    expertMode = st.expertMode,
                    currentRomFingerprint = romFp,
                    currentBootId = bootId,
                    baselineStore = container.baselineStore,
                    planner = container.patchPlanner,
                    executor = container.transactionExecutor,
                    companionManager = container.companionManager,
                    trueOemStockReader = { path -> backend.readTrueOemStockBytes(path) },
                )
            }
            _uiState.update { it.copy(isRepairingIntegrity = false, showIntegritySheet = false) }
            if (result.success) {
                IntegrityNotificationHelper.cancelAlert(app)
                clearStockFileCache()
                _messages.tryEmit(UiMessage.Res(R.string.integrity_msg_ota_rebased))
                refreshHardwareAndState()
            } else {
                _messages.tryEmit(UiMessage.Raw(result.errorMessage ?: "OTA rebase failed"))
            }
        }
    }

    fun ignoreCurrentIntegrityIssues() {
        val issues = _uiState.value.integrityReport.activeIssues
        if (issues.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.integrityGuard.ignoreIssues(backend, issues)
            }
            IntegrityNotificationHelper.cancelAlert(app)
            _uiState.update { it.copy(showIntegritySheet = false) }
            _messages.tryEmit(UiMessage.Res(R.string.integrity_msg_ignored))
            runIntegrityCheck(silent = true)
        }
    }

    fun removeIgnoredIntegrity(fingerprint: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.integrityGuard.removeIgnoredEntry(backend, fingerprint)
            }
            runIntegrityCheck(silent = true)
        }
    }

    fun clearIgnoredIntegrity() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.integrityGuard.clearIgnoredEntries(backend)
            }
            _messages.tryEmit(UiMessage.Res(R.string.integrity_msg_ignores_cleared))
            runIntegrityCheck(silent = true)
        }
    }

    fun setForcePriorityOnBoot(enabled: Boolean) {
        if (backend.isReadOnlyDemo) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.integrityGuard.setForcePriorityOnBoot(backend, enabled)
            }
            runIntegrityCheck(silent = true)
        }
    }

    fun setIntegrityNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(IntegrityNotificationHelper.PREF_NOTIFICATIONS_ENABLED, enabled).apply()
        if (!enabled) IntegrityNotificationHelper.cancelAlert(app)
        _uiState.update { it.copy(integrityNotificationsEnabled = enabled) }
    }

    // --- Unified Settings ---

    fun setUiStyle(style: AppUiStyle) {
        prefs.edit().putString("ui_style", style.name).apply()
        _uiState.update { it.copy(uiStyle = style) }
    }

    fun setMiuixUseMonet(enabled: Boolean) {
        prefs.edit().putBoolean("miuix_use_monet", enabled).apply()
        _uiState.update { it.copy(miuixUseMonet = enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setThemePreset(preset: AppThemePreset) {
        prefs.edit()
            .putString("theme_preset", preset.name)
            .putBoolean("use_dynamic_color", preset == AppThemePreset.DYNAMIC_MONET)
            .apply()
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setRefreshRateMode(mode: RefreshRateMode) {
        prefs.edit().putString("refresh_rate", mode.name).apply()
        _uiState.update { it.copy(refreshRateMode = mode) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("haptics_enabled", enabled).apply()
        _uiState.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setExpertMode(enabled: Boolean) {
        prefs.edit().putBoolean("expert_mode", enabled).apply()
        dax.setExpertMode(enabled)
        _uiState.update { st ->
            val sanitizedDraft = st.draftConfig.sanitizedForHardware(st.hardware, enabled)
            st.copy(expertMode = enabled, draftConfig = sanitizedDraft)
        }
        schedulePlanRebuild()
    }

    fun setLanguageTag(tag: String) {
        prefs.edit().putString("language_tag", tag).apply()
        _uiState.update { it.copy(languageTag = tag) }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        livePipelineJob?.cancel()
        playbackCallbackDebounceJob?.cancel()
        planDebounceJob?.cancel()
        runCatching {
            audioManager?.unregisterAudioPlaybackCallback(playbackCallback)
            audioManager?.unregisterAudioDeviceCallback(deviceCallback)
        }
        dax.flushPendingAutoPersist()
        dax.release()
        backend.release()
        super.onCleared()
    }
}
