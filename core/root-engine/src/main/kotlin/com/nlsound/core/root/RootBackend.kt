package com.nlsound.core.root

import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TweakConfig

/**
 * Unified backend contract for ALL privileged system audio + Dolby Atmos operations.
 * Implemented by [RealRootBackend] (UID-0 NLSoundRootService + libsu Shell).
 */
interface RootBackend {
    val tinymixPath: String
    val alsaProbePath: String get() = ""
    val acdbProbePath: String get() = ""
    val overridifyScannerPath: String

    // --- Environment & Shell ---
    suspend fun detectRootStatus(): RootStatus
    suspend fun detectMountEnvironment(): com.nlsound.core.audio.MountEnvironment = detectRootStatus().mountEnv
    suspend fun exec(command: String): ShellExecResult
    suspend fun execLines(commands: List<String>): ShellExecResult
    suspend fun getProp(key: String): String
    suspend fun setPersistProp(key: String, value: String): Boolean
    suspend fun deleteProp(key: String): Boolean
    suspend fun cloneSelinuxContext(referencePath: String, targetPath: String)
    suspend fun disableConflictingModule(moduleId: String): Boolean
    suspend fun detectConflictingModules(): List<ConflictingModuleInfo> = emptyList()

    // --- Pure-Kotlin Privileged File I/O ---
    suspend fun exists(path: String): Boolean
    suspend fun isDirectory(path: String): Boolean
    suspend fun mkdirs(path: String): Boolean
    suspend fun readBytes(path: String): ByteArray?
    suspend fun readText(path: String): String? = readBytes(path)?.toString(Charsets.UTF_8)
    suspend fun writeBytes(path: String, bytes: ByteArray, mode: String = "0644"): Boolean
    suspend fun writeText(path: String, text: String, mode: String = "0644"): Boolean =
        writeBytes(path, text.toByteArray(Charsets.UTF_8), mode)
    suspend fun copyFile(src: String, dst: String): Boolean {
        val bytes = readBytes(src) ?: return false
        return writeBytes(dst, bytes, "0644")
    }
    suspend fun deleteRecursive(path: String): Boolean
    suspend fun listDir(path: String): List<String>

    // --- System Audio Scanning & Diagnostics ---
    suspend fun scanHardwareProfile(
        remoteAcdbArchiveName: String? = null,
        allowColdPropScan: Boolean = false,
    ): DeviceHardwareProfile
    suspend fun scanAudioPropTruth(
        forceRescan: Boolean = false,
        cacheOnly: Boolean = false,
        onProgress: ((com.nlsound.core.audio.PropScanProgress) -> Unit)? = null,
    ): com.nlsound.core.audio.PropTruthReport =
        com.nlsound.core.audio.PropTruthReport(isComplete = false, errorMessage = "Not implemented")
    suspend fun collectAudioPropRadar(forceRescan: Boolean = false): com.nlsound.core.audio.AudioPropRadarReport =
        com.nlsound.core.audio.AudioPropRadarReport(isComplete = false, errorMessage = "Not implemented")
    suspend fun readAllLiveSystemProps(): Map<String, String> = emptyMap()
    suspend fun collectDiagnostics(
        expectedRules: List<TinymixRule>,
        activeConfig: TweakConfig,
    ): DiagnosticsSnapshot

    /**
     * Lightweight real-time refresh for the live audio signal pipeline (AudioFlinger + active
     * playback app + ALSA/USB streams + Bluetooth A2DP) without blocking on slow `tinymix` dumps.
     */
    suspend fun collectLivePipelineDiagnostics(
        activeConfig: TweakConfig,
        previous: DiagnosticsSnapshot,
    ): DiagnosticsSnapshot = collectDiagnostics(emptyList(), activeConfig)
    suspend fun readLiveAlsaControls(): List<AlsaControlInfo>
    suspend fun readLiveAlsaControls(cardId: Int): List<AlsaControlInfo> = readLiveAlsaControls()
    suspend fun listAlsaSoundCards(): List<AlsaCardInfo> = emptyList()
    suspend fun writeLiveAlsaControl(
        cardId: Int,
        controlId: Int,
        controlName: String,
        value: String,
    ): AlsaControlWriteResult = AlsaControlWriteResult(ok = false, errorMessage = "Not implemented")
    suspend fun readActiveStreams(): List<ActiveAudioStream>
    suspend fun readBluetoothStatus(): BluetoothAudioStatus

    // --- Unified Module Persistence Helpers ---
    suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean
    suspend fun rebuildUnifiedPostFsData(): Boolean

    // --- Integrity Guard ---
    suspend fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean = false,
    ): IntegrityProbeSnapshot = IntegrityProbeSnapshot()

    suspend fun readTrueOemStockBytes(systemPath: String): ByteArray? = null

    // --- ACDB Container & Vendor libar-acdb.so Verification ---
    suspend fun verifyAcdbFile(
        acdbFilePath: String,
        structuralOnly: Boolean = false,
        requireVendorLib: Boolean = false,
    ): com.nlsound.core.audio.acdb.AcdbVerificationReport {
        val bytes = readBytes(acdbFilePath)
            ?: return com.nlsound.core.audio.acdb.AcdbVerificationReport(
                ok = false,
                error = "Cannot read ACDB file: $acdbFilePath",
            )
        return com.nlsound.core.audio.acdb.AcdbPureKotlinVerifier.verifyBytes(bytes, acdbFilePath)
    }

    suspend fun verifyAcdbBytes(
        acdbBytes: ByteArray,
        structuralOnly: Boolean = false,
        requireVendorLib: Boolean = false,
    ): com.nlsound.core.audio.acdb.AcdbVerificationReport =
        com.nlsound.core.audio.acdb.AcdbPureKotlinVerifier.verifyBytes(acdbBytes, "in-memory.acdb")

    // --- SmartPA Unified Engine ---
    suspend fun probeSmartPaRuntime(cardId: Int = 0): com.nlsound.core.smartpa.model.AmpProbeInput =
        com.nlsound.core.smartpa.model.AmpProbeInput(cardId = cardId)

    suspend fun applySmartPaLiveOverrides(
        liveControls: List<com.nlsound.core.smartpa.recipe.AmpLiveControlOverride>,
        sysfsOverrides: List<com.nlsound.core.smartpa.recipe.AmpSysfsOverride>,
    ): List<String> = emptyList()

    // --- Dolby Atmos DAX3 Engine ---
    suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment>
    suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult>
    suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult>
    suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult>
    suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String>
    suspend fun readDolbyLiveState(): Result<LiveSqliteState>
    suspend fun commitDolbySystemlessXml(
        targetXmlPath: String,
        patchedXml: String,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String>
    suspend fun clearDolbyOverlayOnly(): Result<String>
    suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult>
    suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>>
    suspend fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String>

    fun release() {}
}
