package com.nlsound.app.ui.state

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.daxtune.core.model.BassMbdrcBand
import com.daxtune.core.model.ComplexEqBaseMode
import com.daxtune.core.model.ComplexEqEngine
import com.daxtune.core.model.ComplexEqTuningState
import com.daxtune.core.model.DapEffectPacketEncoder
import com.daxtune.core.model.DaxDocument
import com.daxtune.core.model.EqBand
import com.daxtune.core.model.LosslessDax3XmlAdapter
import com.daxtune.core.model.ParamUnit
import com.daxtune.core.model.ParameterRegistry
import com.daxtune.core.model.ParameterSpec
import com.daxtune.core.model.RawParamEntry
import com.daxtune.core.model.SafetyTier
import com.daxtune.core.model.SemanticPatch
import com.nlsound.app.BuildConfig
import com.nlsound.core.audio.DolbyPropSafetyEvaluator
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.root.DolbyDeviceEnvironment
import com.nlsound.core.root.DolbyHealthIssue
import com.nlsound.core.root.DolbyHealthReport
import com.nlsound.core.root.DolbyHealthSeverity
import com.nlsound.core.root.DolbyIssueCode
import com.nlsound.core.root.DolbySystemProperty
import com.nlsound.core.root.RootBackend
import com.nlsound.core.root.TeeVerificationResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class QuickToggleId {
    BASS,
    SURROUND,
    DIALOGUE,
    LEVELER,
    GEQ,
    PEQ,
    IEQ,
    OPTIMIZER,
    VIRTUAL_BASS,
    SURROUND_DECODER,
    BASS_MBDRC,
    VOLUME_MODELER;

    companion object {
        val DEFAULT_ORDER: List<QuickToggleId> = listOf(BASS, SURROUND, DIALOGUE, LEVELER)
    }
}

enum class AudioRouteKind {
    SPEAKER,
    WIRED_HEADPHONES,
    USB_AUDIO,
    BLUETOOTH_A2DP,
    BLUETOOTH_BLE,
}

/**
 * Complete Dolby Atmos DAX3 controller integrated seamlessly into NLSound 2.0.
 * Powered by the unified [RootBackend] (UID-0 `NLSoundRootService`),
 * shares the app-wide Expert Mode safety tier, and persists inside `/data/adb/modules/nlsound_engine`.
 */
class DaxTuneStateHolder(
    context: Context,
    private val scope: CoroutineScope,
    initialBackend: RootBackend,
    private val onBanner: (String) -> Unit,
    private val onModuleMutated: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(com.nlsound.app.AppPreferences.DAX_PREFS, Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val xmlAdapter = LosslessDax3XmlAdapter()
    private val presetsDir = File(appContext.filesDir, "dax_presets")
    private val peqStoreFile = File(appContext.filesDir, "dax_peq_profiles.dat")

    private var backend: RootBackend = initialBackend
    private var autoPersistJob: Job? = null
    private var profileSyncJob: Job? = null
    private var autoPersistInFlight = false
    private var autoPersistDirtyWhileInFlight = false
    private var autoApplyDeclinedForSession = false
    private var userManuallySelectedRoute = false

    // Preferences
    var autoFollowRoute by mutableStateOf(prefs.getBoolean("auto_follow_route", true))
        private set
    var livePreviewEnabled by mutableStateOf(prefs.getBoolean("live_preview_default", true))
        private set
    var autoPersistEnabled by mutableStateOf(prefs.getBoolean("auto_persist_enabled", true))
        private set
    var showUnusedProfiles by mutableStateOf(prefs.getBoolean("show_unused_profiles", false))
        private set
    var showStockCurve by mutableStateOf(prefs.getBoolean("show_stock_curve", false))
        private set
    var syncSystemProfile by mutableStateOf(prefs.getBoolean("sync_system_profile", true))
        private set
    var predictiveBackStyle by mutableStateOf(
        runCatching { PredictiveBackStyle.valueOf(prefs.getString("predictive_back_style", PredictiveBackStyle.COLOR_OS.name)!!) }
            .getOrDefault(PredictiveBackStyle.COLOR_OS)
    )
        private set
    /** Background dimming is always enabled; the 2.0.34 user-facing toggle was removed. */
    val predictiveBackScrim: Boolean = true
    var predictiveBackFullScreenSwipe by mutableStateOf(prefs.getBoolean("predictive_back_full_screen_swipe", true))
        private set
    var quickToggleIds by mutableStateOf(loadQuickToggleIds())
        private set

    // Synced with unified NLSound Expert & Detailed Modes
    var expertModeUnlocked by mutableStateOf(false)
        private set
    var detailedModeEnabled by mutableStateOf(false)
        private set

    // Live State
    var isLoading by mutableStateOf(false)
        private set
    var isAutoSaving by mutableStateOf(false)
        private set
    var showFirstAutoApplyDialog by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var env by mutableStateOf<DolbyDeviceEnvironment?>(null)
        private set
    var activeXmlRaw by mutableStateOf<String?>(null)
        private set
    var oemStockXmlRaw by mutableStateOf<String?>(null)
        private set
    var useOemStockAsBase by mutableStateOf(false)
        private set

    var baseDocument by mutableStateOf<DaxDocument?>(null)
        private set
    var workingDocument by mutableStateOf<DaxDocument?>(null)
        private set
    var peqStates by mutableStateOf<Map<String, ComplexEqTuningState>>(emptyMap())
        private set

    var selectedProfileId by mutableIntStateOf(2)
    var selectedEndpoint by mutableStateOf("speaker")
    var selectedTuningName by mutableStateOf("")
    var detectedRouteKind by mutableStateOf(AudioRouteKind.SPEAKER)
        private set
    var detectedAudioPort by mutableStateOf("internal_speaker")
        private set
    var detectedAudioDeviceMask by mutableIntStateOf(DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER)
        private set
    var realActiveTuningsByPort by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var dolbyProcessingEnabled by mutableStateOf(true)
        private set
    var isTogglingDolby by mutableStateOf(false)
        private set
    var lastLiveStatus by mutableStateOf<String?>(null)
        private set

    var teeResult by mutableStateOf<TeeVerificationResult?>(null)
        private set
    var isTeeRunning by mutableStateOf(false)
        private set
    var dolbyProps by mutableStateOf<List<DolbySystemProperty>>(emptyList())
        private set
    var isScanningProps by mutableStateOf(false)
        private set
    var savedPresets by mutableStateOf<List<SemanticPatch>>(emptyList())
        private set

    val isDolbyDetected: Boolean
        get() = env?.isDolbyDetected == true && workingDocument != null

    /** True when Dolby files/libs/HAL exist on the device even if blocked or broken. */
    val isDolbyPresentOnDevice: Boolean
        get() {
            val e = env ?: return false
            return e.isDolbyDetected ||
                e.health.xmlFound ||
                e.health.libsFound ||
                e.health.halRunning ||
                e.health.severity == DolbyHealthSeverity.BROKEN ||
                e.health.severity == DolbyHealthSeverity.DEGRADED
        }

    fun buildEffectiveHealthReport(
        activeConfig: TweakConfig,
        draftConfig: TweakConfig = activeConfig,
        propTruth: PropTruthReport? = null,
    ): DolbyHealthReport {
        val base = env?.health ?: DolbyHealthReport(
            severity = if (isDolbyDetected) DolbyHealthSeverity.OK else DolbyHealthSeverity.ABSENT,
            xmlFound = env?.activeXmlPath?.isNotBlank() == true,
            audioEffectAttached = isDolbyDetected,
        )
        // If Dolby is genuinely absent on this ROM/device, never promote it to BROKEN/DEGRADED due to NLSound system tweaks.
        if (base.severity == DolbyHealthSeverity.ABSENT && !isDolbyPresentOnDevice) {
            return base
        }
        val issues = base.issues
            .filterNot {
                it.code == DolbyIssueCode.BLOCKING_SYSTEM_PROPS ||
                    it.code == DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE
            }
            .toMutableList()

        if (activeConfig.isDisableAllEffects || draftConfig.isDisableAllEffects) {
            if (issues.none { it.code == DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS }) {
                issues.add(
                    0,
                    DolbyHealthIssue(
                        code = DolbyIssueCode.NLSOUND_DISABLE_ALL_EFFECTS,
                        severity = DolbyHealthSeverity.BROKEN,
                        details = "effectsPolicy=DISABLE_ALL",
                    ),
                )
            }
        }

        val propVerdict = DolbyPropSafetyEvaluator.evaluate(
            propTruth = propTruth,
            effectAttached = base.audioEffectAttached,
            dolbyPresentOnDevice = isDolbyPresentOnDevice,
        )
        if (propVerdict.blockingProps.isNotEmpty()) {
            issues.add(
                0,
                DolbyHealthIssue(
                    code = DolbyIssueCode.BLOCKING_SYSTEM_PROPS,
                    severity = DolbyHealthSeverity.BROKEN,
                    details = propVerdict.blockingProps.joinToString(", "),
                ),
            )
        }
        if (propVerdict.bypassProps.isNotEmpty()) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.NLSOUND_BYPASS_PROPS_ACTIVE,
                severity = DolbyHealthSeverity.DEGRADED,
                details = propVerdict.bypassProps.joinToString(", "),
            )
        }

        if (activeConfig.directPcmRouting || draftConfig.directPcmRouting) {
            if (issues.none { it.code == DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING }) {
                issues += DolbyHealthIssue(
                    code = DolbyIssueCode.DIRECT_PCM_BYPASS_WARNING,
                    severity = DolbyHealthSeverity.DEGRADED,
                    details = "AUDIO_OUTPUT_FLAG_DIRECT_PCM",
                )
            }
        }

        // Sync live bypass state
        if (isDolbyDetected && !dolbyProcessingEnabled && issues.none { it.code == DolbyIssueCode.DOLBY_BYPASSED_BY_USER }) {
            issues += DolbyHealthIssue(
                code = DolbyIssueCode.DOLBY_BYPASSED_BY_USER,
                severity = DolbyHealthSeverity.BYPASSED,
            )
        } else if (dolbyProcessingEnabled) {
            issues.removeAll { it.code == DolbyIssueCode.DOLBY_BYPASSED_BY_USER }
        }

        val severity = when {
            base.severity == DolbyHealthSeverity.ABSENT && issues.all { it.code == DolbyIssueCode.NO_XML_AND_NO_LIBS } ->
                DolbyHealthSeverity.ABSENT
            issues.any { it.severity == DolbyHealthSeverity.BROKEN } -> DolbyHealthSeverity.BROKEN
            issues.any { it.severity == DolbyHealthSeverity.DEGRADED } -> DolbyHealthSeverity.DEGRADED
            issues.any { it.severity == DolbyHealthSeverity.BYPASSED } -> DolbyHealthSeverity.BYPASSED
            else -> if (isDolbyDetected) DolbyHealthSeverity.OK else base.severity
        }

        return base.copy(
            severity = severity,
            blockingProps = propVerdict.blockingProps,
            bypassProps = propVerdict.bypassProps,
            issues = issues,
        )
    }

    val currentDeviceLabel: String = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()

    val realActiveTuningName: String
        get() {
            val fromDb = realActiveTuningsByPort[detectedAudioPort]
            if (!fromDb.isNullOrBlank()) return fromDb
            val doc = workingDocument
            if (doc != null) {
                resolveTuningForPortAndProfile(doc, detectedAudioPort, selectedProfileId)?.let { return it }
            }
            return selectedTuningName
        }

    val currentDiff: SemanticPatch
        get() {
            val base = baseDocument ?: return SemanticPatch("Diff", entries = emptyList())
            val work = workingDocument ?: return SemanticPatch("Diff", entries = emptyList())
            val baseSha = if (useOemStockAsBase) env?.externalMod?.oemStockSha256.orEmpty()
            else env?.externalMod?.activeSha256.orEmpty()
            return SemanticPatch.diff(base, work, name = "NLSound Dolby Diff", baseSha256 = baseSha).copy(
                deviceModel = currentDeviceLabel,
                daxVersion = env?.daxVersion.orEmpty(),
                schemaVersion = SemanticPatch.CURRENT_SCHEMA_VERSION,
                appVersionCode = BuildConfig.VERSION_CODE,
            )
        }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            detectActiveAudioRoute(autoSelect = autoFollowRoute && !userManuallySelectedRoute)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            detectActiveAudioRoute(autoSelect = autoFollowRoute && !userManuallySelectedRoute)
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            presetsDir.mkdirs()
            val loadedPeq = loadPeqStore()
            val loadedPresets = readSavedPresetsFromDisk()
            withContext(Dispatchers.Main) {
                if (peqStates.isEmpty() && loadedPeq.isNotEmpty()) {
                    peqStates = loadedPeq
                }
                savedPresets = loadedPresets
            }
        }
        detectActiveAudioRoute(autoSelect = true)
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun attachBackend(newBackend: RootBackend) {
        backend = newBackend
        autoApplyDeclinedForSession = false
        dolbyProps = emptyList()
        teeResult = null
    }

    fun setExpertMode(enabled: Boolean) {
        expertModeUnlocked = enabled
    }

    fun setDetailedMode(enabled: Boolean) {
        detailedModeEnabled = enabled
    }

    fun updateAutoFollowRoute(enabled: Boolean) {
        autoFollowRoute = enabled
        prefs.edit().putBoolean("auto_follow_route", enabled).apply()
        if (enabled) {
            userManuallySelectedRoute = false
            detectActiveAudioRoute(autoSelect = true)
        }
    }

    fun updateLivePreview(enabled: Boolean) {
        livePreviewEnabled = enabled
        prefs.edit().putBoolean("live_preview_default", enabled).apply()
    }

    fun updateAutoPersist(enabled: Boolean) {
        autoPersistEnabled = enabled
        prefs.edit().putBoolean("auto_persist_enabled", enabled).apply()
    }

    fun updateShowUnusedProfiles(enabled: Boolean) {
        showUnusedProfiles = enabled
        prefs.edit().putBoolean("show_unused_profiles", enabled).apply()
    }

    fun updateShowStockCurve(enabled: Boolean) {
        showStockCurve = enabled
        prefs.edit().putBoolean("show_stock_curve", enabled).apply()
    }

    fun updateSyncSystemProfile(enabled: Boolean) {
        syncSystemProfile = enabled
        prefs.edit().putBoolean("sync_system_profile", enabled).apply()
    }

    fun updatePredictiveBackStyle(style: PredictiveBackStyle) {
        predictiveBackStyle = style
        prefs.edit().putString("predictive_back_style", style.name).apply()
    }

    fun updatePredictiveBackFullScreenSwipe(enabled: Boolean) {
        predictiveBackFullScreenSwipe = enabled
        prefs.edit().putBoolean("predictive_back_full_screen_swipe", enabled).apply()
    }

    private fun loadQuickToggleIds(): List<QuickToggleId> {
        val raw = prefs.getString("quick_toggle_ids", null) ?: return QuickToggleId.DEFAULT_ORDER
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").mapNotNull { runCatching { QuickToggleId.valueOf(it) }.getOrNull() }.distinct()
    }

    private fun saveQuickToggleIds(list: List<QuickToggleId>) {
        quickToggleIds = list
        prefs.edit().putString("quick_toggle_ids", list.joinToString(",") { it.name }).apply()
    }

    fun addQuickToggle(id: QuickToggleId) {
        if (id !in quickToggleIds) saveQuickToggleIds(quickToggleIds + id)
    }

    fun removeQuickToggle(id: QuickToggleId) {
        saveQuickToggleIds(quickToggleIds.filterNot { it == id })
    }

    fun moveQuickToggle(id: QuickToggleId, delta: Int) {
        val list = quickToggleIds.toMutableList()
        val idx = list.indexOf(id)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target == idx) return
        list.removeAt(idx)
        list.add(target, id)
        saveQuickToggleIds(list)
    }

    fun resetQuickTogglesToDefault() = saveQuickToggleIds(QuickToggleId.DEFAULT_ORDER)

    fun isQuickToggleChecked(id: QuickToggleId): Boolean {
        val doc = workingDocument ?: return false
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId } ?: return false
        val ep = profile.endpoints[selectedEndpoint] ?: profile.endpoints.values.firstOrNull()
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }
        return when (id) {
            QuickToggleId.BASS -> ep?.getBool("bass-enhancer-enable") == true
            QuickToggleId.SURROUND -> ep?.getBool("virtualizer-enable") == true
            QuickToggleId.DIALOGUE -> ep?.getBool("dialog-enhancer-enable") == true
            QuickToggleId.LEVELER -> ep?.getBool("volume-leveler-enable") == true
            QuickToggleId.GEQ -> ep?.getBool("graphic-equalizer-enable") == true
            QuickToggleId.PEQ -> tuning?.getBool("complex-equalizer-enable") == true
            QuickToggleId.IEQ -> ep?.getBool("ieq-enable") == true
            QuickToggleId.OPTIMIZER -> tuning?.getBool("audio-optimizer-enable") == true
            QuickToggleId.VIRTUAL_BASS -> ep?.getBool("virtual-bass-process-enable") == true
            QuickToggleId.SURROUND_DECODER -> ep?.getBool("surround-decoder-enable") == true
            QuickToggleId.BASS_MBDRC -> tuning?.getBool("bass-mbdrc-enable") == true
            QuickToggleId.VOLUME_MODELER -> profile.getBool("volume-modeler-enable")
        }
    }

    fun setQuickToggleChecked(id: QuickToggleId, enabled: Boolean) {
        val doc = workingDocument ?: return
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId } ?: return
        val ep = profile.endpoints[selectedEndpoint] ?: profile.endpoints.values.firstOrNull()
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }
        val v = enabled.toString()
        when (id) {
            QuickToggleId.BASS -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "bass-enhancer-enable", v)
            QuickToggleId.SURROUND -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "virtualizer-enable", v)
            QuickToggleId.DIALOGUE -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "dialog-enhancer-enable", v)
            QuickToggleId.LEVELER -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "volume-leveler-enable", v)
            QuickToggleId.GEQ -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "graphic-equalizer-enable", v)
            QuickToggleId.PEQ -> if (tuning != null) updateTuningParam(tuning.name, "complex-equalizer-enable", v)
            QuickToggleId.IEQ -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "ieq-enable", v)
            QuickToggleId.OPTIMIZER -> if (tuning != null) updateTuningParam(tuning.name, "audio-optimizer-enable", v)
            QuickToggleId.VIRTUAL_BASS -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "virtual-bass-process-enable", v)
            QuickToggleId.SURROUND_DECODER -> if (ep != null) updateProfileEndpointParam(profile.id, ep.endpointId, "surround-decoder-enable", v)
            QuickToggleId.BASS_MBDRC -> if (tuning != null) updateTuningParam(tuning.name, "bass-mbdrc-enable", v)
            QuickToggleId.VOLUME_MODELER -> updateProfileParam(profile.id, "volume-modeler-enable", v)
        }
    }

    fun detectActiveAudioRoute(autoSelect: Boolean) {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        var routeKind = AudioRouteKind.SPEAKER
        var endpoint = "speaker"
        var mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_SPEAKER
        var preferredPort = "internal_speaker"

        val hasBle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            outputs.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER }
        val hasBtA2dp = outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        val hasUsb = outputs.any { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
        val hasWired = outputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }

        when {
            hasBle -> {
                routeKind = AudioRouteKind.BLUETOOTH_BLE
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_BLE_HEADSET
                preferredPort = "bluetooth"
            }
            hasBtA2dp -> {
                routeKind = AudioRouteKind.BLUETOOTH_A2DP
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_BLUETOOTH_A2DP
                preferredPort = "bluetooth"
            }
            hasUsb -> {
                routeKind = AudioRouteKind.USB_AUDIO
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_USB_HEADSET
                preferredPort = "usb"
            }
            hasWired -> {
                routeKind = AudioRouteKind.WIRED_HEADPHONES
                endpoint = "headphone"
                mask = DapEffectPacketEncoder.AUDIO_DEVICE_OUT_WIRED_HEADPHONE
                preferredPort = "headphone"
            }
        }

        detectedRouteKind = routeKind
        detectedAudioPort = preferredPort
        detectedAudioDeviceMask = mask
        if (autoSelect) {
            selectedEndpoint = endpoint
            workingDocument?.let { doc ->
                resolveTuningForPortAndProfile(doc, preferredPort, selectedProfileId)?.let { selectedTuningName = it }
            }
        }
        if (env != null) refreshLiveDolbyState(syncSelectedTuning = autoSelect)
    }

    fun refreshLiveDolbyState(syncSelectedTuning: Boolean = false) {
        scope.launch {
            backend.readDolbyLiveState().onSuccess { live ->
                dolbyProcessingEnabled = live.dapEnabled
                if (live.activeTuningsByPort.isNotEmpty()) realActiveTuningsByPort = live.activeTuningsByPort
                if (syncSelectedTuning) {
                    val doc = workingDocument ?: return@onSuccess
                    val port = if (selectedEndpoint == "speaker") "internal_speaker"
                    else if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
                    resolveTuningForPortAndProfile(doc, port, selectedProfileId)?.let { selectedTuningName = it }
                }
            }
        }
    }

    private fun resolveTuningForPortAndProfile(doc: DaxDocument, port: String, profileId: Int): String? {
        val profile = doc.profiles.firstOrNull { it.id == profileId }
        val profKey = profile?.name.orEmpty().lowercase()
        if (port == "internal_speaker") {
            val gameTag = when {
                profKey.contains("game1") || profileId == 3 -> "game1"
                profKey.contains("game2") || profileId == 4 -> "game2"
                else -> null
            }
            if (gameTag != null) {
                doc.tunings.firstOrNull { t ->
                    t.deviceRefs.any { it.endpointPort.equals("internal_speaker", true) && it.deviceId.lowercase().contains(gameTag) }
                }?.let { return it.name }
            }
        }

        val dbTuning = realActiveTuningsByPort[port]
        if (!dbTuning.isNullOrBlank() && doc.tunings.any { it.name == dbTuning }) return dbTuning

        val defaultDevId = when (port) {
            "internal_speaker" -> "default_speaker_portrait"
            "bluetooth" -> "default_bluetooth"
            "usb" -> "default_usb"
            else -> "default_headphone"
        }
        doc.tunings.firstOrNull { t ->
            t.deviceRefs.any { it.endpointPort.equals(port, true) && it.deviceId.equals(defaultDevId, true) }
        }?.let { return it.name }
        doc.tunings.firstOrNull { t ->
            t.deviceRefs.any { it.endpointPort.equals(port, true) }
        }?.let { return it.name }
        val epType = if (port == "internal_speaker") "speaker" else "headphone"
        return doc.tunings.firstOrNull { it.endpointType == epType }?.name
    }

    fun refreshAll() {
        scope.launch { refreshAllAndAwait() }
    }

    suspend fun refreshAllAndAwait() {
        isLoading = true
        errorMessage = null
        val probeRes = backend.probeDolbyEnvironment()
        probeRes.onFailure { t ->
            isLoading = false
            errorMessage = t.message ?: t.javaClass.simpleName
        }.onSuccess { environment ->
            env = environment
            dolbyProcessingEnabled = environment.dapEnabled
            if (environment.activeTuningsByPort.isNotEmpty()) {
                realActiveTuningsByPort = environment.activeTuningsByPort
            }
            if (environment.activeXmlPath.isBlank()) {
                isLoading = false
                workingDocument = null
                baseDocument = null
                return@onSuccess
            }
            val xmlRes = backend.loadDolbyXmlLayers(environment.activeXmlPath)
            isLoading = false
            xmlRes.onFailure { t ->
                errorMessage = t.message ?: t.javaClass.simpleName
            }.onSuccess { layers ->
                activeXmlRaw = layers.activeXml
                oemStockXmlRaw = layers.oemStockXml
                applySelectedBase(preserveEdits = false)
                if (environment.activeProfileId >= 0) selectedProfileId = environment.activeProfileId
                detectActiveAudioRoute(autoSelect = !userManuallySelectedRoute)
            }
        }
    }

    fun switchBaseLayer(useOemStock: Boolean) {
        if (useOemStock && oemStockXmlRaw.isNullOrBlank()) return
        val pendingPatch = currentDiff
        useOemStockAsBase = useOemStock
        applySelectedBase(preserveEdits = pendingPatch.entries.isNotEmpty(), patchToRebase = pendingPatch)
    }

    private fun applySelectedBase(preserveEdits: Boolean, patchToRebase: SemanticPatch? = null) {
        val raw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) oemStockXmlRaw!! else activeXmlRaw ?: return
        val parsedBase = runCatching { xmlAdapter.parse(raw) }.getOrElse {
            errorMessage = "${it.javaClass.simpleName}: ${it.message}"
            workingDocument = null
            return
        }
        baseDocument = parsedBase
        workingDocument = if (preserveEdits && patchToRebase != null && patchToRebase.entries.isNotEmpty()) {
            val rebasedXml = xmlAdapter.applyPatchLossless(raw, patchToRebase)
            runCatching { xmlAdapter.parse(rebasedXml) }.getOrDefault(parsedBase)
        } else {
            parsedBase
        }
        if (selectedTuningName.isBlank() || parsedBase.tunings.none { it.name == selectedTuningName }) {
            selectedTuningName = parsedBase.tunings.firstOrNull { it.endpointType == selectedEndpoint }?.name
                ?: parsedBase.tunings.firstOrNull()?.name.orEmpty()
        }
    }

    fun selectEndpointAndTuning(endpoint: String) {
        userManuallySelectedRoute = true
        selectedEndpoint = endpoint
        val doc = workingDocument ?: return
        val port = if (endpoint == "speaker") "internal_speaker"
        else if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
        val match = resolveTuningForPortAndProfile(doc, port, selectedProfileId)
            ?: doc.tunings.firstOrNull { it.endpointType == endpoint }?.name
        if (match != null) selectedTuningName = match
    }

    fun selectProfileAndMatchTuning(profileId: Int, profileName: String, syncWithSystem: Boolean = syncSystemProfile) {
        selectedProfileId = profileId
        val doc = workingDocument
        if (doc != null) {
            val port = if (selectedEndpoint == "speaker") "internal_speaker"
            else if (detectedAudioPort != "internal_speaker") detectedAudioPort else "headphone"
            resolveTuningForPortAndProfile(doc, port, profileId)?.let { selectedTuningName = it }
        }
        if (syncWithSystem) {
            profileSyncJob?.cancel()
            if (livePreviewEnabled && doc != null) pushFullDocumentLive(doc)
            profileSyncJob = scope.launch {
                backend.setDolbySystemProfile(profileId, profileName).onFailure { t ->
                    t.message?.let(onBanner)
                }
                delay(70L)
                val latest = workingDocument
                if (livePreviewEnabled && latest != null && selectedProfileId == profileId) {
                    pushFullDocumentLive(latest)
                }
                refreshLiveDolbyState(syncSelectedTuning = false)
            }
        }
    }

    fun toggleDolbyProcessing(enabled: Boolean) {
        if (isTogglingDolby) return
        isTogglingDolby = true
        dolbyProcessingEnabled = enabled
        scope.launch {
            backend.setDolbyBypass(bypass = !enabled).onSuccess { r ->
                if (!r.success) {
                    dolbyProcessingEnabled = !enabled
                    onBanner(r.message)
                }
            }.onFailure { t ->
                dolbyProcessingEnabled = !enabled
                t.message?.let(onBanner)
            }
            isTogglingDolby = false
        }
    }

    // --- Live Parameter Editors ---

    fun updateGeqBand(presetId: Int, bandIndex: Int, rawGain: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("graphic-equalizer-bands")
        val clamped = spec?.clampForTier(rawGain, expertModeUnlocked) ?: rawGain
        val updatedGeqs = doc.geqPresets.map { g ->
            if (g.id != presetId) g else g.copy(bands = g.bands.mapIndexed { i, b ->
                if (i == bandIndex) EqBand(b.frequencyHz, clamped) else b
            })
        }
        workingDocument = doc.copy(geqPresets = updatedGeqs)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            val preset = updatedGeqs.firstOrNull { it.id == presetId } ?: return
            val geqEnabled = workingDocument?.profiles?.firstOrNull { it.id == selectedProfileId }
                ?.endpoints?.get(selectedEndpoint)?.getBool("graphic-equalizer-enable") ?: true
            val geonFourcc = ParameterRegistry.findByTag("graphic-equalizer-enable")?.fourcc ?: 0
            val cmds = buildList {
                DapEffectPacketEncoder.profileGlobalDevices().forEach { add(DapEffectPacketEncoder.encodeGeqBands(it, preset.bands)) }
                if (geqEnabled && geonFourcc != 0) {
                    DapEffectPacketEncoder.endpointOnlyDevices(selectedEndpoint).forEach { add(DapEffectPacketEncoder.encodeScalar(it, geonFourcc, 1)) }
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    private fun resolveParamUpdate(xmlTag: String, rawValue: String): Pair<ParameterSpec?, String>? {
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return null
        val finalValue = rawValue.toIntOrNull()?.let { spec?.clampForTier(it, expertModeUnlocked)?.toString() } ?: rawValue
        return spec to finalValue
    }

    private fun rawParamEntry(
        tag: String,
        value: String,
        previous: RawParamEntry? = null,
    ): RawParamEntry = RawParamEntry(tag, value, previous?.attributes ?: mapOf("value" to value))

    private fun encodedScalarInt(value: String): Int? = when {
        value.equals("true", true) -> 1
        value.equals("false", true) -> 0
        else -> value.toIntOrNull()
    }

    fun updateOptimizerBand(tuningName: String, bandIndex: Int, leftRaw: Int, rightRaw: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("audio-optimizer-bands")
        val cl = spec?.clampForTier(leftRaw, expertModeUnlocked) ?: leftRaw
        val cr = spec?.clampForTier(rightRaw, expertModeUnlocked) ?: rightRaw
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else t.copy(
                optimizerBands = t.optimizerBands.mapIndexed { i, b ->
                    if (i == bandIndex) b.copy(gainLeftRaw = cl, gainRightRaw = cr) else b
                },
            )
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
                .map { DapEffectPacketEncoder.encodeAudioOptimizerBands(it, tuning.optimizerBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateRegulatorBand(tuningName: String, bandIndex: Int, thresholdLowRaw: Int, thresholdHighRaw: Int, isolated: Boolean) {
        if (!expertModeUnlocked) return
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("regulator-tuning")
        val cLow = spec?.clampForTier(thresholdLowRaw, true) ?: thresholdLowRaw
        val cHigh = (spec?.clampForTier(thresholdHighRaw, true) ?: thresholdHighRaw).coerceAtLeast(cLow)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else t.copy(
                regulatorBands = t.regulatorBands.mapIndexed { i, b ->
                    if (i == bandIndex) b.copy(thresholdLowRaw = cLow, thresholdHighRaw = cHigh, isolatedBand = isolated) else b
                },
            )
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
                .map { DapEffectPacketEncoder.encodeRegulatorBands(it, tuning.regulatorBands) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningParam(tuningName: String, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val (spec, finalValue) = resolveParamUpdate(xmlTag, rawValue) ?: return

        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                val old = map[xmlTag]
                map[xmlTag] = rawParamEntry(xmlTag, finalValue, old)
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val intVal = encodedScalarInt(finalValue) ?: return
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = buildList {
                for (dev in DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)) {
                    if (xmlTag == "virtual-bass-mode" && intVal > 0) {
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBON, 1))
                    }
                    if (xmlTag == "complex-equalizer-enable" && intVal == 1) {
                        val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
                        val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
                        if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                            add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR))
                        }
                    }
                    add(DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal))
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    // --- 77-bin Hybrid QMF Complex EQ (10-band PEQ / Draw) ---

    private fun loadPeqStore(): Map<String, ComplexEqTuningState> = runCatching {
        if (!peqStoreFile.exists()) emptyMap() else ComplexEqEngine.deserializeStore(peqStoreFile.readText())
    }.getOrDefault(emptyMap())

    private fun savePeqStore(map: Map<String, ComplexEqTuningState>) {
        val _ = runCatching { peqStoreFile.writeText(ComplexEqEngine.serializeStore(map)) }
    }

    fun getComplexEqState(tuningName: String): ComplexEqTuningState {
        peqStates[tuningName]?.let { return it }
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName }
        val oemL = baseTuning?.getIntList("complex-equalizer-tuning-left").orEmpty()
        val oemR = baseTuning?.getIntList("complex-equalizer-tuning-right").orEmpty()
        return ComplexEqTuningState(
            baseMode = if (ComplexEqEngine.hasNonFlatOemCurve(oemL, oemR)) ComplexEqBaseMode.OVERLAY_OEM else ComplexEqBaseMode.FLAT,
        )
    }

    fun updateComplexEqState(
        tuningName: String,
        newState: ComplexEqTuningState,
        persistStore: Boolean = true,
        sendLiveNow: Boolean = true,
        autoEnable: Boolean = false,
    ) {
        val doc = workingDocument ?: return
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName }
        val oemL = baseTuning?.getIntList("complex-equalizer-tuning-left")
        val oemR = baseTuning?.getIntList("complex-equalizer-tuning-right")

        val updatedMap = peqStates.toMutableMap().apply { put(tuningName, newState) }
        peqStates = updatedMap
        if (persistStore) savePeqStore(updatedMap)

        val compiled = ComplexEqEngine.compile(newState, oemL, oemR)
        val leftCsv = compiled.leftRaw.joinToString(",")
        val rightCsv = compiled.rightRaw.joinToString(",")

        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["complex-equalizer-tuning-left"] = RawParamEntry("complex-equalizer-tuning-left", leftCsv, mapOf("value" to leftCsv))
                map["complex-equalizer-tuning-right"] = RawParamEntry("complex-equalizer-tuning-right", rightCsv, mapOf("value" to rightCsv))
                if (autoEnable) map["complex-equalizer-enable"] = RawParamEntry("complex-equalizer-enable", "true", mapOf("value" to "true"))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        if (persistStore) scheduleAutoPersist()
        if (livePreviewEnabled && sendLiveNow) {
            sendComplexEqLiveFast(tuningName, compiled.leftRaw, compiled.rightRaw, forceEnable = autoEnable)
        }
    }

    fun sendComplexEqLiveFast(tuningName: String, leftRaw: List<Int>, rightRaw: List<Int>, forceEnable: Boolean = false) {
        if (!livePreviewEnabled) return
        val tuning = workingDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val isEnabled = tuning.getBool("complex-equalizer-enable")
        val cmds = buildList {
            for (dev in DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)) {
                add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, leftRaw, rightRaw))
                if (isEnabled || forceEnable) add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_CEON, 1))
            }
        }
        sendLive(DapEffectPacketEncoder.encodePacket(cmds))
    }

    fun resetComplexEqToFlat(tuningName: String) {
        val current = getComplexEqState(tuningName)
        updateComplexEqState(
            tuningName = tuningName,
            newState = ComplexEqTuningState(
                mode = current.mode,
                phaseMode = current.phaseMode,
                baseMode = ComplexEqBaseMode.FLAT,
                preampDb = 0f,
                delayRightMs = 0f,
                filters = ComplexEqTuningState.defaultFilters(),
                drawLeftDb = List(ComplexEqEngine.BIN_COUNT) { 0f },
                drawRightDb = List(ComplexEqEngine.BIN_COUNT) { 0f },
                drawLinked = true,
            ),
            persistStore = true,
            sendLiveNow = true,
            autoEnable = false,
        )
    }

    fun resetComplexEqToOem(tuningName: String) {
        val doc = workingDocument ?: return
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val updatedMap = peqStates.toMutableMap().apply { remove(tuningName) }
        peqStates = updatedMap
        savePeqStore(updatedMap)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                baseTuning.params["complex-equalizer-tuning-left"]?.let { map["complex-equalizer-tuning-left"] = it }
                baseTuning.params["complex-equalizer-tuning-right"]?.let { map["complex-equalizer-tuning-right"] = it }
                baseTuning.params["complex-equalizer-enable"]?.let { map["complex-equalizer-enable"] = it }
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
            val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
            val ceqOn = if (tuning.getBool("complex-equalizer-enable")) 1 else 0
            val cmds = buildList {
                for (dev in DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)) {
                    if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                        add(DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR))
                    }
                    add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_CEON, ceqOn))
                }
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningIntArrayParam(tuningName: String, xmlTag: String, values: List<Int>) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return
        val clamped = values.map { spec?.clampForTier(it, expertModeUnlocked) ?: it }
        val csv = clamped.joinToString(",")
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map[xmlTag] = RawParamEntry(xmlTag, csv, mapOf("value" to csv))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()
        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType).map { dev ->
                if (xmlTag == "regulator-stress-amount") DapEffectPacketEncoder.encodeRegulatorStressAmount(dev, clamped)
                else DapEffectPacketEncoder.encodeIntArray(dev, spec.fourcc, clamped.toIntArray())
            }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateTuningAttrParam(tuningName: String, xmlTag: String, attrs: Map<String, Int>, wireOrderedValues: IntArray) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag(xmlTag)
        if (spec?.safetyTier == SafetyTier.EXPERT_HARDWARE_RISK && !expertModeUnlocked) return
        val strAttrs = attrs.mapValues { it.value.toString() }
        val encodedVal = strAttrs.entries.joinToString(",") { "${it.key}=${it.value}" }
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map[xmlTag] = RawParamEntry(xmlTag, encodedVal, strAttrs)
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()
        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
                .map { DapEffectPacketEncoder.encodeIntArray(it, spec.fourcc, wireOrderedValues) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateBassMbdrcBand(tuningName: String, bandIndex: Int, updatedBand: BassMbdrcBand) {
        val doc = workingDocument ?: return
        val tuning = doc.tunings.firstOrNull { it.name == tuningName } ?: return
        val current = tuning.getBassMbdrcBands()
        if (bandIndex !in current.indices) return
        updateAllBassMbdrcBands(tuningName, current.mapIndexed { i, band ->
            if (i == bandIndex) updatedBand else band
        })
    }

    fun updateAllBassMbdrcBands(tuningName: String, bands: List<BassMbdrcBand>) {
        val doc = workingDocument ?: return
        val tuning = doc.tunings.firstOrNull { it.name == tuningName } ?: return
        val current = tuning.getBassMbdrcBands()
        val fallback = bands.lastOrNull() ?: current.lastOrNull() ?: return
        val normalized = List(BassMbdrcBand.BAND_COUNT) { i ->
            bands.getOrNull(i) ?: current.getOrNull(i) ?: fallback
        }
        val csv = BassMbdrcBand.serializeAll(normalized)
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["bass-mbdrc-tuning"] = RawParamEntry("bass-mbdrc-tuning", csv, mapOf("value" to csv))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()

        if (livePreviewEnabled) {
            val devices = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
            val cmds = devices.map { dev -> DapEffectPacketEncoder.encodeBassMbdrcTuning(dev, normalized) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun resetBassMbdrcBands(tuningName: String) {
        val baseTuning = baseDocument?.tunings?.firstOrNull { it.name == tuningName } ?: return
        val baseBands = baseTuning.getBassMbdrcBands()
        if (baseBands.isEmpty()) return
        updateAllBassMbdrcBands(tuningName, baseBands)
    }

    fun updateSibilanceAmounts(tuningName: String, left: List<Int>, right: List<Int>) {
        val doc = workingDocument ?: return
        val clampedL = left.map { it.coerceIn(-560, 0) }
        val clampedR = right.map { it.coerceIn(-560, 0) }
        val csvL = clampedL.joinToString(",")
        val csvR = clampedR.joinToString(",")
        val updatedTunings = doc.tunings.map { t ->
            if (t.name != tuningName) t else {
                val map = t.params.toMutableMap()
                map["regulator-sibilance-suppress-amounts-left"] = RawParamEntry("regulator-sibilance-suppress-amounts-left", csvL, mapOf("value" to csvL))
                map["regulator-sibilance-suppress-amounts-right"] = RawParamEntry("regulator-sibilance-suppress-amounts-right", csvR, mapOf("value" to csvR))
                t.copy(params = map)
            }
        }
        workingDocument = doc.copy(tunings = updatedTunings)
        scheduleAutoPersist()
        if (livePreviewEnabled) {
            val tuning = updatedTunings.firstOrNull { it.name == tuningName } ?: return
            val cmds = DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)
                .map { DapEffectPacketEncoder.encodeSibilanceAmounts(it, clampedL, clampedR) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateProfileParam(profileId: Int, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val (spec, finalValue) = resolveParamUpdate(xmlTag, rawValue) ?: return
        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val params = p.params.toMutableMap()
                params[xmlTag] = rawParamEntry(xmlTag, finalValue)
                p.copy(params = params)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()
        if (livePreviewEnabled && spec != null && spec.fourcc != 0) {
            val intVal = encodedScalarInt(finalValue) ?: return
            val cmds = DapEffectPacketEncoder.profileGlobalDevices().map { DapEffectPacketEncoder.encodeScalar(it, spec.fourcc, intVal) }
            sendLive(DapEffectPacketEncoder.encodePacket(cmds))
        }
    }

    fun updateProfileEndpointIeqPreset(profileId: Int, endpointId: String, ieqPresetId: Int) {
        val doc = workingDocument ?: return
        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val eps = p.endpoints.toMutableMap()
                val ep = eps[endpointId] ?: return@map p
                val params = ep.params.toMutableMap()
                params["ieq-enable"] = RawParamEntry("ieq-enable", "true", mapOf("value" to "true"))
                eps[endpointId] = ep.copy(selectedIeqPresetId = ieqPresetId, params = params)
                p.copy(endpoints = eps)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()
        if (livePreviewEnabled) sendIeqFullSync(profileId, endpointId, explicitPresetId = ieqPresetId)
    }

    fun updateProfileIeqPreset(profileId: Int, ieqPresetId: Int) {
        val doc = workingDocument ?: return
        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else p.copy(selectedIeqPresetId = ieqPresetId)
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()
        if (livePreviewEnabled) sendIeqFullSync(profileId, selectedEndpoint, explicitPresetId = ieqPresetId)
    }

    fun updateIeqBand(presetId: Int, bandIndex: Int, rawGain: Int) {
        val doc = workingDocument ?: return
        val spec = ParameterRegistry.findByTag("ieq-bands")
        val clamped = spec?.clampForTier(rawGain, expertModeUnlocked) ?: rawGain
        val updatedIeqs = doc.ieqPresets.map { g ->
            if (g.id != presetId) g else g.copy(bands = g.bands.mapIndexed { i, b ->
                if (i == bandIndex) EqBand(b.frequencyHz, clamped) else b
            })
        }
        workingDocument = doc.copy(ieqPresets = updatedIeqs)
        scheduleAutoPersist()
        if (livePreviewEnabled) sendIeqFullSync(selectedProfileId, selectedEndpoint, explicitPresetId = presetId)
    }

    fun resetIeqPreset(presetId: Int) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val basePreset = base.ieqPresets.firstOrNull { it.id == presetId } ?: return
        workingDocument = doc.copy(ieqPresets = doc.ieqPresets.map { if (it.id == presetId) basePreset else it })
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) sendIeqFullSync(selectedProfileId, selectedEndpoint, explicitPresetId = presetId)
    }

    private fun sendIeqFullSync(profileId: Int, endpointId: String, explicitPresetId: Int? = null) {
        val doc = workingDocument ?: return
        val ep = doc.profiles.firstOrNull { it.id == profileId }?.endpoints?.get(endpointId)
        val ieqEnabled = ep?.getBool("ieq-enable") ?: true
        val ieqAmount = (ep?.getInt("ieq-amount", 5) ?: 5).coerceIn(0, 16)
        val presetId = explicitPresetId ?: ep?.selectedIeqPresetId ?: doc.ieqPresets.firstOrNull()?.id
        val preset = doc.ieqPresets.firstOrNull { it.id == presetId } ?: doc.ieqPresets.firstOrNull()
        val ieonFourcc = ParameterRegistry.findByTag("ieq-enable")?.fourcc ?: 0
        val ieaFourcc = ParameterRegistry.findByTag("ieq-amount")?.fourcc ?: 0
        val cmds = buildList {
            for (dev in DapEffectPacketEncoder.endpointOnlyDevices(endpointId)) {
                if (preset != null && ieqEnabled) add(DapEffectPacketEncoder.encodeIeqBands(dev, preset.bands))
                if (ieaFourcc != 0 && ieqEnabled) add(DapEffectPacketEncoder.encodeScalar(dev, ieaFourcc, ieqAmount))
                if (ieonFourcc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, ieonFourcc, if (ieqEnabled) 1 else 0))
            }
        }
        if (cmds.isNotEmpty()) sendLive(DapEffectPacketEncoder.encodePacket(cmds))
    }

    fun updateProfileEndpointParam(profileId: Int, endpointId: String, xmlTag: String, rawValue: String) {
        val doc = workingDocument ?: return
        val (spec, finalValue) = resolveParamUpdate(xmlTag, rawValue) ?: return
        val updatedProfiles = doc.profiles.map { p ->
            if (p.id != profileId) p else {
                val eps = p.endpoints.toMutableMap()
                val ep = eps[endpointId] ?: return@map p
                val params = ep.params.toMutableMap()
                params[xmlTag] = rawParamEntry(xmlTag, finalValue)
                eps[endpointId] = ep.copy(params = params)
                p.copy(endpoints = eps)
            }
        }
        workingDocument = doc.copy(profiles = updatedProfiles)
        scheduleAutoPersist()
        if (!livePreviewEnabled) return

        val devices = DapEffectPacketEncoder.endpointOnlyDevices(endpointId)
        val activeTuning = workingDocument?.tunings?.firstOrNull { it.name == selectedTuningName }
            ?: workingDocument?.tunings?.firstOrNull { it.endpointType == endpointId }

        when (xmlTag) {
            "ieq-enable", "ieq-amount" -> { sendIeqFullSync(profileId, endpointId); return }
            "virtual-bass-process-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val vbMode = if (enabled) (activeTuning?.getInt("virtual-bass-mode", 3) ?: 3).coerceAtLeast(1) else 0
                val cmds = buildList {
                    for (dev in devices) {
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBON, if (enabled) 1 else 0))
                        add(DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBM, vbMode))
                    }
                }
                sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
            "virtualizer-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val cmds = devices.map {
                    DapEffectPacketEncoder.encodeOutputMode(it, enabled, endpointId, activeTuning?.monoDevice ?: false, activeTuning?.outputMixMatrix.orEmpty())
                }
                sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
            "bass-enhancer-enable" -> {
                val enabled = finalValue.equals("true", true) || finalValue == "1"
                val beonFc = ParameterRegistry.findByTag("bass-enhancer-enable")?.fourcc ?: 0
                val bebFc = ParameterRegistry.findByTag("bass-enhancer-boost")?.fourcc ?: 0
                val becfFc = ParameterRegistry.findByTag("bass-enhancer-cutoff-frequency")?.fourcc ?: 0
                val bewFc = ParameterRegistry.findByTag("bass-enhancer-width")?.fourcc ?: 0
                val cmds = buildList {
                    for (dev in devices) {
                        if (enabled && activeTuning != null) {
                            if (bebFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, bebFc, activeTuning.getInt("bass-enhancer-boost", 112)))
                            if (becfFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, becfFc, activeTuning.getInt("bass-enhancer-cutoff-frequency", 105)))
                            if (bewFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, bewFc, activeTuning.getInt("bass-enhancer-width", 2)))
                        }
                        if (beonFc != 0) add(DapEffectPacketEncoder.encodeScalar(dev, beonFc, if (enabled) 1 else 0))
                    }
                }
                if (cmds.isNotEmpty()) sendLive(DapEffectPacketEncoder.encodePacket(cmds))
                return
            }
        }

        if (spec != null && spec.fourcc != 0) {
            val intVal = when {
                finalValue.equals("true", true) -> 1
                finalValue.equals("false", true) -> 0
                else -> finalValue.toIntOrNull() ?: return
            }
            sendLive(DapEffectPacketEncoder.encodePacket(devices.map { DapEffectPacketEncoder.encodeScalar(it, spec.fourcc, intVal) }))
        }
    }

    fun resetGeqPreset(presetId: Int) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val basePreset = base.geqPresets.firstOrNull { it.id == presetId } ?: return
        workingDocument = doc.copy(geqPresets = doc.geqPresets.map { if (it.id == presetId) basePreset else it })
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            sendLive(DapEffectPacketEncoder.encodePacket(DapEffectPacketEncoder.profileGlobalDevices().map { DapEffectPacketEncoder.encodeGeqBands(it, basePreset.bands) }))
        }
    }

    fun resetOptimizerBands(tuningName: String) {
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val baseTuning = base.tunings.firstOrNull { it.name == tuningName } ?: return
        workingDocument = doc.copy(tunings = doc.tunings.map { if (it.name == tuningName) it.copy(optimizerBands = baseTuning.optimizerBands) else it })
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            sendLive(DapEffectPacketEncoder.encodePacket(DapEffectPacketEncoder.endpointOnlyDevices(baseTuning.endpointType).map { DapEffectPacketEncoder.encodeAudioOptimizerBands(it, baseTuning.optimizerBands) }))
        }
    }

    fun resetRegulatorBands(tuningName: String) {
        if (!expertModeUnlocked) return
        val base = baseDocument ?: return
        val doc = workingDocument ?: return
        val baseTuning = base.tunings.firstOrNull { it.name == tuningName } ?: return
        workingDocument = doc.copy(tunings = doc.tunings.map { if (it.name == tuningName) it.copy(regulatorBands = baseTuning.regulatorBands) else it })
        scheduleAutoPersist(promptIfNotInstalled = false)
        if (livePreviewEnabled) {
            sendLive(DapEffectPacketEncoder.encodePacket(DapEffectPacketEncoder.endpointOnlyDevices(baseTuning.endpointType).map { DapEffectPacketEncoder.encodeRegulatorBands(it, baseTuning.regulatorBands) }))
        }
    }

    private fun pushFullDocumentLive(doc: DaxDocument) {
        val cmds = mutableListOf<DapEffectPacketEncoder.ParamCommand>()
        val globalDevs = DapEffectPacketEncoder.profileGlobalDevices()
        val epDevs = DapEffectPacketEncoder.endpointOnlyDevices(selectedEndpoint)
        val profile = doc.profiles.firstOrNull { it.id == selectedProfileId }
        val ep = profile?.endpoints?.get(selectedEndpoint)
        val tuning = doc.tunings.firstOrNull { it.name == selectedTuningName }
            ?: doc.tunings.firstOrNull { it.endpointType == selectedEndpoint }

        if (ep != null) {
            val vbEn = ep.getBool("virtual-bass-process-enable")
            epDevs.forEach { cmds += DapEffectPacketEncoder.encodeScalar(it, ParameterRegistry.FOURCC_VBON, if (vbEn) 1 else 0) }
        }
        if (profile != null) {
            for ((tag, entry) in profile.params) {
                val spec = ParameterRegistry.findByTag(tag) ?: continue
                if (spec.fourcc == 0) continue
                val intVal = when {
                    entry.value.equals("true", true) -> 1
                    entry.value.equals("false", true) -> 0
                    else -> entry.value.toIntOrNull() ?: continue
                }
                globalDevs.forEach { cmds += DapEffectPacketEncoder.encodeScalar(it, spec.fourcc, intVal) }
            }
        }
        doc.geqPresets.firstOrNull { it.id == selectedProfileId }?.let { geq ->
            globalDevs.forEach { cmds += DapEffectPacketEncoder.encodeGeqBands(it, geq.bands) }
        }
        if (ep != null) {
            val vbEn = ep.getBool("virtual-bass-process-enable")
            val virtEn = ep.getBool("virtualizer-enable")
            val ieqEn = ep.getBool("ieq-enable")
            val ieqPreset = doc.ieqPresets.firstOrNull { it.id == ep.selectedIeqPresetId } ?: doc.ieqPresets.firstOrNull()
            for ((tag, entry) in ep.params) {
                if (tag == "virtual-bass-process-enable" || tag == "virtualizer-enable") continue
                val spec = ParameterRegistry.findByTag(tag) ?: continue
                if (spec.fourcc == 0) continue
                val intVal = when {
                    entry.value.equals("true", true) -> 1
                    entry.value.equals("false", true) -> 0
                    else -> entry.value.toIntOrNull() ?: continue
                }
                epDevs.forEach { cmds += DapEffectPacketEncoder.encodeScalar(it, spec.fourcc, intVal) }
            }
            if (ieqPreset != null) epDevs.forEach { cmds += DapEffectPacketEncoder.encodeIeqBands(it, ieqPreset.bands) }
            epDevs.forEach { dev ->
                cmds += DapEffectPacketEncoder.encodeOutputMode(dev, virtEn, selectedEndpoint, tuning?.monoDevice ?: false, tuning?.outputMixMatrix.orEmpty())
                cmds += DapEffectPacketEncoder.encodeScalar(dev, ParameterRegistry.FOURCC_VBM, if (vbEn) (tuning?.getInt("virtual-bass-mode", 3) ?: 3) else 0)
                if (!ieqEn) {
                    val ieonFc = ParameterRegistry.findByTag("ieq-enable")?.fourcc ?: 0
                    if (ieonFc != 0) cmds += DapEffectPacketEncoder.encodeScalar(dev, ieonFc, 0)
                }
            }
        }
        if (tuning != null) {
            for (dev in DapEffectPacketEncoder.endpointOnlyDevices(tuning.endpointType)) {
                if (tuning.optimizerBands.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeAudioOptimizerBands(dev, tuning.optimizerBands)
                if (tuning.regulatorBands.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeRegulatorBands(dev, tuning.regulatorBands)
                val mbdrc = tuning.getBassMbdrcBands()
                if (mbdrc.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeBassMbdrcTuning(dev, mbdrc)
                val sibL = tuning.getIntList("regulator-sibilance-suppress-amounts-left")
                val sibR = tuning.getIntList("regulator-sibilance-suppress-amounts-right")
                if (sibL.size == 6 && sibR.size == 6) cmds += DapEffectPacketEncoder.encodeSibilanceAmounts(dev, sibL, sibR)
                val stress = tuning.getIntList("regulator-stress-amount")
                if (stress.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeRegulatorStressAmount(dev, stress)
                val srcLow = tuning.getAttrInt("virtual-bass-src-freqs", "frequency_low", -1)
                val srcHigh = tuning.getAttrInt("virtual-bass-src-freqs", "frequency_high", -1)
                if (srcLow >= 0 && srcHigh >= 0) cmds += DapEffectPacketEncoder.encodeIntArray(dev, ParameterRegistry.FOURCC_VBSF, intArrayOf(srcLow, srcHigh))
                val mixLow = tuning.getAttrInt("virtual-bass-mix-freqs", "frequency_low", -1)
                val mixHigh = tuning.getAttrInt("virtual-bass-mix-freqs", "frequency_high", -1)
                if (mixLow >= 0 && mixHigh >= 0) cmds += DapEffectPacketEncoder.encodeIntArray(dev, ParameterRegistry.FOURCC_VBMF, intArrayOf(mixLow, mixHigh))
                if (tuning.params.containsKey("virtual-bass-subgains")) {
                    cmds += DapEffectPacketEncoder.encodeIntArray(
                        dev,
                        ParameterRegistry.FOURCC_VBHG,
                        intArrayOf(
                            tuning.getAttrInt("virtual-bass-subgains", "harmonic_2", -6),
                            tuning.getAttrInt("virtual-bass-subgains", "harmonic_3", -30),
                            tuning.getAttrInt("virtual-bass-subgains", "harmonic_4", -192),
                        ),
                    )
                }
                val ceqL = tuning.getIntList("complex-equalizer-tuning-left")
                val ceqR = tuning.getIntList("complex-equalizer-tuning-right")
                if (ceqL.size == ComplexEqEngine.RAW_CHANNEL_LEN || ceqR.size == ComplexEqEngine.RAW_CHANNEL_LEN) {
                    cmds += DapEffectPacketEncoder.encodeComplexEqTuning(dev, ceqL, ceqR)
                }
                for ((tag, entry) in tuning.params) {
                    if (tag in setOf(
                            "virtual-bass-mode", "bass-mbdrc-tuning", "regulator-stress-amount",
                            "regulator-sibilance-suppress-amounts-left", "regulator-sibilance-suppress-amounts-right",
                            "virtual-bass-src-freqs", "virtual-bass-mix-freqs", "virtual-bass-subgains",
                        )
                    ) continue
                    val spec = ParameterRegistry.findByTag(tag) ?: continue
                    if (spec.fourcc == 0) continue
                    if (spec.unit == ParamUnit.INT_ARRAY) {
                        val arr = tuning.getIntList(tag)
                        if (arr.isNotEmpty()) cmds += DapEffectPacketEncoder.encodeIntArray(dev, spec.fourcc, arr.toIntArray())
                    } else {
                        val intVal = when {
                            entry.value.equals("true", true) -> 1
                            entry.value.equals("false", true) -> 0
                            else -> entry.value.toIntOrNull() ?: continue
                        }
                        cmds += DapEffectPacketEncoder.encodeScalar(dev, spec.fourcc, intVal)
                    }
                }
            }
        }
        if (cmds.isNotEmpty()) sendLive(DapEffectPacketEncoder.encodePacket(cmds))
    }

    fun panicRestoreLive(bannerMessage: String) {
        val base = baseDocument ?: return
        workingDocument = base
        pushFullDocumentLive(base)
        scheduleAutoPersist(promptIfNotInstalled = false)
        onBanner(bannerMessage)
    }

    // --- Unified Persistence (`nlsound_engine`) ---

    private fun scheduleAutoPersist(promptIfNotInstalled: Boolean = true) {
        if (!autoPersistEnabled) return
        val environment = env ?: return
        if (!environment.dolbyOverlayInstalled) {
            if (promptIfNotInstalled && !autoApplyDeclinedForSession && !showFirstAutoApplyDialog && currentDiff.entries.isNotEmpty()) {
                showFirstAutoApplyDialog = true
            }
            return
        }
        autoPersistJob?.cancel()
        autoPersistJob = scope.launch {
            delay(650L)
            runPersistNow(firstInstallBanner = null)
        }
    }

    fun confirmFirstAutoApply(firstInstallBanner: String) {
        showFirstAutoApplyDialog = false
        autoApplyDeclinedForSession = false
        scope.launch { runPersistNow(firstInstallBanner = firstInstallBanner) }
    }

    fun dismissFirstAutoApply() {
        showFirstAutoApplyDialog = false
        autoApplyDeclinedForSession = true
    }

    fun commitManuallyNow(successBanner: String) {
        scope.launch { runPersistNow(firstInstallBanner = successBanner) }
    }

    fun flushPendingAutoPersist() {
        if (autoPersistJob?.isActive == true && env?.dolbyOverlayInstalled == true) {
            autoPersistJob?.cancel()
            scope.launch { runPersistNow(firstInstallBanner = null) }
        }
    }

    private suspend fun runPersistNow(firstInstallBanner: String?) {
        val environment = env ?: return
        val baseRaw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) oemStockXmlRaw!! else activeXmlRaw ?: return
        if (autoPersistInFlight) {
            autoPersistDirtyWhileInFlight = true
            return
        }
        val patchedXml = xmlAdapter.applyPatchLossless(baseRaw, currentDiff)
        autoPersistInFlight = true
        isAutoSaving = true
        backend.commitDolbySystemlessXml(
            targetXmlPath = environment.activeXmlPath,
            patchedXml = patchedXml,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
        ).onSuccess {
            if (env?.dolbyOverlayInstalled != true) env = env?.copy(dolbyOverlayInstalled = true)
            onModuleMutated()
            if (firstInstallBanner != null) onBanner(firstInstallBanner)
        }.onFailure { err ->
            err.message?.let(onBanner)
        }
        autoPersistInFlight = false
        isAutoSaving = false
        if (autoPersistDirtyWhileInFlight) {
            autoPersistDirtyWhileInFlight = false
            runPersistNow(firstInstallBanner = null)
        }
    }

    fun clearDolbyOverlayOnly(onDone: (String) -> Unit = {}) {
        autoPersistJob?.cancel()
        autoApplyDeclinedForSession = false
        scope.launch {
            backend.clearDolbyOverlayOnly().onSuccess { msg ->
                onModuleMutated()
                onDone(msg)
                refreshAll()
            }.onFailure { err ->
                err.message?.let(onBanner)
            }
        }
    }

    fun runTeeVerification() {
        if (isTeeRunning) return
        isTeeRunning = true
        scope.launch {
            backend.captureDolbyTeeVerification()
                .onSuccess { teeResult = it }
                .onFailure { teeResult = TeeVerificationResult(false, emptyList(), emptyMap(), it.message ?: "error") }
            isTeeRunning = false
        }
    }

    fun scanDolbyProperties() {
        if (isScanningProps) return
        isScanningProps = true
        scope.launch {
            backend.scanDolbyProperties()
                .onSuccess { dolbyProps = it }
                .onFailure { it.message?.let(onBanner) }
            isScanningProps = false
        }
    }

    fun setDolbyProperty(key: String, value: String, persistToModule: Boolean) {
        scope.launch {
            backend.setDolbyProperty(
                key = key,
                value = value,
                persistToModule = persistToModule,
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
            ).onSuccess { msg ->
                onBanner(msg)
                scanDolbyProperties()
                if (persistToModule) {
                    onModuleMutated()
                    refreshAll()
                }
            }.onFailure { err ->
                err.message?.let(onBanner)
            }
        }
    }

    // --- Presets ---

    fun saveCurrentAsPreset(name: String, savedBanner: String) {
        val cleanName = name.trim().ifBlank { "Preset_${System.currentTimeMillis() / 1000}" }
        val patch = currentDiff.copy(name = cleanName)
        val fileName = cleanName.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        File(presetsDir, fileName).writeText(patch.toJson())
        reloadSavedPresets()
        onBanner(savedBanner)
    }

    fun applyPreset(patch: SemanticPatch, appliedBanner: String) {
        val baseRaw = if (useOemStockAsBase && !oemStockXmlRaw.isNullOrBlank()) oemStockXmlRaw!! else activeXmlRaw ?: return
        val patchedXml = xmlAdapter.applyPatchLossless(baseRaw, patch)
        val parsed = runCatching { xmlAdapter.parse(patchedXml) }.getOrElse {
            it.message?.let(onBanner)
            return
        }
        workingDocument = parsed
        scheduleAutoPersist()
        if (livePreviewEnabled) pushFullDocumentLive(parsed)
        onBanner(appliedBanner)
    }

    fun parsePresetJson(json: String): SemanticPatch? =
        runCatching { SemanticPatch.fromJson(json) }.getOrNull()?.takeIf { it.entries.isNotEmpty() }

    fun saveAndApplyImportedPreset(patch: SemanticPatch, appliedBanner: String, incompatibleBanner: String) {
        if (!patch.isSchemaCompatible()) {
            onBanner(incompatibleBanner)
            return
        }
        val fileName = patch.name.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        presetsDir.mkdirs()
        File(presetsDir, fileName).writeText(patch.toJson())
        reloadSavedPresets()
        applyPreset(patch, appliedBanner)
    }

    fun deletePreset(patch: SemanticPatch) {
        val fileName = patch.name.replace(Regex("[^a-zA-Z0-9._-]"), "_") + ".json"
        File(presetsDir, fileName).delete()
        reloadSavedPresets()
    }

    private fun readSavedPresetsFromDisk(): List<SemanticPatch> =
        presetsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { runCatching { SemanticPatch.fromJson(it.readText()) }.getOrNull() }
            .orEmpty()

    fun reloadSavedPresets() {
        savedPresets = readSavedPresetsFromDisk()
    }

    fun showStatus(msg: String) = onBanner(msg)

    private fun sendLive(packet: ByteArray) {
        scope.launch {
            backend.applyDolbyLivePacket(packet)
                .onSuccess { lastLiveStatus = it.message }
                .onFailure { lastLiveStatus = it.message }
        }
    }

    fun release() {
        autoPersistJob?.cancel()
        profileSyncJob?.cancel()
        val _ = runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
    }
}
