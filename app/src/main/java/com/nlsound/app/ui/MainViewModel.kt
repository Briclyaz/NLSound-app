package com.nlsound.app.ui

import android.app.Application
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import com.nlsound.app.resolveEffectiveAppLanguageTag
import com.nlsound.app.core.WarmHardwareCache
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.app.service.IntegrityNotificationHelper
import com.nlsound.app.ui.state.AcdbGraphInspectorUiState
import com.nlsound.app.ui.state.AcdbInspectorBrowseMode
import com.nlsound.app.ui.state.AcdbLiveVerifyStatus
import com.nlsound.app.ui.state.AcdbLiveVerifySummary
import com.nlsound.app.ui.state.AcdbTunerUiState
import com.nlsound.app.ui.state.DaxTuneStateHolder
import com.nlsound.app.ui.state.PublicAcdbRecipeFileEntry
import com.nlsound.app.ui.theme.AppThemeMode
import com.nlsound.app.ui.theme.AppThemePreset
import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AlsaControlType
import com.nlsound.core.audio.AudioCapabilityExtractor
import com.nlsound.core.audio.AudioPipelineSnapshot
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.InfographicMath
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.audio.ProfileSerializer
import com.nlsound.core.audio.TinymixParser
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbExternalDictionary
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AudioReachCalDomain
import com.nlsound.core.audio.acdb.LegacyCalTable
import com.nlsound.core.audio.acdb.LegacyPlatformDictionary
import com.nlsound.core.audio.acdb.inspector.AcdbGraphInspector
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorLegacyDeviceNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorParamNode
import com.nlsound.core.audio.acdb.inspector.AcdbInspectorSubgraphNode
import com.nlsound.core.audio.acdb.inspector.AudioReachCloneCandidate
import com.nlsound.core.audio.acdb.inspector.LegacyCloneCandidate
import com.nlsound.core.audio.acdb.recipe.AcdbChannelScope
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeApplyOutcome
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeEngine
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.tuner.AcdbTractTunerDraft
import com.nlsound.core.audio.acdb.tuner.AcdbTunerDraftBundle
import com.nlsound.core.audio.acdb.tuner.AcdbTunerInspector
import com.nlsound.core.audio.acdb.tuner.AcdbTunerRecipeCodec
import com.nlsound.core.root.AcdbDiscoveryResult
import com.nlsound.core.root.AlsaCardInfo
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.ExecutionResult
import com.nlsound.core.root.IntegrityRepairResult
import com.nlsound.core.root.IntegrityReport
import com.nlsound.core.root.IntegrityStatus
import com.nlsound.core.root.PublicBackupStatus
import com.nlsound.core.root.RepairCulpritStrategy
import com.nlsound.core.root.RootBackend
import com.nlsound.core.root.RootPaths
import com.nlsound.core.root.RootStatus
import com.nlsound.core.root.TransactionStage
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
import java.util.Locale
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

enum class OverviewCardId(val defaultVisible: Boolean) {
    DOLBY_STUDIO(true),
    SAFETY_AND_MIC(true),
    AUDIO_PIPELINE(true),
    AUDIOFLINGER_LIVE(false),
    HARDWARE_STACK(false),
    TINYMIX_GAUGE(false),
}

val DEFAULT_OVERVIEW_CARDS: List<OverviewCardId> =
    OverviewCardId.entries.filter { it.defaultVisible }

internal fun resolveAppLanguageTag(
    savedTag: String?,
    systemLocale: Locale = Locale.getDefault(),
): String {
    val clean = savedTag?.trim().orEmpty()
    if (clean.equals("ru", ignoreCase = true) || clean.lowercase(Locale.ROOT).startsWith("ru-")) return "ru"
    if (clean.equals("zh-CN", ignoreCase = true) || clean.lowercase(Locale.ROOT).startsWith("zh")) return "zh-CN"
    if (clean.equals("en", ignoreCase = true) || clean.lowercase(Locale.ROOT).startsWith("en-")) return "en"

    return when (systemLocale.language.lowercase(Locale.ROOT)) {
        "ru" -> "ru"
        "zh" -> "zh-CN"
        else -> "en"
    }
}

private fun parseOverviewCards(raw: String?): List<OverviewCardId> {
    if (raw == null) return DEFAULT_OVERVIEW_CARDS
    if (raw.isBlank()) return emptyList()
    val parsed = raw.split(",")
        .mapNotNull { token -> runCatching { OverviewCardId.valueOf(token.trim()) }.getOrNull() }
        .distinct()
    return parsed
}

enum class ApplyFlowPhase {
    REVIEW,
    APPLYING,
    DONE,
    ERROR,
}

enum class ApplyPipelineStep {
    BACKUP,
    BASELINE,
    OVERLAYS,
    RUNTIME,
    RESTART_AUDIO,
    FINALIZE,
}

@Immutable
data class ApplyFlowState(
    val plan: PatchPlan,
    val phase: ApplyFlowPhase = ApplyFlowPhase.REVIEW,
    val steps: List<ApplyPipelineStep> = emptyList(),
    val completedSteps: Set<ApplyPipelineStep> = emptySet(),
    val activeStep: ApplyPipelineStep? = null,
    val backupDone: Int = 0,
    val backupTotal: Int = 0,
    val backupCurrentFile: String = "",
    val appliedChangeCount: Int = 0,
    val requiresReboot: Boolean = false,
    val hotRestartAudio: Boolean = false,
    val errorText: String? = null,
)

enum class TweakInspectId {
    DRC_LIMITERS,
    SAFE_VOLUME_AAC_DRC,
    PAL_POWER_THROTTLING,
    HAL_HIFI_OFFLOAD,
    HPF_4HZ,
    HEADPHONE_ANALOG_HIFI,
    BLUETOOTH_OPTIMIZATION,
    USB_DAC_MIC_FIX,
    DISABLE_SPATIALIZER,
    DISABLE_OEM_EFFECTS,
    AAUDIO_MMAP,
    HIFI_DIRECT_PATH,
    DIRECT_PCM_ROUTING,
    DISABLE_ALL_EFFECTS,
    BUILDPROP_RESAMPLER,
    HARDWARE_TINYMIX,
    VENDOR_FEATURES,
}

@Immutable
data class TweakInspectionState(
    val tweakId: TweakInspectId,
    val isLoading: Boolean = true,
    val isActiveInSystem: Boolean = false,
    val isEnabledInDraft: Boolean = false,
    val plan: PatchPlan? = null,
)

enum class OnboardingLaunchMode {
    /** Cold start on clean install: Phase A (Quick Start -> Hardware+Guide -> Disclaimer) -> Phase B (Audio Wizard). */
    FULL_COLD_START,
    /** Existing user upgrading to an APK with a newer disclaimer version: show Disclaimer Gate once, then MAIN. */
    DISCLAIMER_ONLY,
    /** Reopened from Settings after disclaimer acceptance: jump straight to Guide + Audio Wizard without re-typing disclaimer. */
    REOPENED_FROM_SETTINGS,
}

@Immutable
data class PropTruthScanUiState(
    val isScanning: Boolean = false,
    val progress: com.nlsound.core.audio.PropScanProgress? = null,
)

@Immutable
data class AppUiState(
    val isInitializing: Boolean = true,
    val splashStage: SplashStage = SplashStage.CHECKING_ROOT,
    val showOnboarding: Boolean = false,
    val onboardingMode: OnboardingLaunchMode = OnboardingLaunchMode.FULL_COLD_START,
    val disclaimerAcceptedVersion: Int = 0,
    val isScanningHardware: Boolean = false,
    val isApplying: Boolean = false,
    val isTogglingUsbMic: Boolean = false,
    val isBuildingPlan: Boolean = false,
    val isRefreshingDiagnostics: Boolean = false,
    val isExportingSupportPack: Boolean = false,
    val isRestartingAudio: Boolean = false,
    val isCheckingRemoteAcdb: Boolean = false,
    val liveDiagnosticsPolling: Boolean = false,
    val rootStatus: RootStatus = RootStatus(),
    val hardware: DeviceHardwareProfile = DeviceHardwareProfile(),
    val activeConfig: TweakConfig = TweakConfig(),
    val draftConfig: TweakConfig = TweakConfig(),
    val pendingPlan: PatchPlan? = null,
    val applyFlow: ApplyFlowState? = null,
    val inspectedTweak: TweakInspectionState? = null,
    val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    val history: List<AuditTransactionDetail> = emptyList(),
    val publicBackupStatus: PublicBackupStatus = PublicBackupStatus(),
    val integrityReport: IntegrityReport = IntegrityReport(),
    val isCheckingIntegrity: Boolean = false,
    val isRepairingIntegrity: Boolean = false,
    val showIntegritySheet: Boolean = false,
    val integrityNotificationsEnabled: Boolean = true,
    val telemetryEnabled: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val themePreset: AppThemePreset = AppThemePreset.MIDNIGHT_CORAL,
    val hapticsEnabled: Boolean = true,
    val expertMode: Boolean = false,
    val detailedMode: Boolean = false,
    val languageTag: String = "en",
    val overviewCards: List<OverviewCardId> = DEFAULT_OVERVIEW_CARDS,
    val lastSupportPackFile: File? = null,
) {
    val pendingSystemChangeCount: Int
        get() = draftConfig.diffCountFrom(activeConfig)

    val hasPendingAcdbChanges: Boolean
        get() = draftConfig.acdbMode != activeConfig.acdbMode ||
            (draftConfig.acdbMode == AcdbModeOption.DECLARATIVE_RECIPE &&
                draftConfig.acdbRecipe != activeConfig.acdbRecipe) ||
            draftConfig.smartPaRecipe?.binaryOps?.filter { it.targetPath.endsWith(".acdb", ignoreCase = true) }.orEmpty() !=
            activeConfig.smartPaRecipe?.binaryOps?.filter { it.targetPath.endsWith(".acdb", ignoreCase = true) }.orEmpty()

    val hasPendingSmartPaChanges: Boolean
        get() {
            val d = draftConfig.smartPaRecipe
            val a = activeConfig.smartPaRecipe
            val dNonAcdb = d?.binaryOps?.filterNot { it.targetPath.endsWith(".acdb", ignoreCase = true) }.orEmpty()
            val aNonAcdb = a?.binaryOps?.filterNot { it.targetPath.endsWith(".acdb", ignoreCase = true) }.orEmpty()
            return dNonAcdb != aNonAcdb ||
                d?.liveControls.orEmpty() != a?.liveControls.orEmpty() ||
                d?.sysfsOverrides.orEmpty() != a?.sysfsOverrides.orEmpty()
        }

    val isRootBlocked: Boolean
        get() = !isInitializing && !rootStatus.isRootGranted
}

@Immutable
data class TinymixManagerUiState(
    val isLoading: Boolean = false,
    val cards: List<AlsaCardInfo> = emptyList(),
    val selectedCardId: Int = 0,
    val controls: List<AlsaControlInfo> = emptyList(),
    val sessionBaselines: Map<String, String> = emptyMap(),
    val liveModified: Map<String, String> = emptyMap(),
    val deferredModuleEdits: Map<String, String> = emptyMap(),
    val deferredReasons: Map<String, String> = emptyMap(),
    val favorites: Set<String> = emptySet(),
    val writingControlKey: String? = null,
    val errorMessage: String? = null,
) {
    fun keyFor(cardId: Int, controlName: String): String = "$cardId:$controlName"
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    var splashAnimationDone by mutableStateOf(false)
        private set

    fun markSplashAnimationDone() {
        splashAnimationDone = true
    }

    private val app = application as NLSoundApplication
    private val container = app.container
    private val prefs = app.getSharedPreferences(com.nlsound.app.AppPreferences.MAIN_PREFS, Context.MODE_PRIVATE)

    private var backend: RootBackend = container.createRealBackend()
    private var hasBootstrappedOnce: Boolean = false
    private var bootstrapJob: Job? = null
    private var pollingJob: Job? = null
    private var livePipelineJob: Job? = null
    private var playbackCallbackDebounceJob: Job? = null
    private var planDebounceJob: Job? = null
    private var inspectTweakJob: Job? = null
    private var cachedPrePatchedAcdbName: String? = null
    private var cachedPrePatchedAcdb: Map<String, ByteArray> = emptyMap()
    private val stockBytesCache = ConcurrentHashMap<String, ByteArray>()
    private val missingStockPaths = ConcurrentHashMap.newKeySet<String>()
    private var isAppForeground: Boolean = true
    private var isPipelineVisible: Boolean = true
    private var liveRefreshInFlight: Boolean = false
    private var lastIntegrityCheckAtMs: Long = 0L
    private var hasTrackedInitialSession: Boolean = false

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

    private val _propTruthScanState = MutableStateFlow(PropTruthScanUiState())
    val propTruthScanState: StateFlow<PropTruthScanUiState> = _propTruthScanState.asStateFlow()

    private val _overridifyCenterState = MutableStateFlow(com.nlsound.app.ui.state.OverridifyCenterUiState())
    val overridifyCenterState: StateFlow<com.nlsound.app.ui.state.OverridifyCenterUiState> =
        _overridifyCenterState.asStateFlow()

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
        setDetailedMode(_uiState.value.detailedMode)
    }

    init {
        viewModelScope.launch {
            container.auditDao.observeAll().collect { entities ->
                val details = entities.map(AuditMapper::toDetail)
                _uiState.update { it.copy(history = details) }
            }
        }
        val _ = runCatching {
            audioManager?.registerAudioPlaybackCallback(playbackCallback, mainHandler)
            audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        }
        bootstrapEnvironment()
    }

    private fun loadInitialPreferences(): AppUiState {
        val theme = runCatching {
            AppThemeMode.valueOf(prefs.getString("theme_mode", AppThemeMode.DARK.name)!!)
        }.getOrDefault(AppThemeMode.DARK)
        val savedPreset = prefs.getString("theme_preset", null)
        val preset = if (savedPreset != null && savedPreset != "MIUIX_HYPEROS") {
            runCatching { AppThemePreset.valueOf(savedPreset) }.getOrDefault(AppThemePreset.MIDNIGHT_CORAL)
        } else if (prefs.getBoolean("use_dynamic_color", false)) {
            AppThemePreset.DYNAMIC_MONET
        } else {
            AppThemePreset.MIDNIGHT_CORAL
        }
        val resolvedLang = app.resolveEffectiveAppLanguageTag()
        val savedCards = parseOverviewCards(prefs.getString("overview_cards", null))
        val onboardingCompleted = prefs.getBoolean("onboarding_completed", false)
        val disclaimerVersion = prefs.getInt("disclaimer_accepted_version", 0)
        val needsDisclaimer = disclaimerVersion < CURRENT_DISCLAIMER_VERSION
        val launchMode = when {
            !onboardingCompleted -> OnboardingLaunchMode.FULL_COLD_START
            needsDisclaimer -> OnboardingLaunchMode.DISCLAIMER_ONLY
            else -> OnboardingLaunchMode.REOPENED_FROM_SETTINGS
        }
        return AppUiState(
            showOnboarding = !onboardingCompleted || needsDisclaimer,
            onboardingMode = launchMode,
            disclaimerAcceptedVersion = disclaimerVersion,
            themeMode = theme,
            themePreset = preset,
            hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
            expertMode = prefs.getBoolean("expert_mode", false),
            detailedMode = prefs.getBoolean("detailed_mode", false),
            integrityNotificationsEnabled = prefs.getBoolean(IntegrityNotificationHelper.PREF_NOTIFICATIONS_ENABLED, true),
            telemetryEnabled = prefs.getBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_ENABLED, false),
            languageTag = resolvedLang,
            overviewCards = savedCards,
            hardware = WarmHardwareCache.buildInstantColdIdentity(app),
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
        bootstrapJob?.cancel()
        bootstrapJob = viewModelScope.launch {
            clearStockFileCache()
            _uiState.update { it.copy(isInitializing = true, splashStage = SplashStage.CHECKING_ROOT) }
            try {
                if (hasBootstrappedOnce) {
                    backend.release()
                    backend = container.createRealBackend()
                }
                hasBootstrappedOnce = true

                // Load warm hardware cache in parallel with root check so Overview renders in ~0 ms after splash.
                val warmHwDeferred = async(Dispatchers.IO) { WarmHardwareCache.load(app) }
                val status = backend.detectRootStatus()
                if (!status.isRootGranted) {
                    warmHwDeferred.cancel()
                    trackEnvironmentBootstrapped(status, null)
                    _uiState.update {
                        it.copy(
                            rootStatus = status,
                            splashStage = SplashStage.READY,
                            isInitializing = false,
                        )
                    }
                    return@launch
                }

                // Stage 1 (Fast Gate): unlock UI immediately after root check + tiny active_config read.
                _uiState.update { it.copy(rootStatus = status, splashStage = SplashStage.CONNECTING_SERVICE) }
                dax.attachBackend(backend)

                val fastActiveCfg = withContext(Dispatchers.IO) {
                    container.transactionExecutor.loadActiveConfig(backend)
                }
                val warmHw = warmHwDeferred.await()
                val initialActiveCfg = if (warmHw != null) {
                    fastActiveCfg.sanitizedForHardware(warmHw, _uiState.value.expertMode)
                } else {
                    fastActiveCfg
                }
                _uiState.update {
                    it.copy(
                        rootStatus = status,
                        hardware = warmHw ?: it.hardware,
                        activeConfig = initialActiveCfg,
                        draftConfig = initialActiveCfg,
                        isScanningHardware = warmHw == null,
                        isRefreshingDiagnostics = true,
                        splashStage = SplashStage.READY,
                        isInitializing = false,
                    )
                }

                // Stage 2 (Progressive Background Hydration): publish each subsystem as soon as it finishes
                // so Dolby/backup/conflicts/dumpsys diagnostics never block the Overview hardware card.
                coroutineScope {
                    val hwDeferred = async {
                        backend.scanHardwareProfile(
                            remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName,
                        )
                    }
                    launch { dax.refreshAllAndAwait() }
                    launch(Dispatchers.IO) {
                        val backupStatus = container.publicBackupManager.inspectStatus(backend)
                        _uiState.update { it.copy(publicBackupStatus = backupStatus) }
                    }
                    launch(Dispatchers.IO) {
                        val conflicts = backend.detectConflictingModules()
                        _uiState.update { it.copy(rootStatus = it.rootStatus.copy(conflictingModules = conflicts)) }
                    }

                    val hw = hwDeferred.await()
                    launch(Dispatchers.IO) { WarmHardwareCache.save(app, hw) }
                    val activeCfg = fastActiveCfg.sanitizedForHardware(hw, _uiState.value.expertMode)
                    _uiState.update {
                        val keepDraft = it.draftConfig != initialActiveCfg
                        it.copy(
                            isScanningHardware = false,
                            hardware = hw,
                            activeConfig = activeCfg,
                            draftConfig = if (keepDraft) it.draftConfig else activeCfg,
                            pendingPlan = null,
                            splashStage = SplashStage.READY,
                            isInitializing = false,
                        )
                    }
                    trackEnvironmentBootstrapped(status, hw)
                    ensurePropTruthInBackground()
                    if (hw.inventory.acdbFiles.isNotEmpty() && hw.capabilities.remoteAcdbArchiveName.isNullOrBlank()) {
                        checkRemoteAcdb(silent = true)
                    }

                    // Diagnostics & integrity run after hardware is already visible on screen.
                    launch {
                        val rules = withContext(Dispatchers.Default) {
                            AudioCapabilityExtractor.synthesizeDynamicAlsaRules(activeCfg, hw)
                        }
                        val diag = backend.collectDiagnostics(rules, activeCfg)
                        _uiState.update {
                            it.copy(
                                isRefreshingDiagnostics = false,
                                diagnostics = diag,
                            )
                        }
                        runIntegrityCheck(silent = true)
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                trackOperationFailed("bootstrap", t.javaClass.simpleName, t.message)
                _uiState.update {
                    it.copy(
                        isScanningHardware = false,
                        isRefreshingDiagnostics = false,
                        splashStage = SplashStage.READY,
                        isInitializing = false,
                    )
                }
            }
        }
    }

    private var coldPropScanJob: Job? = null

    private fun ensurePropTruthInBackground() {
        if (_uiState.value.hardware.propTruth?.isComplete == true) return
        if (coldPropScanJob?.isActive == true) return
        coldPropScanJob = viewModelScope.launch {
            _propTruthScanState.value = PropTruthScanUiState(
                isScanning = true,
                progress = com.nlsound.core.audio.PropScanProgress(
                    stage = com.nlsound.core.audio.PropScanStage.COLLECT,
                    fraction = 0.02f,
                ),
            )
            try {
                val truth = backend.scanAudioPropTruth(
                    forceRescan = false,
                    cacheOnly = false,
                    onProgress = { progress ->
                        _propTruthScanState.value = PropTruthScanUiState(isScanning = true, progress = progress)
                    },
                )
                if (truth.isComplete) {
                    val refreshedHw = backend.scanHardwareProfile(
                        remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName,
                        allowColdPropScan = false,
                    )
                    withContext(Dispatchers.IO) { WarmHardwareCache.save(app, refreshedHw) }
                    _uiState.update { it.copy(hardware = refreshedHw) }
                    runIntegrityCheck(silent = true)
                    if (_uiState.value.draftConfig != _uiState.value.activeConfig) {
                        schedulePlanRebuild()
                    }
                } else {
                    trackOperationFailed("overridify_scan", "incomplete", truth.errorMessage)
                }
            } finally {
                _propTruthScanState.value = PropTruthScanUiState(isScanning = false, progress = null)
            }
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
                WarmHardwareCache.save(app, hw)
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
            ensurePropTruthInBackground()
            if (hw.inventory.acdbFiles.isNotEmpty() && hw.capabilities.remoteAcdbArchiveName.isNullOrBlank()) {
                checkRemoteAcdb(silent = true)
            }
        }
    }

    fun computeAudioPipelineSnapshot(): AudioPipelineSnapshot {
        val state = _uiState.value
        val activeDolbyProfile = dax.workingDocument?.profiles
            ?.firstOrNull { it.id == dax.selectedProfileId }?.name.orEmpty()
        val health = dax.buildEffectiveHealthReport(state.activeConfig, state.draftConfig, state.hardware.propTruth)
        val hasDolby = dax.isDolbyPresentOnDevice || state.diagnostics.audioFlinger.hasDolbyEffect
        return InfographicMath.buildAudioPipeline(
            diag = state.diagnostics,
            dolbyDetected = dax.isDolbyDetected,
            dolbyEnabled = dax.dolbyProcessingEnabled,
            dolbyProfileLabel = activeDolbyProfile,
            dolbyBroken = hasDolby && health.severity == DolbyHealthSeverity.BROKEN,
            dolbyDegraded = hasDolby && health.severity == DolbyHealthSeverity.DEGRADED,
            codecLabel = state.hardware.codecChip?.chipModel.orEmpty(),
            ampLabel = state.hardware.ampChip?.chipModel.orEmpty(),
            dolbyPresentOnDevice = hasDolby,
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
        _uiState.update { it.copy(draftConfig = it.activeConfig, pendingPlan = null, applyFlow = null) }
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
                sysfsReader = { path -> backend.readText(path) },
                mountEnv = st.rootStatus.mountEnv,
            )
        }
        _uiState.update { it.copy(pendingPlan = plan, isBuildingPlan = false) }
        return plan
    }

    fun openPlanReviewSheet() {
        viewModelScope.launch {
            val st = _uiState.value
            val cached = st.pendingPlan?.takeIf {
                it.previousConfig == st.activeConfig && it.targetConfig == st.draftConfig
            }
            val plan = cached ?: rebuildPendingPlan() ?: return@launch
            val changeCount = _uiState.value.draftConfig.diffCountFrom(_uiState.value.activeConfig)
            val defaultHotRestart = !plan.requiresReboot &&
                (plan.mountEnv.supportsHotApplyXml || plan.mountEnv.allowsLiveBindMount || plan.fileChanges.isEmpty())
            _uiState.update {
                it.copy(
                    applyFlow = ApplyFlowState(
                        plan = plan,
                        phase = ApplyFlowPhase.REVIEW,
                        appliedChangeCount = changeCount.coerceAtLeast(1),
                        requiresReboot = plan.requiresReboot,
                        hotRestartAudio = defaultHotRestart,
                    ),
                )
            }
        }
    }

    fun closePlanReviewSheet() {
        if (_uiState.value.applyFlow?.phase == ApplyFlowPhase.APPLYING) return
        _uiState.update { it.copy(applyFlow = null) }
    }

    fun rebootAfterApply() {
        _uiState.update { it.copy(applyFlow = null) }
        rebootDevice()
    }

    fun requestApplyPendingPlan(summary: String, hotRestartAudio: Boolean) {
        if (_uiState.value.isApplying) return
        viewModelScope.launch {
            val plan = _uiState.value.applyFlow?.plan ?: _uiState.value.pendingPlan ?: rebuildPendingPlan() ?: return@launch
            val changeCount = _uiState.value.applyFlow?.appliedChangeCount
                ?: _uiState.value.draftConfig.diffCountFrom(_uiState.value.activeConfig).coerceAtLeast(1)
            val filePaths = plan.fileChanges
                .filter { it.action != com.nlsound.core.audio.FilePatchAction.REMOVED_OVERLAY }
                .map { it.originalPath }
                .distinct()
            val unbackedPaths = if (filePaths.isEmpty()) {
                emptyList()
            } else {
                withContext(Dispatchers.IO) {
                    container.publicBackupManager.findUnbackedStockFiles(backend, filePaths)
                }
            }
            val pipelineSteps = buildList {
                if (unbackedPaths.isNotEmpty()) add(ApplyPipelineStep.BACKUP)
                add(ApplyPipelineStep.BASELINE)
                if (plan.fileChanges.isNotEmpty() || plan.removedOverlayPaths.isNotEmpty()) {
                    add(ApplyPipelineStep.OVERLAYS)
                }
                if (plan.propChanges.isNotEmpty() ||
                    plan.alsaChanges.isNotEmpty() ||
                    plan.sysfsChanges.isNotEmpty() ||
                    plan.packageChanges.isNotEmpty()
                ) {
                    add(ApplyPipelineStep.RUNTIME)
                }
                if (hotRestartAudio) add(ApplyPipelineStep.RESTART_AUDIO)
                add(ApplyPipelineStep.FINALIZE)
            }

            _uiState.update {
                it.copy(
                    isApplying = true,
                    applyFlow = ApplyFlowState(
                        plan = plan,
                        phase = ApplyFlowPhase.APPLYING,
                        steps = pipelineSteps,
                        completedSteps = emptySet(),
                        activeStep = pipelineSteps.first(),
                        backupDone = 0,
                        backupTotal = unbackedPaths.size,
                        appliedChangeCount = changeCount,
                        requiresReboot = plan.requiresReboot,
                        hotRestartAudio = hotRestartAudio,
                    ),
                )
            }

            if (unbackedPaths.isNotEmpty()) {
                val backupRes = container.publicBackupManager.backupFilesBeforeApply(
                    backend = backend,
                    filePaths = unbackedPaths,
                    deviceCodename = _uiState.value.hardware.deviceCodename,
                    reason = summary,
                    onProgress = { done, total, path ->
                        _uiState.update { cur ->
                            cur.copy(
                                applyFlow = cur.applyFlow?.copy(
                                    backupDone = done,
                                    backupTotal = total,
                                    backupCurrentFile = path,
                                ),
                            )
                        }
                    },
                )
                if (!backupRes.success) {
                    _uiState.update { cur ->
                        cur.copy(
                            isApplying = false,
                            applyFlow = cur.applyFlow?.copy(
                                phase = ApplyFlowPhase.ERROR,
                                activeStep = null,
                                errorText = backupRes.errorMessage ?: container.appContext.getString(R.string.backup_error_generic),
                            ),
                        )
                    }
                    return@launch
                }
                _uiState.update { cur ->
                    cur.copy(
                        applyFlow = cur.applyFlow?.copy(
                            completedSteps = cur.applyFlow.completedSteps + ApplyPipelineStep.BACKUP,
                        ),
                    )
                }
            }

            executePlanDirectly(
                plan = plan,
                trigger = TransactionTrigger.MANUAL,
                summary = summary,
                hotRestartAudio = hotRestartAudio,
                trackApplyFlow = true,
            )
        }
    }

    private fun advanceApplyFlowStep(stage: TransactionStage) {
        val mapped = when (stage) {
            TransactionStage.CAPTURING_BASELINE -> ApplyPipelineStep.BASELINE
            TransactionStage.DEPLOYING_OVERLAYS -> ApplyPipelineStep.OVERLAYS
            TransactionStage.APPLYING_RUNTIME -> ApplyPipelineStep.RUNTIME
            TransactionStage.RESTARTING_AUDIO -> ApplyPipelineStep.RESTART_AUDIO
            TransactionStage.FINALIZING -> ApplyPipelineStep.FINALIZE
        }
        _uiState.update { cur ->
            val flow = cur.applyFlow ?: return@update cur
            val idx = flow.steps.indexOf(mapped)
            if (idx < 0) return@update cur
            val doneBefore = flow.steps.take(idx).toSet()
            cur.copy(
                applyFlow = flow.copy(
                    completedSteps = flow.completedSteps + doneBefore,
                    activeStep = mapped,
                ),
            )
        }
    }

    private suspend fun executePlanDirectly(
        plan: PatchPlan,
        trigger: TransactionTrigger,
        summary: String,
        hotRestartAudio: Boolean,
        cleanRebuild: Boolean = false,
        trackApplyFlow: Boolean = false,
    ) {
        _uiState.update { cur ->
            cur.copy(
                isApplying = true,
                applyFlow = if (trackApplyFlow) cur.applyFlow else null,
            )
        }
        val res = container.transactionExecutor.execute(
            backend = backend,
            plan = plan,
            trigger = trigger,
            summary = summary,
            hotRestartAudio = hotRestartAudio,
            cleanRebuild = cleanRebuild,
            onStage = { stage ->
                if (trackApplyFlow) advanceApplyFlowStep(stage)
            },
        )
        val backupStatus = container.publicBackupManager.inspectStatus(backend)
        val rootStatus = backend.detectRootStatus()
        container.telemetry.track(
            "tweaks_applied",
            buildMap {
                put("trigger", trigger.name.lowercase())
                put("success", res.success)
                put("requires_reboot", plan.requiresReboot)
                put("hot_restart", hotRestartAudio)
                put("clean_rebuild", cleanRebuild)
                put("change_count", plan.totalChanges)
                put("mount_strategy", rootStatus.mountEnv.strategy.name.lowercase())
                put("has_acdb_tuner", plan.targetConfig.acdbMode != AcdbModeOption.STOCK || plan.targetConfig.acdbRecipe != null)
                put("has_amp_tuner", plan.targetConfig.smartPaRecipe?.hasActiveOperations == true)
                put("has_custom_props", plan.targetConfig.customSystemProps.isNotEmpty())
                if (!res.success) {
                    com.nlsound.app.core.telemetry.TelemetrySanitizer.sanitizeErrorMessage(res.errorMessage)
                        ?.let { put("error", it) }
                }
            },
            immediate = true,
        )
        _uiState.update { cur ->
            val nextFlow = if (trackApplyFlow) {
                cur.applyFlow?.let { flow ->
                    if (res.success) {
                        flow.copy(
                            phase = ApplyFlowPhase.DONE,
                            activeStep = null,
                            completedSteps = flow.steps.toSet(),
                            errorText = null,
                        )
                    } else {
                        flow.copy(
                            phase = ApplyFlowPhase.ERROR,
                            activeStep = null,
                            errorText = res.errorMessage ?: "Apply failed",
                        )
                    }
                }
            } else {
                null
            }
            cur.copy(
                isApplying = false,
                activeConfig = if (res.success) plan.targetConfig else cur.activeConfig,
                draftConfig = if (res.success) plan.targetConfig else cur.draftConfig,
                pendingPlan = if (res.success) null else cur.pendingPlan,
                applyFlow = nextFlow,
                publicBackupStatus = backupStatus,
                rootStatus = rootStatus,
            )
        }
        if (res.success) {
            clearStockFileCache()
            if (!trackApplyFlow) {
                _messages.tryEmit(
                    when {
                        trigger == TransactionTrigger.CLEAN_REAPPLY -> UiMessage.Res(R.string.msg_reapply_done_reboot)
                        plan.requiresReboot -> UiMessage.Res(R.string.msg_applied_reboot_recommended)
                        else -> UiMessage.Res(R.string.msg_applied_success)
                    },
                )
            }
            viewModelScope.launch {
                val refreshedHw = backend.scanHardwareProfile(
                    remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName,
                )
                _uiState.update { it.copy(hardware = refreshedHw) }
                dax.refreshAll()
                refreshDiagnostics()
                if (cleanRebuild) {
                    runIntegrityCheck(silent = true)
                }
            }
        } else if (!trackApplyFlow) {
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
        runRollbackAction("undo", R.string.msg_rollback_done) { st ->
            container.rollbackCoordinator.undoTransaction(
                backend = backend,
                hw = st.hardware,
                transaction = tx,
                expertMode = st.expertMode,
            )
        }
    }

    fun restoreToTransaction(tx: AuditTransactionDetail) {
        runRollbackAction("restore_snapshot", R.string.msg_rollback_done) { st ->
            container.rollbackCoordinator.restoreToTransactionState(
                backend = backend,
                hw = st.hardware,
                transaction = tx,
                expertMode = st.expertMode,
            )
        }
    }

    fun fullStockRestore() {
        runRollbackAction("full_stock", R.string.msg_full_stock_restored) { st ->
            container.rollbackCoordinator.fullStockRestore(backend, st.hardware)
        }
    }

    fun fullCleanWipe() {
        runRollbackAction("full_clean_wipe", R.string.msg_clean_wipe_done) { st ->
            val res = container.rollbackCoordinator.fullCleanWipe(backend, st.hardware)
            if (res.success) {
                container.auditDao.clearAll()
            }
            res
        }
    }

    fun loadOverridifyCenter(forceRefresh: Boolean = false) {
        val current = _overridifyCenterState.value
        val now = System.currentTimeMillis()
        if (!forceRefresh &&
            current.liveProps.isNotEmpty() &&
            current.lastLoadedAtMs > 0L &&
            (now - current.lastLoadedAtMs) < 10_000L
        ) {
            if (_uiState.value.hardware.propTruth?.isComplete != true) {
                ensurePropTruthInBackground()
            }
            return
        }
        viewModelScope.launch {
            _overridifyCenterState.update { it.copy(isLoading = true) }
            val liveProps = backend.readAllLiveSystemProps()
            _overridifyCenterState.value = com.nlsound.app.ui.state.OverridifyCenterUiState(
                isLoading = false,
                liveProps = liveProps,
                lastLoadedAtMs = System.currentTimeMillis(),
            )
            if (_uiState.value.hardware.propTruth?.isComplete != true) {
                ensurePropTruthInBackground()
            }
        }
    }

    fun rescanOverridifyEngine() {
        coldPropScanJob?.cancel()
        coldPropScanJob = viewModelScope.launch {
            _propTruthScanState.value = PropTruthScanUiState(
                isScanning = true,
                progress = com.nlsound.core.audio.PropScanProgress(
                    stage = com.nlsound.core.audio.PropScanStage.COLLECT,
                    fraction = 0.02f,
                ),
            )
            try {
                val truth = backend.scanAudioPropTruth(
                    forceRescan = true,
                    cacheOnly = false,
                    onProgress = { progress ->
                        _propTruthScanState.value = PropTruthScanUiState(isScanning = true, progress = progress)
                    },
                )
                if (truth.isComplete) {
                    val refreshedHw = backend.scanHardwareProfile(
                        remoteAcdbArchiveName = _uiState.value.hardware.capabilities.remoteAcdbArchiveName,
                        allowColdPropScan = false,
                    )
                    withContext(Dispatchers.IO) { WarmHardwareCache.save(app, refreshedHw) }
                    _uiState.update { it.copy(hardware = refreshedHw) }
                    loadOverridifyCenter(forceRefresh = true)
                    if (_uiState.value.draftConfig != _uiState.value.activeConfig) {
                        schedulePlanRebuild()
                    }
                    _messages.tryEmit(UiMessage.Res(R.string.overridify_rescan_done))
                } else {
                    trackOperationFailed("overridify_scan", "incomplete", truth.errorMessage)
                    truth.errorMessage?.let { _messages.tryEmit(UiMessage.Raw(it)) }
                }
            } finally {
                _propTruthScanState.value = PropTruthScanUiState(isScanning = false, progress = null)
            }
        }
    }

    fun setCustomSystemProp(key: String, value: String) {
        val cleanKey = key.trim()
        if (!com.nlsound.core.audio.OverridifyAudioClassifier.isValidPropertyKey(cleanKey)) return
        val cleanValue = value.trim()
        updateDraft { cfg ->
            cfg.copy(customSystemProps = cfg.customSystemProps + (cleanKey to cleanValue))
        }
    }

    fun setCustomSystemPropsBatch(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        val valid = LinkedHashMap<String, String>()
        for ((k, v) in entries) {
            val cleanKey = k.trim()
            if (com.nlsound.core.audio.OverridifyAudioClassifier.isValidPropertyKey(cleanKey)) {
                valid[cleanKey] = v.trim()
            }
        }
        if (valid.isEmpty()) return
        updateDraft { cfg ->
            cfg.copy(customSystemProps = cfg.customSystemProps + valid)
        }
    }

    fun removeCustomSystemProp(key: String) {
        updateDraft { cfg ->
            cfg.copy(customSystemProps = cfg.customSystemProps - key)
        }
    }

    fun clearCustomSystemProps() {
        updateDraft { cfg ->
            cfg.copy(customSystemProps = emptyMap())
        }
    }

    fun exportOverridifyReportToUri(uri: Uri, reportText: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    container.appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(reportText.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open output stream")
                }
            }
            if (res.isSuccess) {
                _messages.tryEmit(UiMessage.Res(R.string.overridify_export_done))
            } else {
                res.exceptionOrNull()?.message?.let { _messages.tryEmit(UiMessage.Raw(it)) }
            }
        }
    }

    private fun runRollbackAction(
        telemetryAction: String,
        @StringRes successMessageRes: Int,
        action: suspend (AppUiState) -> ExecutionResult,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val res = action(_uiState.value)
            _uiState.update { it.copy(isApplying = false) }
            container.telemetry.track(
                "rollback_executed",
                buildMap {
                    put("action", telemetryAction)
                    put("success", res.success)
                    if (!res.success) {
                        com.nlsound.app.core.telemetry.TelemetrySanitizer.sanitizeErrorMessage(res.errorMessage)
                            ?.let { put("error", it) }
                    }
                },
                immediate = true,
            )
            if (res.success) {
                refreshHardwareAndState()
                _messages.tryEmit(UiMessage.Res(successMessageRes))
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
                    mountEnv = st.rootStatus.mountEnv,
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
        val st = _uiState.value
        if (st.isTogglingUsbMic || st.isApplying) return
        _uiState.update { it.copy(isTogglingUsbMic = true) }
        viewModelScope.launch {
            try {
                val mountEnv = st.rootStatus.mountEnv
                val target = st.activeConfig.copy(usbDacMicFix = !st.activeConfig.usbDacMicFix)
                val meta = withContext(Dispatchers.IO) { container.baselineStore.loadMeta(backend) }
                val plan = withContext(Dispatchers.Default) {
                    container.patchPlanner.buildPlan(
                        hw = st.hardware,
                        previousConfig = st.activeConfig,
                        targetConfig = target,
                        baselineMeta = meta,
                        expertMode = st.expertMode,
                        stockReader = { path -> container.baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
                        mountEnv = mountEnv,
                    )
                }
                executePlanDirectly(
                    plan = plan,
                    trigger = TransactionTrigger.USB_MIC_TILE,
                    summary = summary,
                    hotRestartAudio = mountEnv.supportsHotApplyXml || mountEnv.allowsLiveBindMount,
                )
            } finally {
                _uiState.update { it.copy(isTogglingUsbMic = false) }
            }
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
                // Immediate catch-up only if snapshot is older than 2s (avoids duplicating bootstrap diagnostics).
                val ageMs = System.currentTimeMillis() - _uiState.value.diagnostics.timestampMillis
                if (ageMs >= 2_000L) {
                    refreshLivePipelineSilently()
                }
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
        if (_uiState.value.isRestartingAudio) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestartingAudio = true) }
            try {
                val ok = container.companionManager.restartAudioStack(backend)
                _messages.tryEmit(UiMessage.Res(if (ok) R.string.msg_audio_restarted else R.string.msg_action_failed))
                delay(600L)
            } finally {
                _uiState.update { it.copy(isRestartingAudio = false) }
            }
            refreshDiagnostics()
        }
    }

    fun rebootDevice() {
        viewModelScope.launch {
            container.telemetry.flushAndAwait(1_500L)
            container.companionManager.rebootDevice(backend)
        }
    }

    fun exportSupportPack(onReady: (File) -> Unit) {
        if (_uiState.value.isExportingSupportPack) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingSupportPack = true) }
            val res = try {
                container.supportPackBuilder.build(backend, _uiState.value.hardware, dax.env)
            } finally {
                _uiState.update { it.copy(isExportingSupportPack = false) }
            }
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
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isCheckingIntegrity = true) }
            lastIntegrityCheckAtMs = System.currentTimeMillis()
            val report = withContext(Dispatchers.IO) {
                val guard = container.integrityGuard
                val manifest = guard.loadManifest(backend)
                val currentFp = backend.getProp(RootPaths.PROP_BUILD_FINGERPRINT)
                val checkOem = manifest.romFingerprint.isNotBlank() &&
                    currentFp.isNotBlank() &&
                    manifest.romFingerprint != currentFp
                val probe = backend.collectIntegrityProbe(
                    targetPaths = manifest.managedTargets.map { it.targetPath },
                    managedPropKeys = manifest.managedProps.keys.toList(),
                    checkOemStock = checkOem,
                )
                guard.verify(
                    backend = backend,
                    activeConfig = _uiState.value.activeConfig,
                    probe = probe,
                    propTruth = _uiState.value.hardware.propTruth,
                    dolbyPresentOnDevice = dax.isDolbyPresentOnDevice,
                    dolbyEffectAttached = dax.env?.health?.audioEffectAttached ?: true,
                )
            }
            if (!report.hasAlert) {
                IntegrityNotificationHelper.cancelAlert(app)
            }
            _uiState.update { it.copy(integrityReport = report, isCheckingIntegrity = false) }
            if (report.hasAlert) {
                container.telemetry.track(
                    "integrity_alert",
                    buildMap {
                        put("status", report.status.name.lowercase())
                        put("issue_count", report.activeIssues.size)
                        val kinds = report.activeIssues
                            .map { it.kind.name.lowercase() }
                            .distinct()
                            .take(6)
                            .joinToString(",")
                        if (kinds.isNotEmpty()) put("issue_kinds", kinds)
                    },
                    immediate = true,
                )
            }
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
        viewModelScope.launch(Dispatchers.IO) {
            val romFp = backend.getProp(RootPaths.PROP_BUILD_FINGERPRINT)
            container.integrityGuard.captureAndSaveManifest(
                backend = backend,
                activeConfig = _uiState.value.activeConfig,
                romFingerprint = romFp,
            )
            runIntegrityCheck(silent = true)
        }
    }

    fun repairIntegrity(strategy: RepairCulpritStrategy) {
        runIntegrityRepairAction(
            telemetryAction = "repair",
            failureMessage = "Repair failed",
            successMessage = { requiresReboot ->
                if (requiresReboot) R.string.integrity_msg_repaired_reboot else R.string.integrity_msg_repaired_ok
            },
        ) { st, bootId, romFp ->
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
    }

    fun rebaseAfterOta() {
        runIntegrityRepairAction(
            telemetryAction = "ota_rebase",
            failureMessage = "OTA rebase failed",
            successMessage = { R.string.integrity_msg_ota_rebased },
        ) { st, bootId, romFp ->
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
    }

    private fun runIntegrityRepairAction(
        telemetryAction: String,
        failureMessage: String,
        successMessage: (requiresReboot: Boolean) -> Int,
        action: suspend (AppUiState, bootId: String, romFp: String) -> IntegrityRepairResult,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRepairingIntegrity = true) }
            val st = _uiState.value
            val result = withContext(Dispatchers.IO) {
                val bootId = backend.readText(RootPaths.PROC_BOOT_ID_PATH)?.trim().orEmpty()
                val romFp = backend.getProp(RootPaths.PROP_BUILD_FINGERPRINT)
                action(st, bootId, romFp)
            }
            _uiState.update { it.copy(isRepairingIntegrity = false, showIntegritySheet = false) }
            container.telemetry.track(
                "integrity_repaired",
                buildMap {
                    put("action", telemetryAction)
                    put("success", result.success)
                    put("requires_reboot", result.requiresReboot)
                    if (!result.success) {
                        com.nlsound.app.core.telemetry.TelemetrySanitizer.sanitizeErrorMessage(result.errorMessage)
                            ?.let { put("error", it) }
                    }
                },
                immediate = true,
            )
            if (result.success) {
                IntegrityNotificationHelper.cancelAlert(app)
                clearStockFileCache()
                _messages.tryEmit(UiMessage.Res(successMessage(result.requiresReboot)))
                refreshHardwareAndState()
            } else {
                _messages.tryEmit(UiMessage.Raw(result.errorMessage ?: failureMessage))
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
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                container.integrityGuard.setForcePriorityOnBoot(backend, enabled)
            }
            runIntegrityCheck(silent = true)
        }
    }

    fun setIntegrityNotificationsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(IntegrityNotificationHelper.PREF_NOTIFICATIONS_ENABLED, enabled) }
        if (!enabled) IntegrityNotificationHelper.cancelAlert(app)
        _uiState.update { it.copy(integrityNotificationsEnabled = enabled) }
    }

    fun setTelemetryEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_ENABLED, enabled)
            putBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_DECIDED, true)
        }
        container.telemetry.setEnabled(enabled)
        _uiState.update { it.copy(telemetryEnabled = enabled) }
        if (enabled) {
            com.nlsound.app.core.telemetry.TelemetryCrashReporter.dispatchPendingCrashIfAny(
                filesDir = app.filesDir,
                tracker = container.telemetry,
            )
            if (!hasTrackedInitialSession) {
                val st = _uiState.value
                trackEnvironmentBootstrapped(
                    status = st.rootStatus,
                    hw = if (st.rootStatus.isRootGranted) st.hardware else null,
                )
            }
        }
    }

    fun setOnboardingTelemetrySelection(enabled: Boolean) {
        prefs.edit { putBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_ENABLED, enabled) }
        if (!enabled) {
            container.telemetry.setEnabled(false)
        }
        _uiState.update { it.copy(telemetryEnabled = enabled) }
    }

    fun confirmOnboardingTelemetry(enabled: Boolean) {
        prefs.edit {
            putBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_ENABLED, enabled)
            putBoolean(com.nlsound.app.AppPreferences.KEY_TELEMETRY_DECIDED, true)
        }
        container.telemetry.setEnabled(enabled)
        _uiState.update { it.copy(telemetryEnabled = enabled) }
        if (enabled) {
            com.nlsound.app.core.telemetry.TelemetryCrashReporter.dispatchPendingCrashIfAny(
                filesDir = app.filesDir,
                tracker = container.telemetry,
            )
            if (!hasTrackedInitialSession) {
                val st = _uiState.value
                trackEnvironmentBootstrapped(
                    status = st.rootStatus,
                    hw = if (st.rootStatus.isRootGranted) st.hardware else null,
                )
            }
        }
    }

    fun buildTelemetryPreviewJson(): String {
        val st = _uiState.value
        val hw = if (st.rootStatus.isRootGranted) st.hardware else null
        val props = buildEnvironmentTelemetryProps(
            status = st.rootStatus,
            hw = hw,
            activeConfig = st.activeConfig,
            hasDolbyPresent = dax.isDolbyPresentOnDevice,
            hasDolbyOverlay = dax.env?.dolbyOverlayInstalled == true,
        )
        return container.telemetry.buildPreviewJson("environment_bootstrapped", props)
    }

    private fun buildEnvironmentTelemetryProps(
        status: RootStatus,
        hw: DeviceHardwareProfile?,
        activeConfig: TweakConfig,
        hasDolbyPresent: Boolean,
        hasDolbyOverlay: Boolean,
    ): Map<String, Any?> = buildMap {
        put("root_granted", status.isRootGranted)
        put("root_manager", status.managerType.name.lowercase())
        put("mount_strategy", status.mountEnv.strategy.name.lowercase())
        put("android_sdk", Build.VERSION.SDK_INT)
        if (hw != null && status.isRootGranted) {
            val codename = hw.deviceCodename.takeIf { it.isNotBlank() && !it.equals("unknown", true) }
                ?: Build.DEVICE.orEmpty()
            if (codename.isNotBlank()) put("codename", codename)
            put("rom_family", hw.romFamily.name.lowercase())
            put(
                "soc_vendor",
                when {
                    hw.isQualcomm -> "qualcomm"
                    hw.isMtk -> "mtk"
                    else -> "other"
                },
            )
            val socPlatform = hw.socPlatform.ifBlank { hw.hardware }.trim().lowercase()
            if (socPlatform.isNotEmpty()) put("soc_platform", socPlatform.take(40))
            put(
                "hal_arch",
                when {
                    hw.inventory.resourceManagers.isNotEmpty() -> "pal"
                    hw.isMtk -> "mtk"
                    else -> "legacy_hal"
                },
            )
            put(
                "acdb_generation",
                when {
                    hw.inventory.hasLegacyAcdbFiles -> "legacy"
                    hw.inventory.hasTunableAcdbFiles -> "audioreach"
                    else -> "none"
                },
            )
            put("amp_vendor", hw.ampVendor.name.lowercase())
            hw.ampChip?.chipModel?.takeIf { it.isNotBlank() }?.let { put("amp_chip", it.take(40)) }
            put("codec_vendor", hw.codecVendor.name.lowercase())
            hw.codecChip?.chipModel?.takeIf { it.isNotBlank() }?.let { put("codec_chip", it.take(40)) }
            put("has_dolby", hasDolbyPresent)
            put("companion_installed", status.companionModuleInstalled)
            put("active_tweaks_count", activeConfig.activeCount)
            put("has_system_tweaks", activeConfig.activeCount > 0)
            put("has_acdb_tuner", activeConfig.acdbMode != AcdbModeOption.STOCK || activeConfig.acdbRecipe != null)
            put("has_amp_tuner", activeConfig.smartPaRecipe?.hasActiveOperations == true)
            put("has_dolby_overlay", hasDolbyOverlay)
            put("has_custom_props", activeConfig.customSystemProps.isNotEmpty())
        }
    }

    private fun trackEnvironmentBootstrapped(status: RootStatus, hw: DeviceHardwareProfile?) {
        if (!container.telemetry.isEnabled) return
        hasTrackedInitialSession = true
        val st = _uiState.value
        val props = buildEnvironmentTelemetryProps(
            status = status,
            hw = hw,
            activeConfig = st.activeConfig,
            hasDolbyPresent = dax.isDolbyPresentOnDevice,
            hasDolbyOverlay = dax.env?.dolbyOverlayInstalled == true,
        )
        container.telemetry.track("environment_bootstrapped", props, immediate = true)

        val watchdogReason = status.watchdogTriggeredReason
        if (!watchdogReason.isNullOrBlank()) {
            container.telemetry.track(
                "watchdog_alert",
                buildMap {
                    com.nlsound.app.core.telemetry.TelemetrySanitizer.sanitizeErrorMessage(watchdogReason)
                        ?.let { put("reason", it) }
                    put("mount_strategy", status.mountEnv.strategy.name.lowercase())
                    put("root_manager", status.managerType.name.lowercase())
                    if (hw != null) {
                        put("rom_family", hw.romFamily.name.lowercase())
                        val soc = hw.socPlatform.ifBlank { hw.hardware }.trim().lowercase()
                        if (soc.isNotEmpty()) put("soc_platform", soc.take(40))
                    }
                },
                immediate = true,
            )
        }
    }

    private fun trackOperationFailed(component: String, errorType: String, errorMessage: String?) {
        if (!container.telemetry.isEnabled) return
        val st = _uiState.value
        container.telemetry.track(
            "operation_failed",
            buildMap {
                put("component", component)
                put("error_type", errorType.take(64))
                com.nlsound.app.core.telemetry.TelemetrySanitizer.sanitizeErrorMessage(errorMessage)
                    ?.let { put("error", it) }
                put("mount_strategy", st.rootStatus.mountEnv.strategy.name.lowercase())
                val soc = st.hardware.socPlatform.ifBlank { st.hardware.hardware }.trim().lowercase()
                if (soc.isNotEmpty()) put("soc_platform", soc.take(40))
            },
            immediate = true,
        )
    }

    fun trackScreenView(screenName: String) {
        if (screenName.isBlank()) return
        com.nlsound.app.core.telemetry.TelemetryCrashReporter.recordScreen(screenName)
    }

    // --- Unified Settings ---

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit { putString("theme_mode", mode.name) }
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setThemePreset(preset: AppThemePreset) {
        prefs.edit {
            putString("theme_preset", preset.name)
            putBoolean("use_dynamic_color", preset == AppThemePreset.DYNAMIC_MONET)
        }
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean("haptics_enabled", enabled) }
        _uiState.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setExpertMode(enabled: Boolean) {
        prefs.edit { putBoolean("expert_mode", enabled) }
        dax.setExpertMode(enabled)
        _uiState.update { st ->
            val sanitizedDraft = st.draftConfig.sanitizedForHardware(st.hardware, enabled)
            st.copy(expertMode = enabled, draftConfig = sanitizedDraft)
        }
        schedulePlanRebuild()
    }

    fun setDetailedMode(enabled: Boolean) {
        prefs.edit { putBoolean("detailed_mode", enabled) }
        dax.setDetailedMode(enabled)
        _uiState.update { it.copy(detailedMode = enabled) }
    }

    fun syncLanguageTag(tag: String) {
        val resolved = resolveAppLanguageTag(tag)
        if (_uiState.value.languageTag != resolved) {
            _uiState.update { it.copy(languageTag = resolved) }
        }
    }

    fun setLanguageTag(tag: String) {
        val resolved = resolveAppLanguageTag(tag)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            prefs.edit(commit = true) { putString("language_tag", resolved) }
        }
        _uiState.update { it.copy(languageTag = resolved) }
    }

    fun setOverviewCards(cards: List<OverviewCardId>) {
        val distinct = cards.distinct()
        prefs.edit { putString("overview_cards", distinct.joinToString(",") { it.name }) }
        _uiState.update { it.copy(overviewCards = distinct) }
    }

    fun resetOverviewCards() {
        prefs.edit { remove("overview_cards") }
        _uiState.update { it.copy(overviewCards = DEFAULT_OVERVIEW_CARDS) }
    }

    fun acceptDisclaimer() {
        prefs.edit {
            putInt("disclaimer_accepted_version", CURRENT_DISCLAIMER_VERSION)
            putBoolean("onboarding_completed", true)
        }
        _uiState.update { st ->
            st.copy(
                disclaimerAcceptedVersion = CURRENT_DISCLAIMER_VERSION,
                showOnboarding = if (st.onboardingMode == OnboardingLaunchMode.DISCLAIMER_ONLY) false else st.showOnboarding,
            )
        }
    }

    fun completeOnboarding(
        applyDraft: TweakConfig? = null,
        openPlanSheet: Boolean = false,
    ) {
        if (_uiState.value.disclaimerAcceptedVersion < CURRENT_DISCLAIMER_VERSION) {
            // Mandatory safety gate: never enter MAIN before versioned disclaimer acceptance.
            return
        }
        prefs.edit { putBoolean("onboarding_completed", true) }
        if (applyDraft != null) {
            _uiState.update {
                it.copy(
                    draftConfig = applyDraft,
                    showOnboarding = false,
                    onboardingMode = OnboardingLaunchMode.REOPENED_FROM_SETTINGS,
                )
            }
            schedulePlanRebuild()
            if (openPlanSheet) {
                openPlanReviewSheet()
            }
        } else {
            _uiState.update {
                it.copy(
                    showOnboarding = false,
                    onboardingMode = OnboardingLaunchMode.REOPENED_FROM_SETTINGS,
                )
            }
        }
    }

    fun openOnboarding() {
        _uiState.update { st ->
            st.copy(
                showOnboarding = true,
                onboardingMode = if (st.disclaimerAcceptedVersion < CURRENT_DISCLAIMER_VERSION) {
                    OnboardingLaunchMode.DISCLAIMER_ONLY
                } else {
                    OnboardingLaunchMode.REOPENED_FROM_SETTINGS
                },
            )
        }
    }

    fun inspectTweak(tweakId: TweakInspectId) {
        inspectTweakJob?.cancel()
        val st = _uiState.value
        val activeFlag = isTweakFlagActive(st.activeConfig, tweakId)
        val draftFlag = isTweakFlagActive(st.draftConfig, tweakId)
        _uiState.update {
            it.copy(
                inspectedTweak = TweakInspectionState(
                    tweakId = tweakId,
                    isLoading = true,
                    isActiveInSystem = activeFlag,
                    isEnabledInDraft = draftFlag,
                    plan = null,
                ),
            )
        }
        inspectTweakJob = viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) { container.baselineStore.loadMeta(backend) }
            val isolatedTarget = buildIsolatedTweakTarget(tweakId).sanitizedForHardware(st.hardware, expertMode = true)
            val plan = withContext(Dispatchers.Default) {
                container.patchPlanner.buildPlan(
                    hw = st.hardware,
                    previousConfig = TweakConfig(),
                    targetConfig = isolatedTarget,
                    baselineMeta = meta,
                    expertMode = true,
                    prePatchedAcdbFiles = emptyMap(),
                    stockReader = ::readCachedStockBytes,
                    sysfsReader = { path -> backend.readText(path) },
                    mountEnv = st.rootStatus.mountEnv,
                )
            }
            _uiState.update { cur ->
                val curInspect = cur.inspectedTweak
                if (curInspect?.tweakId != tweakId) cur
                else cur.copy(
                    inspectedTweak = curInspect.copy(
                        isLoading = false,
                        isActiveInSystem = isTweakFlagActive(cur.activeConfig, tweakId),
                        isEnabledInDraft = isTweakFlagActive(cur.draftConfig, tweakId),
                        plan = plan,
                    ),
                )
            }
        }
    }

    fun closeTweakInspector() {
        inspectTweakJob?.cancel()
        _uiState.update { it.copy(inspectedTweak = null) }
    }

    fun toggleInspectedTweak(tweakId: TweakInspectId) {
        val nextEnabled = !isTweakFlagActive(_uiState.value.draftConfig, tweakId)
        updateDraft { cfg -> applyTweakFlag(cfg, tweakId, nextEnabled) }
        _uiState.update { cur ->
            val curInspect = cur.inspectedTweak
            if (curInspect?.tweakId != tweakId) cur
            else cur.copy(
                inspectedTweak = curInspect.copy(
                    isEnabledInDraft = isTweakFlagActive(cur.draftConfig, tweakId),
                ),
            )
        }
    }

    private data class TweakFlag(
        val get: (TweakConfig) -> Boolean,
        val update: (TweakConfig, Boolean) -> TweakConfig,
    )

    private fun tweakFlag(id: TweakInspectId): TweakFlag = when (id) {
        TweakInspectId.DRC_LIMITERS -> TweakFlag({ it.disableLimitersAndDrc }, { cfg, on -> cfg.copy(disableLimitersAndDrc = on) })
        TweakInspectId.SAFE_VOLUME_AAC_DRC -> TweakFlag({ it.bypassSafeVolumeAndAacDrc }, { cfg, on -> cfg.copy(bypassSafeVolumeAndAacDrc = on) })
        TweakInspectId.PAL_POWER_THROTTLING -> TweakFlag({ it.disablePalPowerThrottling }, { cfg, on -> cfg.copy(disablePalPowerThrottling = on) })
        TweakInspectId.HAL_HIFI_OFFLOAD -> TweakFlag({ it.enableHalHifiAndOffload }, { cfg, on -> cfg.copy(enableHalHifiAndOffload = on) })
        TweakInspectId.HPF_4HZ -> TweakFlag({ it.headphoneHpf4Hz }, { cfg, on -> cfg.copy(headphoneHpf4Hz = on) })
        TweakInspectId.HEADPHONE_ANALOG_HIFI -> TweakFlag({ it.headphoneAnalogHifi }, { cfg, on -> cfg.copy(headphoneAnalogHifi = on) })
        TweakInspectId.BLUETOOTH_OPTIMIZATION -> TweakFlag({ it.bluetoothOptimization }, { cfg, on -> cfg.copy(bluetoothOptimization = on) })
        TweakInspectId.USB_DAC_MIC_FIX -> TweakFlag({ it.usbDacMicFix }, { cfg, on -> cfg.copy(usbDacMicFix = on) })
        TweakInspectId.DISABLE_SPATIALIZER -> TweakFlag(
            { it.effectiveDisableSpatializer },
            { cfg, on ->
                cfg.copy(
                    disableSpatializer = on,
                    effectsPolicy = if (!on && cfg.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else cfg.effectsPolicy,
                )
            },
        )
        TweakInspectId.DISABLE_OEM_EFFECTS -> TweakFlag(
            { it.effectiveDisableOemEffects },
            { cfg, on ->
                cfg.copy(
                    disableOemEffects = on,
                    effectsPolicy = if (!on && cfg.effectsPolicy == EffectsPolicyOption.PARTIAL) EffectsPolicyOption.STOCK else cfg.effectsPolicy,
                )
            },
        )
        TweakInspectId.AAUDIO_MMAP -> TweakFlag({ it.aaudioMmapLowLatency }, { cfg, on -> cfg.copy(aaudioMmapLowLatency = on) })
        TweakInspectId.HIFI_DIRECT_PATH -> TweakFlag({ it.hifiDirectPathProps }, { cfg, on -> cfg.copy(hifiDirectPathProps = on) })
        TweakInspectId.DIRECT_PCM_ROUTING -> TweakFlag({ it.directPcmRouting }, { cfg, on -> cfg.copy(directPcmRouting = on) })
        TweakInspectId.DISABLE_ALL_EFFECTS -> TweakFlag(
            { it.isDisableAllEffects },
            { cfg, on -> cfg.copy(effectsPolicy = if (on) EffectsPolicyOption.DISABLE_ALL else EffectsPolicyOption.STOCK) },
        )
        TweakInspectId.BUILDPROP_RESAMPLER -> TweakFlag({ it.buildPropEngineTweaks }, { cfg, on -> cfg.copy(buildPropEngineTweaks = on) })
        TweakInspectId.HARDWARE_TINYMIX -> TweakFlag({ it.hardwareTinymixTweaks }, { cfg, on -> cfg.copy(hardwareTinymixTweaks = on) })
        TweakInspectId.VENDOR_FEATURES -> TweakFlag({ it.unlockVendorFeatures }, { cfg, on -> cfg.copy(unlockVendorFeatures = on) })
    }

    private fun isTweakFlagActive(cfg: TweakConfig, id: TweakInspectId): Boolean = tweakFlag(id).get(cfg)

    private fun buildIsolatedTweakTarget(id: TweakInspectId): TweakConfig =
        applyTweakFlag(TweakConfig(), id, true)

    private val _tinymixState = MutableStateFlow(
        TinymixManagerUiState(
            favorites = prefs.getStringSet("tinymix_favorites", emptySet())?.toSet().orEmpty(),
        ),
    )
    val tinymixState: StateFlow<TinymixManagerUiState> = _tinymixState.asStateFlow()

    fun openTinymixManager() {
        val primaryCard = _uiState.value.hardware.activeAlsaCardId.toIntOrNull() ?: 0
        refreshTinymixControls(cardId = primaryCard)
    }

    fun selectTinymixCard(cardId: Int) {
        if (_tinymixState.value.selectedCardId == cardId && _tinymixState.value.controls.isNotEmpty()) return
        refreshTinymixControls(cardId = cardId)
    }

    fun refreshTinymixControls(cardId: Int? = null) {
        val targetCard = cardId ?: _tinymixState.value.selectedCardId
        _tinymixState.update { it.copy(isLoading = true, selectedCardId = targetCard, errorMessage = null) }
        viewModelScope.launch {
            val cards = withContext(Dispatchers.IO) { backend.listAlsaSoundCards() }
            val resolvedCard = when {
                cards.any { it.cardId == targetCard } -> targetCard
                cards.isNotEmpty() -> cards.first().cardId
                else -> targetCard
            }
            val controls = withContext(Dispatchers.IO) { backend.readLiveAlsaControls(resolvedCard) }
            val persistedAlsaStock = withContext(Dispatchers.IO) {
                container.baselineStore.loadMeta(backend).originalAlsa
            }
            _tinymixState.update { prev ->
                val newBaselines = prev.sessionBaselines.toMutableMap()
                for (c in controls) {
                    val key = prev.keyFor(resolvedCard, c.name)
                    val goldenStock = persistedAlsaStock[c.name]?.takeIf { it.isNotBlank() }
                    when {
                        goldenStock != null -> newBaselines[key] = goldenStock
                        !newBaselines.containsKey(key) -> newBaselines[key] = c.currentValue
                    }
                }
                val remainingDeferred = prev.deferredModuleEdits.filterNot { (k, v) ->
                    val ctrl = controls.firstOrNull { prev.keyFor(resolvedCard, it.name) == k }
                    ctrl != null && alsaValuesEquivalent(ctrl.type, ctrl.currentValue, v)
                }
                val remainingReasons = prev.deferredReasons.filterKeys { it in remainingDeferred }
                prev.copy(
                    isLoading = false,
                    cards = cards,
                    selectedCardId = resolvedCard,
                    controls = controls,
                    sessionBaselines = newBaselines,
                    deferredModuleEdits = remainingDeferred,
                    deferredReasons = remainingReasons,
                    errorMessage = if (controls.isEmpty()) "No ALSA controls returned" else null,
                )
            }
        }
    }

    private fun alsaValuesEquivalent(type: AlsaControlType, actual: String, expected: String): Boolean {
        val a = actual.trim()
        val e = expected.trim()
        if (a.equals(e, ignoreCase = true)) return true
        return when (type) {
            AlsaControlType.BOOL -> {
                val ab = TinymixParser.parseBool(a)
                val eb = TinymixParser.parseBool(e)
                ab == eb
            }
            AlsaControlType.INT -> {
                val al = a.split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
                val el = e.split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
                al.isNotEmpty() && el.isNotEmpty() &&
                    (al == el || (el.size == 1 && al.all { it == el[0] }))
            }
            else -> false
        }
    }

    fun writeTinymixControlLive(control: AlsaControlInfo, newValue: String) {
        val cardId = _tinymixState.value.selectedCardId
        val key = _tinymixState.value.keyFor(cardId, control.name)
        val trimmed = newValue.trim()
        if (trimmed.isEmpty()) return
        val preWriteStock = _tinymixState.value.sessionBaselines[key] ?: control.currentValue
        _tinymixState.update { prev ->
            val baselines = prev.sessionBaselines.toMutableMap()
            if (!baselines.containsKey(key)) baselines[key] = preWriteStock
            prev.copy(writingControlKey = key, sessionBaselines = baselines, errorMessage = null)
        }
        viewModelScope.launch {
            // Persist Golden Stock ALSA baseline BEFORE the first write so reboots never mistake
            // a user-applied value for factory stock.
            val goldenBaseline = withContext(Dispatchers.IO) {
                container.baselineStore.ensureAlsaBaseline(backend, control.name, preWriteStock)
            }
            val res = withContext(Dispatchers.IO) {
                backend.writeLiveAlsaControl(
                    cardId = cardId,
                    controlId = if (control.fromKernelIoctl) control.id else -1,
                    controlName = control.name,
                    value = trimmed,
                )
            }
            val effectiveBaseline = goldenBaseline.ifBlank { preWriteStock }
            val matchesStock = alsaValuesEquivalent(control.type, trimmed, effectiveBaseline)

            if (res.ok) {
                val verified = res.verifiedValue.ifBlank { trimmed }
                val appliedLive = alsaValuesEquivalent(control.type, verified, trimmed)
                _tinymixState.update { prev ->
                    val newBaselines = prev.sessionBaselines.toMutableMap()
                    newBaselines[key] = effectiveBaseline
                    val newModified = prev.liveModified.toMutableMap()
                    val newDeferred = prev.deferredModuleEdits.toMutableMap()
                    val newReasons = prev.deferredReasons.toMutableMap()
                    if (appliedLive) {
                        newDeferred.remove(key)
                        newReasons.remove(key)
                        if (alsaValuesEquivalent(control.type, verified, effectiveBaseline)) {
                            newModified.remove(key)
                        } else {
                            newModified[key] = verified
                        }
                    } else {
                        // Driver accepted ioctl without changing live readback (takes effect on HAL restart/boot).
                        newModified.remove(key)
                        if (matchesStock) {
                            newDeferred.remove(key)
                            newReasons.remove(key)
                        } else {
                            newDeferred[key] = trimmed
                            newReasons[key] = "HAL_RESTART"
                        }
                    }
                    prev.copy(
                        writingControlKey = null,
                        controls = prev.controls.map {
                            if (it.id == control.id && it.name == control.name) it.copy(currentValue = verified) else it
                        },
                        sessionBaselines = newBaselines,
                        liveModified = newModified,
                        deferredModuleEdits = newDeferred,
                        deferredReasons = newReasons,
                    )
                }
                if (!appliedLive && !matchesStock) {
                    _messages.emit(
                        UiMessage.Res(
                            R.string.tinymix_mgr_deferred_toast,
                            listOf(control.name, "HAL_RESTART"),
                        ),
                    )
                }
            } else {
                // Kernel rejected live ioctl (e.g. EINVAL=22 when DSP/SmartPA is idle, or EBUSY=16).
                // Never soft-lock the user: queue the chosen value for module/HAL apply instead!
                _tinymixState.update { prev ->
                    val newBaselines = prev.sessionBaselines.toMutableMap()
                    newBaselines[key] = effectiveBaseline
                    val newModified = prev.liveModified.toMutableMap()
                    val newDeferred = prev.deferredModuleEdits.toMutableMap()
                    val newReasons = prev.deferredReasons.toMutableMap()
                    newModified.remove(key)
                    if (matchesStock) {
                        newDeferred.remove(key)
                        newReasons.remove(key)
                    } else {
                        newDeferred[key] = trimmed
                        newReasons[key] = res.errorMessage
                    }
                    prev.copy(
                        writingControlKey = null,
                        sessionBaselines = newBaselines,
                        liveModified = newModified,
                        deferredModuleEdits = newDeferred,
                        deferredReasons = newReasons,
                        errorMessage = null,
                    )
                }
                if (!matchesStock) {
                    _messages.emit(
                        UiMessage.Res(
                            R.string.tinymix_mgr_deferred_toast,
                            listOf(control.name, res.errorMessage),
                        ),
                    )
                }
            }
        }
    }

    fun restoreTinymixControlToBaseline(control: AlsaControlInfo) {
        val cardId = _tinymixState.value.selectedCardId
        val key = _tinymixState.value.keyFor(cardId, control.name)
        val baseline = _tinymixState.value.sessionBaselines[key]
        _tinymixState.update { prev ->
            prev.copy(
                deferredModuleEdits = prev.deferredModuleEdits - key,
                deferredReasons = prev.deferredReasons - key,
                liveModified = prev.liveModified - key,
            )
        }
        updateDraft { cfg ->
            cfg.copy(customTinymixRules = cfg.customTinymixRules.filterNot { it.cardId == cardId && it.control == control.name })
        }
        if (!baseline.isNullOrBlank() && !alsaValuesEquivalent(control.type, control.currentValue, baseline)) {
            writeTinymixControlLive(control, baseline)
        }
    }

    fun toggleTinymixFavorite(controlName: String) {
        _tinymixState.update { prev ->
            val updated = prev.favorites.toMutableSet()
            if (!updated.add(controlName)) updated.remove(controlName)
            prefs.edit().putStringSet("tinymix_favorites", updated).apply()
            prev.copy(favorites = updated)
        }
    }

    fun togglePinTinymixRule(cardId: Int, controlName: String, value: String) {
        updateDraft { cfg ->
            val exists = cfg.customTinymixRules.any { it.cardId == cardId && it.control == controlName && it.value == value }
            val next = if (exists) {
                cfg.customTinymixRules.filterNot { it.cardId == cardId && it.control == controlName }
            } else {
                cfg.customTinymixRules.filterNot { it.cardId == cardId && it.control == controlName } +
                    TinymixRule(control = controlName, value = value, cardId = cardId)
            }
            cfg.copy(customTinymixRules = next)
        }
    }

    fun stageAllLiveTinymixChangesToModule() {
        val st = _tinymixState.value
        val mods = st.liveModified + st.deferredModuleEdits
        if (mods.isNotEmpty()) {
            updateDraft { cfg ->
                val map = cfg.customTinymixRules.associateBy { it.cardId to it.control }.toMutableMap()
                for ((key, value) in mods) {
                    val cardId = key.substringBefore(':').toIntOrNull() ?: continue
                    val name = key.substringAfter(':')
                    if (name.isNotBlank() && value.isNotBlank()) {
                        map[cardId to name] = TinymixRule(control = name, value = value, cardId = cardId)
                    }
                }
                cfg.copy(customTinymixRules = map.values.toList())
            }
        }
        openPlanReviewSheet()
    }

    fun clearCustomTinymixRules(restoreLive: Boolean = true) {
        val state = _tinymixState.value
        _tinymixState.update {
            it.copy(
                deferredModuleEdits = emptyMap(),
                deferredReasons = emptyMap(),
            )
        }
        if (restoreLive && state.liveModified.isNotEmpty()) {
            val targets = state.liveModified.keys.toList()
            viewModelScope.launch {
                for (key in targets) {
                    val cardId = key.substringBefore(':').toIntOrNull() ?: continue
                    val name = key.substringAfter(':')
                    val baseline = state.sessionBaselines[key] ?: continue
                    withContext(Dispatchers.IO) {
                        backend.writeLiveAlsaControl(cardId, -1, name, baseline)
                    }
                }
                refreshTinymixControls(state.selectedCardId)
                _tinymixState.update { it.copy(liveModified = emptyMap()) }
            }
        }
        updateDraft { it.copy(customTinymixRules = emptyList()) }
    }

    // ========================================================================
    // Stage 5: Friendly ACDB Visual Tuner state & stock inspection
    // ========================================================================

    private val _acdbTunerState = MutableStateFlow(AcdbTunerUiState())
    val acdbTunerState: StateFlow<AcdbTunerUiState> = _acdbTunerState.asStateFlow()

    private var acdbTunerLoadJob: Job? = null
    private var cachedAcdbWorkspaceKey: Pair<List<String>, Boolean>? = null

    fun openAcdbTuner(forceReload: Boolean = false) {
        val st = _uiState.value
        val inv = st.hardware.inventory
        val tunablePaths = inv.acdbFiles.filter { it.endsWith(".acdb", ignoreCase = true) }
        val propTruth = st.hardware.propTruth
        val workspaceCacheKey = tunablePaths to (propTruth?.isComplete == true)
        val currentBundle = AcdbTunerRecipeCodec.fromRecipe(st.draftConfig.acdbRecipe)

        val existingWs = _acdbTunerState.value.workspace
        if (!forceReload && existingWs != null && cachedAcdbWorkspaceKey == workspaceCacheKey) {
            _acdbTunerState.update { cur ->
                val tract = if (existingWs.tracts[cur.selectedTract]?.hasAnyDsp == true) {
                    cur.selectedTract
                } else {
                    existingWs.defaultTract
                }
                cur.copy(
                    isLoading = false,
                    selectedTract = tract,
                    draftBundle = currentBundle,
                    errorMessage = null,
                )
            }
            return
        }

        acdbTunerLoadJob?.cancel()
        _acdbTunerState.update {
            it.copy(
                isLoading = true,
                draftBundle = currentBundle,
                errorMessage = null,
            )
        }

        acdbTunerLoadJob = viewModelScope.launch {
            try {
                if (tunablePaths.isEmpty()) {
                    _acdbTunerState.update {
                        it.copy(isLoading = false, workspace = null, errorMessage = null)
                    }
                    return@launch
                }

                val kvhTexts = mutableListOf<String>()
                val usecaseKvTexts = mutableListOf<String>()
                for (kvPath in inv.kvManagerXmls) {
                    val txt = readCachedStockBytes(kvPath)?.toString(Charsets.UTF_8) ?: continue
                    if (kvPath.contains("usecase", ignoreCase = true)) {
                        usecaseKvTexts += txt
                    } else {
                        kvhTexts += txt
                    }
                }
                for (rmPath in inv.resourceManagers) {
                    val txt = readCachedStockBytes(rmPath)?.toString(Charsets.UTF_8) ?: continue
                    usecaseKvTexts += txt
                }
                val platformTexts = inv.platformInfos.mapNotNull { p ->
                    readCachedStockBytes(p)?.toString(Charsets.UTF_8)
                }
                val stockFiles = LinkedHashMap<String, ByteArray>()
                for (acdbPath in tunablePaths) {
                    val bytes = readCachedStockBytes(acdbPath) ?: continue
                    stockFiles[acdbPath] = bytes
                }

                val liveMicProps = withContext(Dispatchers.IO) {
                    val map = LinkedHashMap<String, String>()
                    for (key in com.nlsound.core.audio.acdb.tuner.AcdbMicHardwareTruth.TRACKED_PROP_KEYS) {
                        val value = runSuspendCatching { backend.getProp(key) }.getOrDefault("").trim()
                        if (value.isNotEmpty()) map[key] = value
                    }
                    map
                }

                val workspace = withContext(Dispatchers.Default) {
                    val arDict = AcdbContainerParser.buildAudioReachDictionary(
                        kvh2XmlTexts = kvhTexts,
                        usecaseKvXmlTexts = usecaseKvTexts,
                    )
                    val legDict = AcdbContainerParser.buildLegacyDictionary(platformTexts)
                    val micTruth = com.nlsound.core.audio.acdb.tuner.AcdbMicHardwareTruth.fromOverridify(
                        propTruth = propTruth,
                        liveProps = liveMicProps,
                        legacyDictionary = legDict,
                    )
                    AcdbTunerInspector.inspectFiles(
                        stockFiles = stockFiles,
                        audioReachDictionary = arDict,
                        legacyDictionary = legDict,
                        micHardwareTruth = micTruth,
                    )
                }

                cachedAcdbWorkspaceKey = workspaceCacheKey
                _acdbTunerState.update { cur ->
                    val tract = if (workspace.tracts[cur.selectedTract]?.hasAnyDsp == true) {
                        cur.selectedTract
                    } else {
                        workspace.defaultTract
                    }
                    val hasGlobal = workspace.globalResampler != null ||
                        workspace.sharedStreamPp?.let { it.hasDeepBufferControls || it.hasOffloadEffects } == true
                    cur.copy(
                        isLoading = false,
                        workspace = workspace,
                        selectedTract = tract,
                        isGlobalTabSelected = cur.isGlobalTabSelected && hasGlobal,
                        selectedMbdrcBandIndex = 0,
                        selectedEqBandIndex = currentBundle.tractDraft(tract).eqBands.indices.firstOrNull(),
                        selectedSharedEqBandIndex = currentBundle.sharedStreamDraft.eqBands.indices.firstOrNull(),
                        draftBundle = currentBundle,
                        errorMessage = workspace.warnings.firstOrNull(),
                    )
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                trackOperationFailed("acdb_tuner_load", t.javaClass.simpleName, t.message)
                _acdbTunerState.update {
                    it.copy(isLoading = false, errorMessage = t.message ?: t.javaClass.simpleName)
                }
            }
        }
    }

    fun selectAcdbTunerTract(tract: AcdbTractCategory) {
        _acdbTunerState.update { cur ->
            val eqCount = cur.draftBundle.tractDraft(tract).eqBands.size
            cur.copy(
                selectedTract = tract,
                isGlobalTabSelected = false,
                selectedMbdrcBandIndex = 0,
                selectedEqBandIndex = if (eqCount > 0) 0 else null,
            )
        }
    }

    fun selectAcdbTunerGlobalTab() {
        _acdbTunerState.update { cur ->
            cur.copy(isGlobalTabSelected = true)
        }
    }

    fun selectAcdbTunerChannel(scope: AcdbChannelScope) {
        updateAcdbTractDraft { it.copy(channelScope = scope) }
    }

    fun selectAcdbMbdrcBand(bandIndex: Int) {
        _acdbTunerState.update { it.copy(selectedMbdrcBandIndex = bandIndex.coerceAtLeast(0)) }
    }

    fun selectAcdbEqBand(bandIndex: Int?) {
        _acdbTunerState.update { it.copy(selectedEqBandIndex = bandIndex) }
    }

    fun selectAcdbSharedEqBand(bandIndex: Int?) {
        _acdbTunerState.update { it.copy(selectedSharedEqBandIndex = bandIndex) }
    }

    fun updateAcdbTractDraft(update: (AcdbTractTunerDraft) -> AcdbTractTunerDraft) {
        var nextBundle: AcdbTunerDraftBundle? = null
        _acdbTunerState.update { cur ->
            val updated = cur.draftBundle.withTract(cur.selectedTract, update)
            nextBundle = updated
            val eqSize = updated.tractDraft(cur.selectedTract).eqBands.size
            val nextSelEq = cur.selectedEqBandIndex?.takeIf { it in 0 until eqSize }
                ?: if (eqSize > 0) 0 else null
            cur.copy(draftBundle = updated, selectedEqBandIndex = nextSelEq)
        }
        nextBundle?.let(::commitAcdbBundleToDraft)
    }

    fun updateAcdbSharedStreamDraft(
        update: (com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft) -> com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft,
    ) {
        var nextBundle: AcdbTunerDraftBundle? = null
        _acdbTunerState.update { cur ->
            val updated = cur.draftBundle.withSharedStreamDraft(update)
            nextBundle = updated
            val eqSize = updated.sharedStreamDraft.eqBands.size
            val nextSelShared = cur.selectedSharedEqBandIndex?.takeIf { it in 0 until eqSize }
                ?: if (eqSize > 0) 0 else null
            cur.copy(draftBundle = updated, selectedSharedEqBandIndex = nextSelShared)
        }
        nextBundle?.let(::commitAcdbBundleToDraft)
    }

    fun selectAcdbGlobalResamplerPreset(
        preset: com.nlsound.core.audio.acdb.tuner.AcdbGlobalResamplerPreset?,
    ) {
        var nextBundle: AcdbTunerDraftBundle? = null
        _acdbTunerState.update { cur ->
            val updated = cur.draftBundle.withGlobalResamplerPreset(preset)
            nextBundle = updated
            cur.copy(draftBundle = updated)
        }
        nextBundle?.let(::commitAcdbBundleToDraft)
    }

    fun selectAcdbOemCloneProfile(option: com.nlsound.core.audio.acdb.tuner.AcdbOemCloneProfileOption?) {
        var nextBundle: AcdbTunerDraftBundle? = null
        _acdbTunerState.update { cur ->
            val updated = cur.draftBundle.withOemCloneProfile(cur.selectedTract, option)
            nextBundle = updated
            cur.copy(draftBundle = updated)
        }
        nextBundle?.let(::commitAcdbBundleToDraft)
    }

    fun resetAcdbTunerTract() {
        var nextBundle: AcdbTunerDraftBundle? = null
        _acdbTunerState.update { cur ->
            if (cur.isGlobalTabSelected) {
                val updated = cur.draftBundle
                    .withGlobalResamplerPreset(null)
                    .withSharedStreamDraft { com.nlsound.core.audio.acdb.tuner.AcdbSharedStreamPpDraft() }
                nextBundle = updated
                cur.copy(draftBundle = updated, selectedSharedEqBandIndex = null)
            } else {
                val updated = cur.draftBundle
                    .withTract(cur.selectedTract) { AcdbTractTunerDraft(tract = cur.selectedTract) }
                    .withOemCloneProfile(cur.selectedTract, null)
                nextBundle = updated
                cur.copy(draftBundle = updated, selectedEqBandIndex = null)
            }
        }
        nextBundle?.let(::commitAcdbBundleToDraft)
        if (!_acdbTunerState.value.isGlobalTabSelected &&
            _acdbTunerState.value.selectedTract == AcdbTractCategory.SPEAKER
        ) {
            clearAcdbSmartPaOps()
        }
    }

    fun resetAcdbTunerAll() {
        val preserved = _acdbTunerState.value.draftBundle.preservedExtraOperations
            .filterNot { it.id.startsWith(AcdbTunerRecipeCodec.OEM_CLONE_ID_PREFIX) }
        val cleared = AcdbTunerDraftBundle(preservedExtraOperations = preserved)
        _acdbTunerState.update {
            it.copy(
                draftBundle = cleared,
                selectedEqBandIndex = null,
                selectedSharedEqBandIndex = null,
            )
        }
        commitAcdbBundleToDraft(cleared)
        clearAcdbSmartPaOps()
    }

    private fun clearAcdbSmartPaOps() {
        val cur = _uiState.value.draftConfig.smartPaRecipe ?: return
        val kept = cur.binaryOps.filterNot { it.targetPath.endsWith(".acdb", ignoreCase = true) }
        val next = cur.copy(binaryOps = kept).normalized()
        updateDraft { it.copy(smartPaRecipe = next.takeIf { r -> r.hasActiveOperations }) }
    }

    // ========================================================================
    // SmartPA Unified Amplifier Tuner state & live/firmware actions
    // ========================================================================

    private val _ampTunerState = MutableStateFlow(com.nlsound.app.ui.state.AmpTunerUiState())
    val ampTunerState: StateFlow<com.nlsound.app.ui.state.AmpTunerUiState> = _ampTunerState.asStateFlow()

    private var ampTunerLoadJob: Job? = null

    fun openAmpTuner(forceReload: Boolean = false) {
        val existing = _ampTunerState.value.workspace
        if (!forceReload && existing != null) {
            return
        }
        ampTunerLoadJob?.cancel()
        _ampTunerState.update { it.copy(isLoading = true, errorMessage = null, liveStatusMessage = null) }
        ampTunerLoadJob = viewModelScope.launch {
            try {
                val st = _uiState.value
                val inv = st.hardware.inventory
                val probe = withContext(Dispatchers.IO) { backend.probeSmartPaRuntime(cardId = 0) }
                val allFwPaths = (inv.allSmartPaFirmwares + probe.firmwarePaths).distinct().sorted()
                val mergedProbe = probe.copy(firmwarePaths = allFwPaths)
                val stockFiles = LinkedHashMap<String, ByteArray>()
                for (path in allFwPaths) {
                    val bytes = readCachedStockBytes(path) ?: continue
                    stockFiles[path] = bytes
                }
                val workspace = withContext(Dispatchers.Default) {
                    com.nlsound.core.smartpa.adapter.AmpEngineRegistry.inspectWorkspace(mergedProbe, stockFiles)
                }
                val hasAcdbSmartPa = if (_acdbTunerState.value.workspace?.tracts?.get(AcdbTractCategory.SPEAKER)?.vendorSmartPaDsp != null) {
                    true
                } else if (inv.acdbFiles.isNotEmpty()) {
                    val acdbStock = LinkedHashMap<String, ByteArray>()
                    for (acdbPath in inv.acdbFiles.filter { it.endsWith(".acdb", ignoreCase = true) }) {
                        val bytes = readCachedStockBytes(acdbPath) ?: continue
                        acdbStock[acdbPath] = bytes
                    }
                    withContext(Dispatchers.Default) {
                        val base = com.nlsound.core.smartpa.model.AmpWorkspaceSnapshot(
                            family = com.nlsound.core.smartpa.model.AmpFamily.UNKNOWN,
                        )
                        val tfa = com.nlsound.core.audio.acdb.tfa.AcdbTfaSpeakerBoostBridge.enrichWorkspaceWithAcdbTfaDsp(base, acdbStock)
                        val aw = com.nlsound.core.audio.acdb.awinic.AcdbAwinicSktuneBridge.enrichWorkspaceWithAcdbAwinicSktune(tfa, acdbStock)
                        aw.dspEqBanks.isNotEmpty() || aw.speakerProtBlocks.isNotEmpty() ||
                            aw.dspModuleToggles.isNotEmpty() || aw.postEffectProfiles.isNotEmpty()
                    }
                } else {
                    false
                }
                _ampTunerState.update { cur ->
                    val defaultProfile = workspace.profiles
                        .firstOrNull { it.name.equals("speaker", ignoreCase = true) || it.name.equals("music", ignoreCase = true) }?.name
                        ?: workspace.profiles.firstOrNull { !it.isServiceOrTest }?.name
                        ?: workspace.profiles.firstOrNull()?.name.orEmpty()
                    val profile = if (cur.selectedProfileName.isNotBlank() &&
                        workspace.profiles.any { it.name == cur.selectedProfileName }
                    ) {
                        cur.selectedProfileName
                    } else {
                        defaultProfile
                    }
                    cur.copy(
                        isLoading = false,
                        workspace = workspace,
                        hasAcdbSmartPaDsp = hasAcdbSmartPa,
                        selectedProfileName = profile,
                        errorMessage = null,
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                _ampTunerState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "SmartPA probe failed",
                    )
                }
            }
        }
    }

    fun selectAmpProfile(profileName: String) {
        _ampTunerState.update { it.copy(selectedProfileName = profileName) }
    }

    fun selectAmpChip(chipIndex: Int?) {
        _ampTunerState.update { it.copy(selectedChipIndex = chipIndex) }
    }

    fun updateAmpFirmwareParam(
        param: com.nlsound.core.smartpa.model.AmpTunableParam,
        newValue: String,
    ) {
        val targetPath = param.sourceFilePath ?: return
        val ws = _ampTunerState.value.workspace ?: return
        val keyPart = param.id.substringAfterLast(":@")
        val opKey = "@$keyPart"
        val intVal = when (param.valueType) {
            com.nlsound.core.smartpa.model.AmpControlValueType.BOOL ->
                if (newValue == "1" || newValue.equals("true", ignoreCase = true)) 1L else 0L
            com.nlsound.core.smartpa.model.AmpControlValueType.ENUM -> {
                val idx = param.enumOptions.indexOf(newValue)
                if (idx >= 0) idx.toLong() else newValue.toLongOrNull()
            }
            else -> newValue.toLongOrNull()
        } ?: return

        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = ws.family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == param.id }
        val updatedOps = if (newValue == param.stockValue) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = param.id,
                targetPath = targetPath,
                family = ws.family,
                profileName = param.profileName,
                chipIndex = param.chipIndex,
                kind = if (ws.family == com.nlsound.core.smartpa.model.AmpFamily.CIRRUS_CS35L) {
                    com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM
                } else {
                    com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_BITFIELD
                },
                key = opKey,
                intValue = intVal,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpMonitorFlag(
        profile: com.nlsound.core.smartpa.model.AmpMonitorProfile,
        bitIndex: Int,
        enabled: Boolean,
        stockEnabled: Boolean,
    ) {
        val ws = _ampTunerState.value.workspace ?: return
        val opId = "${profile.id}:flag:$bitIndex"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = ws.family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updated = if (enabled == stockEnabled) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = profile.sourcePath,
                family = ws.family,
                chipIndex = profile.chipIndex,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_MONITOR_TABLE,
                key = "@${profile.sectionIndex}:flag:$bitIndex",
                intValue = if (enabled) 1L else 0L,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updated).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpMonitorZoneField(
        profile: com.nlsound.core.smartpa.model.AmpMonitorProfile,
        isTemp: Boolean,
        zoneIndex: Int,
        field: String,
        newRawValue: Int,
        stockRawValue: Int,
    ) {
        val ws = _ampTunerState.value.workspace ?: return
        val table = if (isTemp) "temp" else "vol"
        val opId = "${profile.id}:zone:$table:$zoneIndex:$field"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = ws.family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updated = if (newRawValue == stockRawValue) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = profile.sourcePath,
                family = ws.family,
                chipIndex = profile.chipIndex,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_MONITOR_TABLE,
                key = "@${profile.sectionIndex}:zone:$table:$zoneIndex:$field",
                intValue = newRawValue.toLong(),
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updated).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpLiveParam(
        param: com.nlsound.core.smartpa.model.AmpTunableParam,
        newValue: String,
    ) {
        val ws = _ampTunerState.value.workspace ?: return
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = ws.family)
        val nextRecipe = when {
            !param.alsaControlName.isNullOrBlank() -> {
                val ctlName = param.alsaControlName!!
                val filtered = curRecipe.liveControls.filterNot { it.controlName == ctlName }
                val updated = if (newValue == param.stockValue) {
                    filtered
                } else {
                    filtered + com.nlsound.core.smartpa.recipe.AmpLiveControlOverride(
                        controlName = ctlName,
                        cardId = 0,
                        value = newValue,
                        persistInService = true,
                    )
                }
                curRecipe.copy(liveControls = updated)
            }
            !param.sysfsPath.isNullOrBlank() -> {
                val path = param.sysfsPath!!
                val filtered = curRecipe.sysfsOverrides.filterNot { it.path == path }
                val updated = if (newValue == param.stockValue) {
                    filtered
                } else {
                    filtered + com.nlsound.core.smartpa.recipe.AmpSysfsOverride(
                        path = path,
                        value = newValue,
                        persistInService = true,
                    )
                }
                curRecipe.copy(sysfsOverrides = updated)
            }
            else -> curRecipe
        }.normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun applyAmpLiveNow() {
        val recipe = _uiState.value.draftConfig.smartPaRecipe ?: return
        if (!recipe.hasLiveOperations) return
        _ampTunerState.update { it.copy(isApplyingLive = true, liveStatusMessage = null, errorMessage = null) }
        viewModelScope.launch {
            val failures = withContext(Dispatchers.IO) {
                backend.applySmartPaLiveOverrides(recipe.liveControls, recipe.sysfsOverrides)
            }
            if (failures.isNotEmpty()) {
                trackOperationFailed("amp_live_apply", "live_override_failed", failures.firstOrNull())
            }
            _ampTunerState.update {
                it.copy(
                    isApplyingLive = false,
                    liveStatusMessage = if (failures.isEmpty()) "OK" else failures.joinToString("; "),
                )
            }
            openAmpTuner(forceReload = true)
        }
    }

    fun resetAmpTunerAll() {
        val cur = _uiState.value.draftConfig.smartPaRecipe
        val acdbOnlyOps = cur?.binaryOps?.filter { it.targetPath.endsWith(".acdb", ignoreCase = true) }.orEmpty()
        val next = if (acdbOnlyOps.isNotEmpty() && cur != null) {
            cur.copy(
                binaryOps = acdbOnlyOps,
                liveControls = emptyList(),
                sysfsOverrides = emptyList(),
            ).normalized().takeIf { it.hasActiveOperations }
        } else {
            null
        }
        updateDraft { it.copy(smartPaRecipe = next) }
        _ampTunerState.update { it.copy(liveStatusMessage = null, errorMessage = null) }
    }

    private fun resolveSmartPaFamilyForPath(targetPath: String): com.nlsound.core.smartpa.model.AmpFamily {
        if (targetPath.endsWith(".acdb", ignoreCase = true)) {
            _acdbTunerState.value.workspace?.tracts?.get(AcdbTractCategory.SPEAKER)?.vendorSmartPaDsp?.family
                ?.takeIf { it != com.nlsound.core.smartpa.model.AmpFamily.UNKNOWN }
                ?.let { return it }
        }
        return _ampTunerState.value.workspace?.family ?: com.nlsound.core.smartpa.model.AmpFamily.UNKNOWN
    }

    fun updateAmpBqfbBand(
        bank: com.nlsound.core.smartpa.model.AmpDspEqBank,
        slotIndex: Int,
        channelBank: Int,
        stockBand: com.nlsound.core.smartpa.model.AmpBiquadBand?,
        newType: com.nlsound.core.smartpa.model.AmpFilterType,
        newFreqHz: Double,
        newGainDb: Double,
        newQ: Double,
        newBypassed: Boolean,
    ) {
        val family = resolveSmartPaFamilyForPath(bank.sourcePath)
        val poolHex = bank.sourceId.substringAfterLast(':')
        val opId = "bqfb:${bank.sourcePath}:$poolHex:slot:$slotIndex"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val isStock = stockBand != null &&
            newType == stockBand.filterType &&
            newBypassed == stockBand.bypassed &&
            kotlin.math.abs(newFreqHz - stockBand.frequencyHz) < 0.5 &&
            kotlin.math.abs(newGainDb - stockBand.gainDb) < 0.1 &&
            kotlin.math.abs(newQ - stockBand.q) < 0.02
        val removeUserBand = stockBand == null && newBypassed
        val updatedOps = if (isStock || removeUserBand) {
            filtered
        } else {
            val pbDb = stockBand?.passbandGainDb ?: 0.0
            val spec = "type=${newType.name};freq=${"%.2f".format(java.util.Locale.US, newFreqHz)};" +
                "q=${"%.4f".format(java.util.Locale.US, newQ)};" +
                "gain=${"%.2f".format(java.util.Locale.US, newGainDb)};" +
                "pb=${"%.2f".format(java.util.Locale.US, pbDb)};" +
                "bypass=${if (newBypassed) 1 else 0}"
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = bank.sourcePath,
                family = family,
                chipIndex = channelBank,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "bqfb:$poolHex:slot:$slotIndex",
                bytesHex = spec,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun flattenAmpBqfbChannel(
        bank: com.nlsound.core.smartpa.model.AmpDspEqBank,
        channelBank: Int?,
    ) {
        val family = resolveSmartPaFamilyForPath(bank.sourcePath)
        val poolHex = bank.sourceId.substringAfterLast(':')
        val prefix = "bqfb:${bank.sourcePath}:$poolHex:slot:"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val kept = if (channelBank == null) {
            curRecipe.binaryOps.filterNot { it.id.startsWith(prefix) }
        } else {
            val chStart = channelBank * bank.channelSplitIndex
            val chEnd = chStart + bank.totalSlotsPerChannel
            curRecipe.binaryOps.filterNot { op ->
                op.id.startsWith(prefix) &&
                    op.id.substringAfter(prefix).toIntOrNull()?.let { it in chStart until chEnd } == true
            }
        }
        val bypassOps = bank.bands
            .filter { (channelBank == null || it.channelBank == channelBank) && !it.bypassed }
            .map { b ->
                val spec = "type=${b.filterType.name};freq=${"%.2f".format(java.util.Locale.US, b.frequencyHz)};" +
                    "q=${"%.4f".format(java.util.Locale.US, b.q)};" +
                    "gain=${"%.2f".format(java.util.Locale.US, b.gainDb)};" +
                    "pb=${"%.2f".format(java.util.Locale.US, b.passbandGainDb)};" +
                    "bypass=1"
                com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                    id = "$prefix${b.slotIndex}",
                    targetPath = bank.sourcePath,
                    family = family,
                    chipIndex = b.channelBank,
                    kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_COEFF_BLOCK,
                    key = "bqfb:$poolHex:slot:${b.slotIndex}",
                    bytesHex = spec,
                )
            }
        val nextRecipe = curRecipe.copy(binaryOps = kept + bypassOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun resetAmpBqfbChannel(
        bank: com.nlsound.core.smartpa.model.AmpDspEqBank,
        channelBank: Int?,
    ) {
        val poolHex = bank.sourceId.substringAfterLast(':')
        val prefix = "bqfb:${bank.sourcePath}:$poolHex:slot:"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe ?: return
        val kept = if (channelBank == null) {
            curRecipe.binaryOps.filterNot { it.id.startsWith(prefix) }
        } else {
            val chStart = channelBank * bank.channelSplitIndex
            val chEnd = chStart + bank.totalSlotsPerChannel
            curRecipe.binaryOps.filterNot { op ->
                op.id.startsWith(prefix) &&
                    op.id.substringAfter(prefix).toIntOrNull()?.let { it in chStart until chEnd } == true
            }
        }
        val nextRecipe = curRecipe.copy(binaryOps = kept).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpDspModuleToggle(
        toggle: com.nlsound.core.smartpa.model.AmpDspModuleToggle,
        newEnabled: Boolean,
    ) {
        val family = resolveSmartPaFamilyForPath(toggle.sourcePath)
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == toggle.id }
        val updatedOps = if (newEnabled == toggle.stockEnabled) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = toggle.id,
                targetPath = toggle.sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                key = "mod_en:${toggle.subgraphHex}:${toggle.instanceHex}:${toggle.paramHex}",
                intValue = if (newEnabled) 1L else 0L,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpPostEffectU32(
        sourcePath: String,
        poolHex: String,
        offsets: List<Int>,
        newValue: Int,
        stockValue: Int,
    ) {
        if (offsets.isEmpty()) return
        val family = resolveSmartPaFamilyForPath(sourcePath)
        val offSpec = offsets.joinToString(",")
        val opId = "pe_u32:$sourcePath:$poolHex:$offSpec"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updatedOps = if (newValue == stockValue) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                key = "pe_u32:$poolHex:$offSpec",
                intValue = newValue.toLong(),
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpPostEffectF32(
        sourcePath: String,
        poolHex: String,
        offsets: List<Int>,
        newValue: Double,
        stockValue: Double,
    ) {
        if (offsets.isEmpty()) return
        val family = resolveSmartPaFamilyForPath(sourcePath)
        val offSpec = offsets.joinToString(",")
        val opId = "pe_f32:$sourcePath:$poolHex:$offSpec"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updatedOps = if (kotlin.math.abs(newValue - stockValue) < 0.01) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                key = "pe_f32:$poolHex:$offSpec",
                floatValue = newValue,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpPostEffectBiquad(
        sourcePath: String,
        poolHex: String,
        entryOff: Int,
        filterTypeName: String,
        freqHz: Double,
        gainDb: Double,
        q: Double,
        bypassed: Boolean,
        isStock: Boolean,
    ) {
        val family = resolveSmartPaFamilyForPath(sourcePath)
        val opId = "pe_bq:$sourcePath:$poolHex:$entryOff"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updatedOps = if (isStock) {
            filtered
        } else {
            val spec = "type=$filterTypeName;freq=${"%.2f".format(java.util.Locale.US, freqHz)};" +
                "q=${"%.4f".format(java.util.Locale.US, q)};" +
                "gain=${"%.2f".format(java.util.Locale.US, gainDb)};" +
                "bypass=${if (bypassed) 1 else 0}"
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "pe_bq:$poolHex:$entryOff",
                bytesHex = spec,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun resetAmpPostEffectProfile(profile: com.nlsound.core.smartpa.model.AmpPostEffectProfile) {
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe ?: return
        val kept = curRecipe.binaryOps.filterNot { op ->
            op.id.startsWith("pe_u32:${profile.sourcePath}:${profile.poolKey}:") ||
                op.id.startsWith("pe_f32:${profile.sourcePath}:${profile.poolKey}:") ||
                op.id.startsWith("pe_bq:${profile.sourcePath}:${profile.poolKey}:") ||
                (profile.moduleToggleId != null && op.id == profile.moduleToggleId)
        }
        val nextRecipe = curRecipe.copy(binaryOps = kept).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpSpeakerProtFlag(
        block: com.nlsound.core.smartpa.model.AmpSpeakerProtSummary,
        flag: com.nlsound.core.smartpa.model.AmpSpeakerProtFlag,
        newEnabled: Boolean,
    ) {
        val family = resolveSmartPaFamilyForPath(block.sourcePath)
        val poolHex = block.sourceId.substringAfterLast(':')
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == flag.id }
        val updatedOps = if (newEnabled == flag.stockEnabled) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = flag.id,
                targetPath = block.sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                key = "sb:$poolHex:word:${flag.wordIndex}",
                intValue = if (newEnabled) 1L else 0L,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpSpeakerProtWord(
        sourcePath: String,
        poolHex: String,
        keyPrefix: String,
        wordIndex: Int,
        newValue: Int,
        stockValue: Int,
    ) {
        val family = resolveSmartPaFamilyForPath(sourcePath)
        val opId = "$keyPrefix:$sourcePath:$poolHex:word:$wordIndex"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val updatedOps = if (newValue == stockValue) {
            filtered
        } else {
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_DSP_PARAM,
                key = "$keyPrefix:$poolHex:word:$wordIndex",
                intValue = newValue.toLong(),
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun resetAmpSpeakerProtBlock(
        block: com.nlsound.core.smartpa.model.AmpSpeakerProtSummary,
    ) {
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe ?: return
        val sbPool = block.sourceId.substringAfterLast(':')
        val sbPrefix = "sb:${block.sourcePath}:$sbPool:word:"
        val lsPrefix = block.lsModelSourceId?.let { lsId ->
            val lsPool = lsId.substringAfterLast(':')
            val lsPath = block.lsModelSourcePath ?: block.sourcePath
            "ls:$lsPath:$lsPool:word:"
        }
        val kept = curRecipe.binaryOps.filterNot { op ->
            op.id.startsWith(sbPrefix) || (lsPrefix != null && op.id.startsWith(lsPrefix))
        }
        val nextRecipe = curRecipe.copy(binaryOps = kept).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun updateAmpFirBlock(
        block: com.nlsound.core.smartpa.model.AmpDspFirBlock,
        bypass: Boolean,
        flatBase: Boolean,
        hpfHz: Double,
        bandGainsDb: List<Double>,
    ) {
        val family = resolveSmartPaFamilyForPath(block.sourcePath)
        val poolHex = block.sourceId.substringAfterLast(':')
        val opId = "fir:${block.sourcePath}:$poolHex:taps"
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe
            ?: com.nlsound.core.smartpa.recipe.AmpPatchRecipe(family = family)
        val filtered = curRecipe.binaryOps.filterNot { it.id == opId }
        val isStockBypass = bypass && block.stockBypassed
        val isStockDefault = !bypass && !block.stockBypassed && !flatBase &&
            hpfHz < 35.0 && bandGainsDb.all { kotlin.math.abs(it) < 0.05 }
        val updatedOps = if (isStockBypass || isStockDefault) {
            filtered
        } else {
            val spec = if (bypass) {
                "mode=bypass;bypass=1"
            } else {
                val baseTag = if (flatBase) "flat" else "stock"
                val gainsCsv = bandGainsDb.joinToString(",") { "%.1f".format(java.util.Locale.US, it) }
                "mode=custom;bypass=0;base=$baseTag;hpf=${"%.0f".format(java.util.Locale.US, hpfHz)};g=$gainsCsv"
            }
            filtered + com.nlsound.core.smartpa.recipe.AmpBinaryOperation(
                id = opId,
                targetPath = block.sourcePath,
                family = family,
                kind = com.nlsound.core.smartpa.recipe.AmpBinaryOpKind.SET_COEFF_BLOCK,
                key = "fir:$poolHex:taps",
                bytesHex = spec,
            )
        }
        val nextRecipe = curRecipe.copy(binaryOps = updatedOps).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    fun resetAmpFirBlock(block: com.nlsound.core.smartpa.model.AmpDspFirBlock) {
        val curRecipe = _uiState.value.draftConfig.smartPaRecipe ?: return
        val poolHex = block.sourceId.substringAfterLast(':')
        val opId = "fir:${block.sourcePath}:$poolHex:taps"
        val kept = curRecipe.binaryOps.filterNot { it.id == opId }
        val nextRecipe = curRecipe.copy(binaryOps = kept).normalized()
        updateDraft { it.copy(smartPaRecipe = nextRecipe.takeIf { r -> r.hasActiveOperations }) }
    }

    private fun commitAcdbBundleToDraft(bundle: AcdbTunerDraftBundle) {
        val hw = _uiState.value.hardware
        val hint = "${hw.deviceCodename}/${hw.socPlatform}".trim('/')
        val activeRecipe = _uiState.value.activeConfig.acdbRecipe
        if (bundle.hasAnyEdits) {
            val recipe = AcdbTunerRecipeCodec.toRecipe(
                bundle = bundle,
                targetDeviceHint = hint,
            )
            val effectiveRecipe = if (activeRecipe != null && activeRecipe.operations == recipe.operations) {
                activeRecipe
            } else {
                recipe
            }
            updateDraft {
                it.copy(
                    acdbMode = AcdbModeOption.DECLARATIVE_RECIPE,
                    acdbRecipe = effectiveRecipe,
                )
            }
        } else {
            val disabledOnlyRecipe = if (bundle.preservedExtraOperations.isNotEmpty()) {
                AcdbPatchRecipe(
                    name = bundle.recipeName,
                    targetDeviceHint = hint,
                    operations = bundle.preservedExtraOperations,
                )
            } else {
                null
            }
            val effectiveDisabled = if (
                activeRecipe != null &&
                disabledOnlyRecipe != null &&
                activeRecipe.operations == disabledOnlyRecipe.operations
            ) {
                activeRecipe
            } else {
                disabledOnlyRecipe
            }
            updateDraft { cur ->
                if (cur.acdbMode == AcdbModeOption.DECLARATIVE_RECIPE) {
                    cur.copy(acdbMode = AcdbModeOption.STOCK, acdbRecipe = effectiveDisabled)
                } else {
                    cur.copy(acdbRecipe = effectiveDisabled)
                }
            }
        }
        if (_acdbInspectorState.value.workspace != null) {
            verifyCurrentAcdbRecipeLive(debounceMs = 250L)
        }
    }

    // ========================================================================
    // Stage 6: Full Expert ACDB Graph Inspector, Recipe Store & Live libar-acdb.so Verify
    // ========================================================================

    private val _acdbInspectorState = MutableStateFlow(AcdbGraphInspectorUiState())
    val acdbInspectorState: StateFlow<AcdbGraphInspectorUiState> = _acdbInspectorState.asStateFlow()

    private var acdbInspectorLoadJob: Job? = null
    private var acdbLiveVerifyJob: Job? = null
    private var cachedAcdbInspectorKey: List<String>? = null

    private data class LoadedAcdbStockEnvironment(
        val stockFiles: LinkedHashMap<String, ByteArray>,
        val audioReachDict: AcdbExternalDictionary,
        val legacyDict: LegacyPlatformDictionary,
    )

    private suspend fun loadAcdbStockEnvironment(tunablePaths: List<String>): LoadedAcdbStockEnvironment {
        val inv = _uiState.value.hardware.inventory
        val kvhTexts = mutableListOf<String>()
        val usecaseKvTexts = mutableListOf<String>()
        for (kvPath in inv.kvManagerXmls) {
            val txt = readCachedStockBytes(kvPath)?.toString(Charsets.UTF_8) ?: continue
            if (kvPath.contains("usecase", ignoreCase = true)) {
                usecaseKvTexts += txt
            } else {
                kvhTexts += txt
            }
        }
        val platformTexts = inv.platformInfos.mapNotNull { p ->
            readCachedStockBytes(p)?.toString(Charsets.UTF_8)
        }
        val stockFiles = LinkedHashMap<String, ByteArray>()
        for (acdbPath in tunablePaths) {
            val bytes = readCachedStockBytes(acdbPath) ?: continue
            stockFiles[acdbPath] = bytes
        }
        val (arDict, legDict) = withContext(Dispatchers.Default) {
            val ar = AcdbContainerParser.buildAudioReachDictionary(
                kvh2XmlTexts = kvhTexts,
                usecaseKvXmlTexts = usecaseKvTexts,
            )
            val leg = AcdbContainerParser.buildLegacyDictionary(platformTexts)
            ar to leg
        }
        return LoadedAcdbStockEnvironment(stockFiles, arDict, legDict)
    }

    fun openAcdbGraphInspector(forceReload: Boolean = false) {
        val st = _uiState.value
        val tunablePaths = st.hardware.inventory.acdbFiles.filter { it.endsWith(".acdb", ignoreCase = true) }

        val existingWs = _acdbInspectorState.value.workspace
        if (!forceReload && existingWs != null && cachedAcdbInspectorKey == tunablePaths) {
            refreshAcdbRecipeStoreLists()
            verifyCurrentAcdbRecipeLive(debounceMs = 0L)
            return
        }

        acdbInspectorLoadJob?.cancel()
        _acdbInspectorState.update {
            it.copy(isLoading = true, errorMessage = null)
        }

        acdbInspectorLoadJob = viewModelScope.launch {
            try {
                if (tunablePaths.isEmpty()) {
                    _acdbInspectorState.update {
                        it.copy(isLoading = false, workspace = null, errorMessage = null)
                    }
                    return@launch
                }

                val env = loadAcdbStockEnvironment(tunablePaths)
                val workspace = withContext(Dispatchers.Default) {
                    AcdbGraphInspector.inspectFiles(
                        stockFiles = env.stockFiles,
                        audioReachDictionary = env.audioReachDict,
                        legacyDictionary = env.legacyDict,
                    )
                }

                cachedAcdbInspectorKey = tunablePaths
                _acdbInspectorState.update { cur ->
                    val defaultMode = if (workspace.legacyDevices.isNotEmpty() && workspace.graphs.isEmpty()) {
                        AcdbInspectorBrowseMode.DEVICES
                    } else if (cur.browseMode == AcdbInspectorBrowseMode.DEVICES) {
                        AcdbInspectorBrowseMode.GRAPHS
                    } else {
                        cur.browseMode
                    }
                    cur.copy(
                        isLoading = false,
                        workspace = workspace,
                        browseMode = defaultMode,
                        errorMessage = workspace.warnings.firstOrNull(),
                    )
                }
                refreshAcdbRecipeStoreLists()
                verifyCurrentAcdbRecipeLive(debounceMs = 0L)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _acdbInspectorState.update {
                    it.copy(isLoading = false, errorMessage = t.message ?: t.javaClass.simpleName)
                }
            }
        }
    }

    fun setAcdbInspectorBrowseMode(mode: AcdbInspectorBrowseMode) {
        _acdbInspectorState.update { it.copy(browseMode = mode) }
    }

    fun setAcdbInspectorSearchQuery(query: String) {
        _acdbInspectorState.update { it.copy(searchQuery = query) }
    }

    fun setAcdbInspectorTractFilter(tract: AcdbTractCategory?) {
        _acdbInspectorState.update { it.copy(selectedTract = tract) }
    }

    fun setAcdbInspectorDomainFilter(domain: AudioReachCalDomain?) {
        _acdbInspectorState.update { it.copy(selectedCalDomain = domain) }
    }

    fun setAcdbInspectorLegacyTableFilter(table: LegacyCalTable?) {
        _acdbInspectorState.update { it.copy(selectedLegacyTable = table) }
    }

    fun setAcdbInspectorVendorOnly(vendorOnly: Boolean) {
        _acdbInspectorState.update { it.copy(vendorCustomOnly = vendorOnly) }
    }

    private fun currentAcdbDeviceHint(): String {
        val hw = _uiState.value.hardware
        return "${hw.deviceCodename}/${hw.socPlatform}".trim('/')
    }

    private fun commitWholeAcdbRecipe(recipe: AcdbPatchRecipe?) {
        val activeRecipe = _uiState.value.activeConfig.acdbRecipe
        val cleanRecipe = recipe?.takeIf { it.operations.isNotEmpty() }?.let { candidate ->
            if (activeRecipe != null && activeRecipe.operations == candidate.operations) {
                activeRecipe
            } else {
                candidate
            }
        }
        val hydratedBundle = AcdbTunerRecipeCodec.fromRecipe(cleanRecipe)
        _acdbTunerState.update { cur ->
            val eqSize = hydratedBundle.tractDraft(cur.selectedTract).eqBands.size
            val nextSelEq = cur.selectedEqBandIndex?.takeIf { it in 0 until eqSize }
                ?: if (eqSize > 0) 0 else null
            cur.copy(draftBundle = hydratedBundle, selectedEqBandIndex = nextSelEq)
        }
        if (cleanRecipe != null && cleanRecipe.hasActiveOperations) {
            updateDraft {
                it.copy(
                    acdbMode = AcdbModeOption.DECLARATIVE_RECIPE,
                    acdbRecipe = cleanRecipe,
                )
            }
        } else {
            updateDraft { cur ->
                val nextMode = if (cur.acdbMode == AcdbModeOption.DECLARATIVE_RECIPE) {
                    AcdbModeOption.STOCK
                } else {
                    cur.acdbMode
                }
                cur.copy(acdbMode = nextMode, acdbRecipe = cleanRecipe)
            }
        }
        verifyCurrentAcdbRecipeLive(debounceMs = 250L)
    }

    fun toggleInspectorModuleEnable(
        param: AcdbInspectorParamNode,
        enabled: Boolean,
        exactKeyOrRateScope: Boolean = true,
    ) {
        val next = AcdbGraphInspector.toggleModuleEnableInRecipe(
            recipe = _uiState.value.draftConfig.acdbRecipe,
            param = param,
            enabled = enabled,
            exactKeyOrRateScope = exactKeyOrRateScope,
            targetDeviceHint = currentAcdbDeviceHint(),
        )
        commitWholeAcdbRecipe(next)
    }

    fun applyInspectorTypedBlobPatch(
        param: AcdbInspectorParamNode,
        patch: AcdbRecipeOperation.TypedBlobPatch,
        exactKeyOrRateScope: Boolean = true,
    ) {
        val next = AcdbGraphInspector.upsertTypedBlobPatchInRecipe(
            recipe = _uiState.value.draftConfig.acdbRecipe,
            param = param,
            patch = patch,
            exactKeyOrRateScope = exactKeyOrRateScope,
            targetDeviceHint = currentAcdbDeviceHint(),
        )
        commitWholeAcdbRecipe(next)
    }

    fun removeInspectorTypedBlobPatch(param: AcdbInspectorParamNode) {
        val next = AcdbGraphInspector.removeTypedBlobPatchForParam(
            recipe = _uiState.value.draftConfig.acdbRecipe,
            param = param,
        )
        commitWholeAcdbRecipe(next)
    }

    fun applyInspectorAudioReachClone(
        sourceSubgraph: AcdbInspectorSubgraphNode,
        candidate: AudioReachCloneCandidate,
        selectedParamIdsFilter: Set<UInt>,
        domain: AudioReachCalDomain,
        matchSampleRateFromCkv: Boolean,
    ) {
        val next = AcdbGraphInspector.appendAudioReachCloneToRecipe(
            recipe = _uiState.value.draftConfig.acdbRecipe,
            sourceSubgraph = sourceSubgraph,
            candidate = candidate,
            selectedParamIdsFilter = selectedParamIdsFilter,
            domain = domain,
            matchSampleRateFromCkv = matchSampleRateFromCkv,
            targetDeviceHint = currentAcdbDeviceHint(),
        )
        commitWholeAcdbRecipe(next)
        _messages.tryEmit(UiMessage.Res(R.string.acdb_insp_msg_clone_added))
    }

    fun applyInspectorLegacyClone(
        sourceDevice: AcdbInspectorLegacyDeviceNode,
        candidate: LegacyCloneCandidate,
        selectedModuleIdsFilter: Set<UInt>,
        tableFilter: LegacyCalTable?,
    ) {
        val next = AcdbGraphInspector.appendLegacyCloneToRecipe(
            recipe = _uiState.value.draftConfig.acdbRecipe,
            sourceDevice = sourceDevice,
            candidate = candidate,
            selectedModuleIdsFilter = selectedModuleIdsFilter,
            tableFilter = tableFilter,
            targetDeviceHint = currentAcdbDeviceHint(),
        )
        commitWholeAcdbRecipe(next)
        _messages.tryEmit(UiMessage.Res(R.string.acdb_insp_msg_clone_added))
    }

    fun setInspectorRecipeOperationEnabled(opEntryKey: String, enabled: Boolean) {
        val cur = _uiState.value.draftConfig.acdbRecipe ?: return
        commitWholeAcdbRecipe(AcdbGraphInspector.setOperationEnabled(cur, opEntryKey, enabled))
    }

    fun removeInspectorRecipeOperation(opEntryKey: String) {
        val cur = _uiState.value.draftConfig.acdbRecipe ?: return
        commitWholeAcdbRecipe(AcdbGraphInspector.removeOperation(cur, opEntryKey))
    }

    fun clearAllAcdbRecipeOperations() {
        commitWholeAcdbRecipe(null)
    }

    private inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    fun refreshAcdbRecipeStoreLists() {
        viewModelScope.launch {
            val saved = runSuspendCatching {
                container.acdbRecipeStore.listSavedRecipes(backend)
            }.getOrDefault(emptyList())

            val publicFiles = runSuspendCatching {
                val found = LinkedHashMap<String, PublicAcdbRecipeFileEntry>()
                for (dir in container.acdbRecipeStore.resolveCandidatePublicDirs(backend)) {
                    if (!backend.isDirectory(dir)) continue
                    for (name in backend.listDir(dir)) {
                        if (name.endsWith(".json", ignoreCase = true) && name !in found) {
                            found[name] = PublicAcdbRecipeFileEntry(
                                fileName = name,
                                fullPath = "$dir/$name",
                            )
                        }
                    }
                }
                found.values.sortedBy { it.fileName }
            }.getOrDefault(emptyList())

            _acdbInspectorState.update {
                it.copy(savedRecipes = saved, publicRecipeFiles = publicFiles)
            }
        }
    }

    fun saveCurrentAcdbRecipeNamed(rawName: String) {
        val cur = _uiState.value.draftConfig.acdbRecipe
        if (cur == null || cur.operations.isEmpty()) return
        val cleanName = rawName.trim().ifBlank { cur.name.ifBlank { "ACDB Custom" } }
        val named = cur.copy(
            name = cleanName,
            targetDeviceHint = cur.targetDeviceHint.ifBlank { currentAcdbDeviceHint() },
            createdAtEpochMs = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = true) }
            val ok = runSuspendCatching {
                container.acdbRecipeStore.saveNamedRecipe(backend, cleanName, named)
            }.getOrDefault(false)
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = false) }
            if (ok) {
                commitWholeAcdbRecipe(named)
                refreshAcdbRecipeStoreLists()
                _messages.tryEmit(UiMessage.Res(R.string.acdb_insp_msg_recipe_saved, listOf(cleanName)))
            } else {
                _messages.tryEmit(UiMessage.Res(R.string.msg_action_failed))
            }
        }
    }

    fun loadSavedAcdbRecipe(slug: String) {
        viewModelScope.launch {
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = true) }
            val res = container.acdbRecipeStore.loadNamedRecipe(backend, slug)
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = false) }
            res.onSuccess { loaded ->
                commitWholeAcdbRecipe(loaded)
                _messages.tryEmit(
                    UiMessage.Res(
                        R.string.acdb_insp_msg_recipe_loaded,
                        listOf(loaded.name.ifBlank { slug }),
                    ),
                )
            }.onFailure { err ->
                _messages.tryEmit(UiMessage.Raw(err.message ?: "Failed to load ACDB recipe"))
            }
        }
    }

    fun deleteSavedAcdbRecipe(slug: String) {
        viewModelScope.launch {
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = true) }
            container.acdbRecipeStore.deleteNamedRecipe(backend, slug)
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = false) }
            refreshAcdbRecipeStoreLists()
        }
    }

    fun exportCurrentAcdbRecipeToPublic(preferredName: String = "") {
        val cur = _uiState.value.draftConfig.acdbRecipe
        if (cur == null || cur.operations.isEmpty()) return
        val toExport = if (preferredName.isNotBlank() && cur.name.isBlank()) {
            cur.copy(name = preferredName.trim())
        } else {
            cur
        }
        viewModelScope.launch {
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = true) }
            val res = container.acdbRecipeStore.exportRecipeToPublicStorage(
                backend = backend,
                recipe = toExport,
                preferredFileName = preferredName,
            )
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = false) }
            res.onSuccess { dstPath ->
                refreshAcdbRecipeStoreLists()
                _messages.tryEmit(UiMessage.Res(R.string.acdb_insp_msg_recipe_exported, listOf(dstPath)))
            }.onFailure { err ->
                _messages.tryEmit(UiMessage.Raw(err.message ?: "Export failed"))
            }
        }
    }

    fun importAcdbRecipeFromPublicPath(fullPath: String) {
        viewModelScope.launch {
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = true) }
            val res = container.acdbRecipeStore.importRecipeFromFile(backend, fullPath)
            _acdbInspectorState.update { it.copy(isRecipeStoreBusy = false) }
            res.onSuccess { imported ->
                commitWholeAcdbRecipe(imported)
                _messages.tryEmit(
                    UiMessage.Res(
                        R.string.acdb_insp_msg_recipe_imported,
                        listOf(imported.name.ifBlank { fullPath.substringAfterLast('/') }),
                    ),
                )
            }.onFailure { err ->
                _messages.tryEmit(UiMessage.Raw(err.message ?: "Import failed"))
            }
        }
    }

    fun importAcdbRecipeFromUri(uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            val parsed = raw?.let { runCatching { AcdbPatchRecipe.fromJson(it) }.getOrNull() }
            if (parsed != null) {
                commitWholeAcdbRecipe(parsed)
                _messages.tryEmit(
                    UiMessage.Res(
                        R.string.acdb_insp_msg_recipe_imported,
                        listOf(parsed.name.ifBlank { "JSON" }),
                    ),
                )
            } else {
                _messages.tryEmit(UiMessage.Res(R.string.msg_profile_invalid))
            }
        }
    }

    fun verifyCurrentAcdbRecipeLive(debounceMs: Long = 0L) {
        acdbLiveVerifyJob?.cancel()
        acdbLiveVerifyJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val st = _uiState.value
            val tunablePaths = st.hardware.inventory.acdbFiles.filter { it.endsWith(".acdb", ignoreCase = true) }
            if (tunablePaths.isEmpty()) {
                _acdbInspectorState.update {
                    it.copy(liveVerify = AcdbLiveVerifySummary(status = AcdbLiveVerifyStatus.IDLE))
                }
                return@launch
            }

            _acdbInspectorState.update { cur ->
                cur.copy(liveVerify = cur.liveVerify.copy(status = AcdbLiveVerifyStatus.VERIFYING))
            }

            try {
                val recipe = _uiState.value.draftConfig.acdbRecipe
                val env = loadAcdbStockEnvironment(tunablePaths)
                var checkedFiles = 0
                var modifiedFiles = 0
                var anyVendorAvailable = false
                var anyVendorVerified = false
                var graphsOk = 0
                var graphsTotal = 0
                var calOk = 0
                var calTotal = 0
                var poolRefs = 0
                var firstFailure: String? = null
                var lastNote = ""

                for ((path, stockBytes) in env.stockFiles) {
                    val bytesToVerify: ByteArray = if (recipe != null && recipe.hasActiveOperations) {
                        val outcome = withContext(Dispatchers.Default) {
                            AcdbRecipeEngine.applyToBytes(
                                stockBytes = stockBytes,
                                recipe = recipe,
                                sourcePath = path,
                                audioReachDictionary = env.audioReachDict,
                                legacyDictionary = env.legacyDict,
                            )
                        }
                        when (outcome) {
                            is AcdbRecipeApplyOutcome.Applied -> {
                                if (outcome.modified) modifiedFiles++
                                outcome.patchedBytes
                            }
                            is AcdbRecipeApplyOutcome.SkippedUnsupportedSidecar -> continue
                            is AcdbRecipeApplyOutcome.Failed -> {
                                firstFailure = "${path.substringAfterLast('/')}: ${outcome.error}"
                                break
                            }
                        }
                    } else {
                        // Skip non-calibration sidecar files (e.g. adsp_avs_config.acdb) during idle check too
                        val probeParse = withContext(Dispatchers.Default) {
                            AcdbContainerParser.parse(
                                bytes = stockBytes,
                                sourcePath = path,
                                audioReachDictionary = env.audioReachDict,
                                legacyDictionary = env.legacyDict,
                            )
                        }
                        if (probeParse is com.nlsound.core.audio.acdb.AcdbParseResult.UnsupportedFormat) {
                            continue
                        }
                        stockBytes
                    }

                    val report = backend.verifyAcdbBytes(bytesToVerify)
                    checkedFiles++
                    if (report.vendorLibAvailable) anyVendorAvailable = true
                    if (report.vendorLibVerified) anyVendorVerified = true
                    graphsOk += report.ioctlGraphsSucceeded
                    graphsTotal += report.ioctlGraphsQueried
                    calOk += report.ioctlCalSucceeded
                    calTotal += report.ioctlCalQueried
                    poolRefs += report.checkedPoolRefs
                    if (report.vendorLoadNote.isNotBlank()) lastNote = report.vendorLoadNote
                    if (!report.ok) {
                        firstFailure = "${path.substringAfterLast('/')}: ${report.error.ifBlank { report.vendorLoadNote }}"
                        break
                    }
                }

                val summary = if (firstFailure != null) {
                    AcdbLiveVerifySummary(
                        status = AcdbLiveVerifyStatus.FAILED,
                        checkedFileCount = checkedFiles,
                        modifiedFileCount = modifiedFiles,
                        vendorLibAvailable = anyVendorAvailable,
                        vendorLibVerified = false,
                        ioctlGraphsSucceeded = graphsOk,
                        ioctlGraphsQueried = graphsTotal,
                        ioctlCalSucceeded = calOk,
                        ioctlCalQueried = calTotal,
                        checkedPoolRefs = poolRefs,
                        detailMessage = firstFailure,
                    )
                } else if (anyVendorVerified) {
                    AcdbLiveVerifySummary(
                        status = AcdbLiveVerifyStatus.VERIFIED_VENDOR_LIB,
                        checkedFileCount = checkedFiles,
                        modifiedFileCount = modifiedFiles,
                        vendorLibAvailable = true,
                        vendorLibVerified = true,
                        ioctlGraphsSucceeded = graphsOk,
                        ioctlGraphsQueried = graphsTotal,
                        ioctlCalSucceeded = calOk,
                        ioctlCalQueried = calTotal,
                        checkedPoolRefs = poolRefs,
                        detailMessage = lastNote,
                    )
                } else {
                    AcdbLiveVerifySummary(
                        status = AcdbLiveVerifyStatus.VERIFIED_STRUCTURAL,
                        checkedFileCount = checkedFiles,
                        modifiedFileCount = modifiedFiles,
                        vendorLibAvailable = anyVendorAvailable,
                        vendorLibVerified = false,
                        checkedPoolRefs = poolRefs,
                        detailMessage = lastNote,
                    )
                }

                _acdbInspectorState.update { it.copy(liveVerify = summary) }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                _acdbInspectorState.update {
                    it.copy(
                        liveVerify = AcdbLiveVerifySummary(
                            status = AcdbLiveVerifyStatus.FAILED,
                            detailMessage = t.message ?: t.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    private fun applyTweakFlag(cfg: TweakConfig, id: TweakInspectId, on: Boolean): TweakConfig =
        tweakFlag(id).update(cfg, on)

    override fun onCleared() {
        pollingJob?.cancel()
        livePipelineJob?.cancel()
        playbackCallbackDebounceJob?.cancel()
        planDebounceJob?.cancel()
        inspectTweakJob?.cancel()
        acdbTunerLoadJob?.cancel()
        acdbInspectorLoadJob?.cancel()
        acdbLiveVerifyJob?.cancel()
        val _ = runCatching {
            audioManager?.unregisterAudioPlaybackCallback(playbackCallback)
            audioManager?.unregisterAudioDeviceCallback(deviceCallback)
        }
        container.telemetry.flush()
        dax.flushPendingAutoPersist()
        dax.release()
        backend.release()
        super.onCleared()
    }

    companion object {
        const val CURRENT_DISCLAIMER_VERSION = 1
    }
}
