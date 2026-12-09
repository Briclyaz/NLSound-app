package com.nlsound.core.root

import android.content.Context
import android.os.Build
import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AmpVendor
import com.nlsound.core.audio.AudioCapabilityExtractor
import com.nlsound.core.audio.AudioFlingerParser
import com.nlsound.core.audio.AudioPatchFunctions
import com.nlsound.core.audio.AudioPathCategorizer
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.ChipInfo
import com.nlsound.core.audio.CodecVendor
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.EffectChainStatus
import com.nlsound.core.audio.RomFamily
import com.nlsound.core.audio.TinymixParser
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TweakComplianceAuditor
import com.nlsound.core.audio.TweakConfig
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Production UID-0 [RootBackend] powered by:
 * - [NLSoundRootClient] -> [NLSoundRootService] (pure-Kotlin hardware scan, direct binary file I/O,
 *   conflict detection, and 100% of Dolby Atmos DAX3 + live AudioEffect transport), and
 * - `libsu` [Shell] for system utilities (`tinymix`, `dumpsys`, `getprop`, `resetprop`, `pm`, `mount`).
 */
class RealRootBackend(
    private val context: Context,
) : RootBackend {

    private val client = NLSoundRootClient(context)

    override val isReadOnlyDemo: Boolean = false

    override val tinymixPath: String by lazy { resolveTinymixBinary() }

    private fun resolveTinymixBinary(): String {
        val nativeLib = File(context.applicationInfo.nativeLibraryDir, "libtinymix_ext.so")
        if (nativeLib.isFile && nativeLib.canExecute()) return nativeLib.absolutePath
        val companion = File("${RootPaths.COMPANION_DIR}/system/bin/tinymix_ext")
        if (companion.isFile) return companion.absolutePath
        return "tinymix"
    }

    override suspend fun detectRootStatus(): RootStatus = withContext(Dispatchers.IO) {
        val hasRoot = runCatching { Shell.getShell().isRoot }.getOrDefault(false)
        if (!hasRoot) {
            return@withContext RootStatus(isRootGranted = false, managerType = RootManagerType.NONE)
        }

        val (mgrType, mgrVer) = detectRootManager()
        val (compExists, _) = client.stat("${RootPaths.COMPANION_DIR}/module.prop")
        val (compDisabled, _) = client.stat("${RootPaths.COMPANION_DIR}/disable")
        val watchdog = readText(RootPaths.WATCHDOG_REPORT_FILE)?.trim()?.takeIf { it.isNotEmpty() }
        val conflicts = client.detectConflictingModules()

        RootStatus(
            isRootGranted = true,
            isDemoMode = false,
            managerType = mgrType,
            managerVersion = mgrVer,
            companionModuleInstalled = compExists,
            companionModuleDisabled = compDisabled,
            watchdogTriggeredReason = watchdog,
            conflictingModules = conflicts,
        )
    }

    private suspend fun detectRootManager(): Pair<RootManagerType, String> {
        val ksuVer = exec("ksud -V 2>/dev/null || /data/adb/ksud -V 2>/dev/null").stdout.firstOrNull()?.trim().orEmpty()
        if (ksuVer.isNotEmpty()) return RootManagerType.KERNELSU to ksuVer

        val apVer = exec("apd -V 2>/dev/null || /data/adb/apd -V 2>/dev/null").stdout.firstOrNull()?.trim().orEmpty()
        if (apVer.isNotEmpty()) return RootManagerType.APATCH to apVer

        val magiskVer = exec("magisk -v 2>/dev/null").stdout.firstOrNull()?.trim().orEmpty()
        if (magiskVer.isNotEmpty()) return RootManagerType.MAGISK to magiskVer

        val suVer = exec("su -v 2>/dev/null").stdout.firstOrNull()?.trim().orEmpty()
        return when {
            suVer.contains("KernelSU", ignoreCase = true) -> RootManagerType.KERNELSU to suVer
            suVer.contains("APatch", ignoreCase = true) -> RootManagerType.APATCH to suVer
            suVer.contains("MAGISK", ignoreCase = true) -> RootManagerType.MAGISK to suVer
            else -> RootManagerType.SU_GENERIC to suVer
        }
    }

    override suspend fun exec(command: String): ShellExecResult = withContext(Dispatchers.IO) {
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val res = Shell.cmd(command).to(out, err).exec()
        ShellExecResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun execLines(commands: List<String>): ShellExecResult = withContext(Dispatchers.IO) {
        if (commands.isEmpty()) return@withContext ShellExecResult(0, emptyList(), emptyList())
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val res = Shell.cmd(*commands.toTypedArray()).to(out, err).exec()
        ShellExecResult(exitCode = res.code, stdout = out, stderr = err)
    }

    override suspend fun getProp(key: String): String =
        exec("getprop ${shellQuote(key)}").stdout.firstOrNull()?.trim().orEmpty()

    override suspend fun setPersistProp(key: String, value: String): Boolean {
        val qk = shellQuote(key)
        val qv = shellQuote(value)
        val res = exec("resetprop -n $qk $qv 2>/dev/null || resetprop $qk $qv 2>/dev/null || setprop $qk $qv")
        return res.isSuccess
    }

    override suspend fun deleteProp(key: String): Boolean {
        val qk = shellQuote(key)
        return exec("resetprop --delete $qk 2>/dev/null || setprop $qk '' 2>/dev/null || true").isSuccess
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) {
        exec("chcon --reference=${shellQuote(referencePath)} ${shellQuote(targetPath)} 2>/dev/null || true")
    }

    override suspend fun disableConflictingModule(moduleId: String): Boolean =
        client.disableConflictingModule(moduleId)

    override suspend fun exists(path: String): Boolean = client.stat(path).first

    override suspend fun isDirectory(path: String): Boolean = client.stat(path).second

    override suspend fun mkdirs(path: String): Boolean = client.mkdirs(path)

    override suspend fun readBytes(path: String): ByteArray? = client.readBytes(path)

    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean =
        client.writeBytes(path, bytes, mode)

    override suspend fun deleteRecursive(path: String): Boolean = client.deleteRecursive(path)

    override suspend fun listDir(path: String): List<String> = client.listDir(path)

    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean =
        client.saveSystemPropsAndRebuildMerged(systemProps)

    override suspend fun rebuildUnifiedPostFsData(): Boolean =
        client.rebuildUnifiedPostFsData()

    // --- Dynamic Hardware Scanning (100% Pure Kotlin + Real Live Capabilities, Zero Codenames) ---

    override suspend fun scanHardwareProfile(remoteAcdbArchiveName: String?): DeviceHardwareProfile =
        withContext(Dispatchers.IO) {
            val scanPayload = client.scanHardwareFiles().getOrDefault(PureRootHardwareScanPayload())

            val boardPlatform = getProp("ro.board.platform")
            val hardwareProp = getProp("ro.hardware")
            val brand = Build.BRAND.orEmpty()
            val manufacturer = Build.MANUFACTURER.orEmpty()
            val model = Build.MODEL.orEmpty()
            val device = Build.DEVICE.orEmpty()
            val product = Build.PRODUCT.orEmpty()
            val romFingerprint = Build.DISPLAY.orEmpty().ifBlank { Build.FINGERPRINT.orEmpty() }
            val miuiVersion = getProp("ro.miui.ui.version.name")
            val oplusRom = getProp("ro.build.version.oplusrom")
            val mediaVolStepsProp = getProp("ro.config.media_vol_steps").toIntOrNull()

            val inventory = AudioPathCategorizer.categorize(
                paths = scanPayload.discoveredPaths,
                deviceCodename = device,
                substreamsSysfs = scanPayload.substreamsSysfs,
                highPerfSysfs = scanPayload.highPerfSysfs,
            )

            val alsaControls = readLiveAlsaControls()
            val installedEffects = detectInstalledEffectPackages()

            // Read small samples of stock configs to extract real dynamic ranges, curves & supported formats
            val mixerSamples = inventory.mixerPaths.take(3).mapNotNull { readText(it) }
            val volSamples = inventory.volumeTables.take(3).mapNotNull { readText(it) }
            val policySamples = inventory.audioPolicies.take(3).mapNotNull { readText(it) }
            val rmSamples = inventory.resourceManagers.take(2).mapNotNull { readText(it) }

            val capabilities = AudioCapabilityExtractor.extract(
                alsaControls = alsaControls,
                mixerXmlSamples = mixerSamples,
                volumeTableXmlSamples = volSamples,
                audioPolicyXmlSamples = policySamples,
                resourceManagerXmlSamples = rmSamples,
                currentMediaVolStepsProp = mediaVolStepsProp,
                installedEffectPackages = installedEffects,
                remoteAcdbArchiveName = remoteAcdbArchiveName,
            )

            // Detect real DAC/Codec & SmartPA strictly from kernel sysfs/procfs + ALSA control names
            val detectedCodecs = LinkedHashSet<String>(scanPayload.detectedCodecs)
            val detectedSmartPas = LinkedHashSet<String>(scanPayload.detectedSmartPas)
            for (ctrl in alsaControls) {
                val low = ctrl.name.lowercase()
                if (low.contains("tfa98")) detectedSmartPas += "TFA98XX"
                if (low.contains("tas25")) detectedSmartPas += "TAS25XX"
                if (low.contains("tas27")) detectedSmartPas += "TAS27XX"
                if (low.contains("cs35l") || low.contains("cirrus sp")) detectedSmartPas += "CS35LXX"
                if (low.contains("aw882") || low.contains("aw883")) detectedSmartPas += "AW88XXX"
                if (low.contains("max983")) detectedSmartPas += "MAX983XX"
            }

            val isMtk = boardPlatform.startsWith("mt", ignoreCase = true) ||
                hardwareProp.startsWith("mt", ignoreCase = true)
            val isXiaomi = manufacturer.equals("Xiaomi", ignoreCase = true) ||
                brand.lowercase() in setOf("xiaomi", "redmi", "poco") ||
                miuiVersion.isNotEmpty()
            val isOplus = manufacturer.lowercase() in setOf("oppo", "oneplus", "realme") ||
                brand.lowercase() in setOf("oppo", "oneplus", "realme") ||
                oplusRom.isNotEmpty()
            val isSamsung = manufacturer.equals("Samsung", ignoreCase = true) ||
                brand.equals("samsung", ignoreCase = true)
            val isPixel = manufacturer.equals("Google", ignoreCase = true) ||
                brand.equals("google", ignoreCase = true)

            val romFamily = when {
                isOplus -> RomFamily.OPLUS_BBK
                isXiaomi -> RomFamily.XIAOMI_HYPEROS
                isSamsung -> RomFamily.SAMSUNG_ONEUI
                isPixel -> RomFamily.GOOGLE_PIXEL
                else -> RomFamily.AOSP_GENERIC
            }

            val firstSmartPa = detectedSmartPas.firstOrNull()
            val ampVendor = when {
                firstSmartPa == null -> AmpVendor.NONE
                firstSmartPa.contains("CS35", true) || firstSmartPa.contains("CIRRUS", true) -> AmpVendor.CIRRUS
                firstSmartPa.contains("TFA", true) -> AmpVendor.TFA
                firstSmartPa.contains("WSA", true) -> AmpVendor.WSA
                firstSmartPa.contains("TAS", true) -> AmpVendor.TAS
                firstSmartPa.contains("AW8", true) -> AmpVendor.AWINIC
                firstSmartPa.contains("MAX98", true) -> AmpVendor.MAXIM
                else -> AmpVendor.NONE
            }
            val ampChip = firstSmartPa?.let {
                ChipInfo(vendorName = ampVendor.name, chipModel = it, busSource = "sysfs/alsa")
            }

            val firstCodec = detectedCodecs.firstOrNull()
            val codecVendor = when {
                firstCodec == null -> CodecVendor.INTEGRATED_SOC
                firstCodec.contains("WCD", true) || firstCodec.contains("WSA", true) -> CodecVendor.QUALCOMM_WCD
                firstCodec.contains("ES9", true) -> CodecVendor.ESS_SABRE
                firstCodec.contains("AK4", true) -> CodecVendor.AKM
                firstCodec.contains("CS4", true) -> CodecVendor.CIRRUS_CODEC
                firstCodec.contains("RT5", true) -> CodecVendor.REALTEK
                else -> CodecVendor.INTEGRATED_SOC
            }
            val codecChip = firstCodec?.let {
                ChipInfo(vendorName = codecVendor.name, chipModel = it, busSource = "sysfs/proc")
            }

            val cardId = scanPayload.soundCards.firstOrNull()?.substringBefore(' ')?.trim()?.ifEmpty { "0" } ?: "0"

            val baseProfile = DeviceHardwareProfile(
                deviceCodename = device.ifBlank { product.ifBlank { "unknown" } },
                manufacturer = manufacturer,
                model = model,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                socPlatform = boardPlatform,
                hardware = hardwareProp.ifBlank { romFingerprint },
                romFamily = romFamily,
                isMtk = isMtk,
                isXiaomi = isXiaomi,
                isOplus = isOplus,
                ampVendor = ampVendor,
                ampChip = ampChip,
                codecVendor = codecVendor,
                codecChip = codecChip,
                activeAlsaCardId = cardId,
                alsaControls = alsaControls,
                inventory = inventory,
                capabilities = capabilities,
            )

            // Live compliance audit across system props, ALSA controls, and active XML/conf files
            val liveProps = readAllLiveProps()
            val audioConfigSamples = inventory.audioConfigs.take(2).mapNotNull { readText(it) }
            val audioEffectsSamples = inventory.audioEffectsXml.take(2).mapNotNull { readText(it) }
            val ioPolicySamples = (inventory.ioPolicies + inventory.outputPolicies).take(2).mapNotNull { readText(it) }
            val deviceFeatureSamples = (inventory.deviceFeatures + inventory.deviceFeaturesNew).take(2).mapNotNull { readText(it) }

            val compliance = TweakComplianceAuditor.audit(
                TweakComplianceAuditor.AuditInputs(
                    hw = baseProfile,
                    liveProps = liveProps,
                    mixerXmlSamples = mixerSamples,
                    audioPolicyXmlSamples = policySamples,
                    resourceManagerXmlSamples = rmSamples,
                    audioConfigsXmlSamples = audioConfigSamples,
                    audioEffectsXmlSamples = audioEffectsSamples,
                    ioPolicyConfSamples = ioPolicySamples,
                    deviceFeaturesXmlSamples = deviceFeatureSamples,
                ),
            )

            baseProfile.copy(capabilities = capabilities.copy(compliance = compliance))
        }

    private suspend fun readAllLiveProps(): Map<String, String> {
        val out = exec("getprop 2>/dev/null").stdout
        if (out.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>(out.size)
        val regex = Regex("""^\[([^\]]+)\]:\s*\[(.*)\]$""")
        for (line in out) {
            val m = regex.matchEntire(line.trim()) ?: continue
            map[m.groupValues[1]] = m.groupValues[2]
        }
        return map
    }

    private suspend fun detectInstalledEffectPackages(): List<String> {
        val out = exec("pm list packages 2>/dev/null").stdout
        if (out.isEmpty()) return emptyList()
        return out.mapNotNull { line ->
            val pkg = line.trim().removePrefix("package:").trim()
            if (pkg.isEmpty()) return@mapNotNull null
            val low = pkg.lowercase()
            if (AudioPatchFunctions.KNOWN_EFFECT_PACKAGE_SIGNATURES.any { low.contains(it) }) pkg else null
        }.distinct().sorted()
    }

    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> {
        val tm = shellQuote(tinymixPath)
        val res = exec("$tm -t contents 2>/dev/null || $tm contents 2>/dev/null")
        if (res.stdout.isEmpty()) return emptyList()
        return TinymixParser.parseControls(res.stdout)
    }

    override suspend fun readActiveStreams(): List<ActiveAudioStream> {
        val payload = client.readAlsaStreams().getOrDefault(PureRootAlsaStreamsPayload())
        return payload.streams.map {
            ActiveAudioStream(
                source = it.source,
                cardName = it.cardName,
                path = "/proc/asound",
                format = it.format,
                sampleRate = it.sampleRate,
                channels = it.channels,
                rawDetails = "${it.cardName} · ${it.format} · ${it.sampleRate} · ${it.channels}",
            )
        }
    }

    override suspend fun readBluetoothStatus(): BluetoothAudioStatus {
        val dump = exec("dumpsys bluetooth_manager 2>/dev/null").outputText
        if (dump.isBlank()) return BluetoothAudioStatus()
        val connected = dump.contains("mActiveDevice", ignoreCase = true) &&
            !dump.contains("mActiveDevice: null", ignoreCase = true)
        val codec = Regex("""codecType=([A-Z0-9_]+)|Current Codec:.*?([A-Z0-9_]+)""").find(dump)?.let {
            it.groupValues[1].ifBlank { it.groupValues[2] }
        }.orEmpty()
        val rate = Regex("""sampleRate=([0-9]+|SAMPLE_RATE_[0-9]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("SAMPLE_RATE_")?.let { "$it Hz" }.orEmpty()
        val bits = Regex("""bitsPerSample=([0-9]+|BITS_PER_SAMPLE_[0-9]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("BITS_PER_SAMPLE_")?.let { "$it-bit" }.orEmpty()
        val chMode = Regex("""channelMode=([A-Z0-9_]+)""").find(dump)?.groupValues?.get(1)
            ?.removePrefix("CHANNEL_MODE_").orEmpty()

        return BluetoothAudioStatus(
            isConnected = connected && codec.isNotBlank(),
            codecName = codec,
            sampleRate = rate,
            bitsPerSample = bits,
            channelMode = chMode,
            rawExcerpt = dump.lines().filter { it.contains("codec", true) || it.contains("A2dp", true) }.take(8).joinToString("\n"),
        )
    }

    override suspend fun collectDiagnostics(
        expectedRules: List<TinymixRule>,
        activeConfig: TweakConfig,
    ): DiagnosticsSnapshot = withContext(Dispatchers.IO) {
        val tm = shellQuote(tinymixPath)
        val rawTinymixLines = exec("$tm -t contents 2>/dev/null || $tm contents 2>/dev/null").stdout
        val tinymixReport = TinymixParser.compareTinymixDump(
            cardId = "0",
            contentsLines = rawTinymixLines,
            expectedRules = expectedRules,
        )
        val rawAfDump = exec("dumpsys media.audio_flinger 2>/dev/null").outputText
        val afReport = AudioFlingerParser.parse(rawAfDump)
        val alignment = AudioFlingerParser.evaluateAlignment(afReport, activeConfig)
        val streams = readActiveStreams()
        val bt = readBluetoothStatus()
        val usbMic = exists(RootPaths.USB_MIC_STATE_FILE)

        DiagnosticsSnapshot(
            timestampMillis = System.currentTimeMillis(),
            streams = streams,
            bluetooth = bt,
            effects = EffectChainStatus(
                activeLines = afReport.effects.filter { it.isEnabled }.map { "${it.brandLabel} (${it.rawName})" },
                hasActiveEffects = afReport.effects.any { it.isEnabled },
            ),
            audioFlinger = afReport,
            tinymix = tinymixReport,
            alignmentChecks = alignment,
            rawTinymixSnippet = rawTinymixLines.take(120).joinToString("\n"),
            usbMicFixActive = usbMic,
        )
    }

    // --- Dolby Atmos DAX3 Delegation ---

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> =
        client.probeDolbyEnvironment()

    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> =
        client.loadDolbyXmlLayers(activeXmlPath)

    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> =
        client.applyDolbyLivePacket(packet)

    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> =
        client.setDolbyBypass(bypass)

    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> =
        client.setDolbySystemProfile(profileId, profileName)

    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> =
        client.readDolbyLiveState()

    override suspend fun commitDolbySystemlessXml(
        targetXmlPath: String,
        patchedXml: String,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> = client.commitDolbySystemlessXml(targetXmlPath, patchedXml, appVersionName, appVersionCode)

    override suspend fun commitDolbyDirectSqlite(tuningName: String, columnName: String, newValue: String): Result<String> =
        client.commitDolbyDirectSqlite(tuningName, columnName, newValue)

    override suspend fun clearDolbyOverlayOnly(): Result<String> =
        client.clearDolbyOverlayOnly()

    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> =
        client.captureDolbyTeeVerification()

    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> =
        client.scanDolbyProperties()

    override suspend fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> = client.setDolbyProperty(key, value, persistToModule, appVersionName, appVersionCode)

    override fun release() {
        client.release()
    }
}
