package com.nlsound.core.root

import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AmpVendor
import com.nlsound.core.audio.AudioCapabilityExtractor
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.AudioFlingerParser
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
import com.nlsound.core.audio.sha256Hex
import java.util.concurrent.ConcurrentHashMap

/**
 * Full-featured No-Root Demo [RootBackend] for instant interactive evaluation of BOTH
 * System Audio tweaks (real diffs, charts, AudioFlinger, Tinymix, Bluetooth LDAC) AND
 * Dolby Atmos DAX3 (4 profiles, 20-band GEQ/IEQ, 10-band PEQ, Audio Optimizer L/R,
 * Bass MBDRC, Virtual Bass, Regulator, ELF property verifier, and param.tee live capture).
 */
class DemoRootBackend : RootBackend {

    override val isReadOnlyDemo: Boolean = true
    override val tinymixPath: String = "tinymix"

    @Volatile
    private var demoProfileId: Int = 2 // Music

    @Volatile
    private var demoDapEnabled: Boolean = true

    @Volatile
    private var demoActiveDaxXml: String = DEMO_DAX3_OEM_XML

    private val demoDolbyProps = ConcurrentHashMap<String, String>().apply {
        put("vendor.dolby.dap.param.tee", "0")
        put("vendor.dolby.mi.metadata.log", "0")
        put("persist.vendor.dolby.loglevel", "2")
        put("ro.vendor.dolby.dax.version", "DAX3_3.8.5.20_r1")
        put("vendor.audio.dolby.ds2.enabled", "true")
    }

    private val demoStockFiles: Map<String, ByteArray> = mapOf(
        "/vendor/etc/mixer_paths.xml" to DEMO_MIXER_XML.toByteArray(),
        "/vendor/etc/audio_policy_volumes.xml" to DEMO_VOLUME_TABLES_XML.toByteArray(),
        "/vendor/etc/audio_policy_configuration.xml" to DEMO_AUDIO_POLICY_XML.toByteArray(),
        "/vendor/etc/resourcemanager.xml" to DEMO_RESOURCE_MANAGER_XML.toByteArray(),
        "/vendor/etc/audio_effects.xml" to DEMO_AUDIO_EFFECTS_XML.toByteArray(),
        "/vendor/etc/audio_io_policy.conf" to DEMO_IO_POLICY_CONF.toByteArray(),
        "/vendor/etc/dolby/dax-default.xml" to DEMO_DAX3_OEM_XML.toByteArray(),
    )

    override suspend fun detectRootStatus(): RootStatus = RootStatus(
        isRootGranted = false,
        isDemoMode = true,
        managerType = RootManagerType.NONE,
        managerVersion = "Demo Sandbox",
        companionModuleInstalled = false,
        companionModuleDisabled = false,
        conflictingModules = emptyList(),
    )

    override suspend fun exec(command: String): ShellExecResult =
        ShellExecResult(0, emptyList(), emptyList())

    override suspend fun execLines(commands: List<String>): ShellExecResult =
        ShellExecResult(0, emptyList(), emptyList())

    override suspend fun getProp(key: String): String = when (key) {
        "ro.config.media_vol_steps" -> "15"
        "ro.board.platform" -> "pineapple"
        else -> demoDolbyProps[key].orEmpty()
    }

    override suspend fun setPersistProp(key: String, value: String): Boolean = false
    override suspend fun deleteProp(key: String): Boolean = false
    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) = Unit
    override suspend fun disableConflictingModule(moduleId: String): Boolean = false

    override suspend fun exists(path: String): Boolean = demoStockFiles.containsKey(path)
    override suspend fun isDirectory(path: String): Boolean = false
    override suspend fun mkdirs(path: String): Boolean = false
    override suspend fun readBytes(path: String): ByteArray? = demoStockFiles[path]
    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean = false
    override suspend fun deleteRecursive(path: String): Boolean = false
    override suspend fun listDir(path: String): List<String> = emptyList()

    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean = false
    override suspend fun rebuildUnifiedPostFsData(): Boolean = false

    override suspend fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean,
    ): IntegrityProbeSnapshot = IntegrityProbeSnapshot(
        currentBootId = "demo-boot-0001",
        currentRomFingerprint = "Xiaomi/ishtar_demo/ishtar:15/AP3A.240905.015/demo:user/release-keys",
    )

    override suspend fun readTrueOemStockBytes(systemPath: String): ByteArray? = demoStockFiles[systemPath]

    override suspend fun scanHardwareProfile(remoteAcdbArchiveName: String?): DeviceHardwareProfile {
        val alsa = readLiveAlsaControls()
        val caps = AudioCapabilityExtractor.extract(
            alsaControls = alsa,
            mixerXmlSamples = listOf(DEMO_MIXER_XML),
            volumeTableXmlSamples = listOf(DEMO_VOLUME_TABLES_XML),
            audioPolicyXmlSamples = listOf(DEMO_AUDIO_POLICY_XML),
            resourceManagerXmlSamples = listOf(DEMO_RESOURCE_MANAGER_XML),
            currentMediaVolStepsProp = 15,
            installedEffectPackages = listOf("com.android.musicfx", "com.dolby.daxappui"),
            remoteAcdbArchiveName = remoteAcdbArchiveName,
        )
        val baseProfile = DeviceHardwareProfile(
            deviceCodename = "ishtar_demo",
            manufacturer = "Xiaomi",
            model = "2304FPN6DG",
            marketName = "Xiaomi 13 Ultra (Demo)",
            androidRelease = "15",
            socPlatform = "pineapple",
            hardware = "qcom",
            romFamily = RomFamily.AOSP_GENERIC,
            isMtk = false,
            isQualcomm = true,
            isXiaomi = false,
            isOplus = false,
            hasBtstackProps = false,
            ampVendor = AmpVendor.CIRRUS,
            ampChip = ChipInfo("Cirrus Logic", "CS35L45", "i2c-demo"),
            codecVendor = CodecVendor.QUALCOMM_WCD,
            codecChip = ChipInfo("Qualcomm", "WCD9395", "soundwire-demo"),
            activeAlsaCardId = "0",
            alsaControls = alsa,
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
                volumeTables = listOf("/vendor/etc/audio_policy_volumes.xml"),
                audioPolicies = listOf("/vendor/etc/audio_policy_configuration.xml"),
                resourceManagers = listOf("/vendor/etc/resourcemanager.xml"),
                audioEffectsXml = listOf("/vendor/etc/audio_effects.xml"),
                ioPolicies = listOf("/vendor/etc/audio_io_policy.conf"),
                dolbyDax = listOf("/vendor/etc/dolby/dax-default.xml"),
                acdbFiles = listOf(
                    "/vendor/etc/acdbdata/Headset_cal.acdb",
                    "/vendor/etc/acdbdata/Bluetooth_cal.acdb",
                    "/vendor/etc/acdbdata/Speaker_cal.acdb",
                ),
            ),
            capabilities = caps,
        )
        val demoLiveProps = buildMap {
            putAll(demoDolbyProps)
            put("ro.audio.spatializer_enabled", "false")
            put("vendor.audio.feature.extn_formats.enable", "true")
            put("vendor.audio.feature.extn_flac_decoder.enable", "true")
            put("vendor.audio.feature.extn_resampler.enable", "true")
            put("persist.bluetooth.a2dp_aac.vbr_supported", "true")
            put("audio.safemedia.csd.force", "false")
        }
        val compliance = TweakComplianceAuditor.audit(
            TweakComplianceAuditor.AuditInputs(
                hw = baseProfile,
                liveProps = demoLiveProps,
                mixerXmlSamples = listOf(DEMO_MIXER_XML),
                audioPolicyXmlSamples = listOf(DEMO_AUDIO_POLICY_XML),
                resourceManagerXmlSamples = listOf(DEMO_RESOURCE_MANAGER_XML),
                audioEffectsXmlSamples = listOf(DEMO_AUDIO_EFFECTS_XML),
                ioPolicyConfSamples = listOf(DEMO_IO_POLICY_CONF),
            ),
        )
        return baseProfile.copy(capabilities = caps.copy(compliance = compliance))
    }

    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> =
        TinymixParser.parseControls(DEMO_TINYMIX_LINES)

    override suspend fun readActiveStreams(): List<ActiveAudioStream> = listOf(
        ActiveAudioStream(
            source = "USB DAC",
            cardName = "FiiO KA13",
            path = "/proc/asound/card1/stream0",
            format = "S32_LE (24-bit)",
            sampleRate = "96000 Hz",
            channels = "2ch",
            rawDetails = "Status: Running · 96000 Hz · S32_LE",
        ),
        ActiveAudioStream(
            source = "ALSA PCM",
            cardName = "WCD9395 Hi-Fi",
            path = "/proc/asound/card0/pcm0p/sub0/hw_params",
            format = "S24_LE",
            sampleRate = "96000 Hz",
            channels = "2ch",
            rawDetails = "access: RW_INTERLEAVED · format: S24_LE · rate: 96000",
        ),
    )

    override suspend fun readBluetoothStatus(): BluetoothAudioStatus = BluetoothAudioStatus(
        isConnected = true,
        codecName = "LDAC",
        sampleRate = "96000 Hz",
        bitsPerSample = "24-bit",
        channelMode = "STEREO",
        rawExcerpt = "mActiveDevice: Sony WH-1000XM5 · codecType=LDAC · 96kHz/24-bit",
    )

    override suspend fun collectDiagnostics(
        expectedRules: List<TinymixRule>,
        activeConfig: TweakConfig,
    ): DiagnosticsSnapshot {
        val afReport = AudioFlingerParser.parse(DEMO_AUDIO_FLINGER_DUMP).copy(
            activeSourceApp = "Spotify",
            activeSourcePackage = "com.spotify.music",
        )
        val tmReport = TinymixParser.compareTinymixDump(
            cardId = "0",
            contentsLines = DEMO_TINYMIX_LINES,
            expectedRules = expectedRules.ifEmpty {
                listOf(
                    TinymixRule("RX_RX0 Digital Volume", "84"),
                    TinymixRule("RX0 HPF cut off", "CF_NEG_3DB_4HZ"),
                    TinymixRule("RX_HPH_PWR_MODE", "HIFI"),
                    TinymixRule("Softclip0 Enable", "0"),
                )
            },
        )
        return DiagnosticsSnapshot(
            timestampMillis = System.currentTimeMillis(),
            streams = readActiveStreams(),
            bluetooth = readBluetoothStatus(),
            effects = EffectChainStatus(
                activeLines = listOf("Dolby Atmos (DAP3vMOBILE v4.6)"),
                hasActiveEffects = true,
            ),
            audioFlinger = afReport,
            tinymix = tmReport,
            alignmentChecks = AudioFlingerParser.evaluateAlignment(afReport, activeConfig),
            rawTinymixSnippet = DEMO_TINYMIX_LINES.joinToString("\n"),
            usbMicFixActive = false,
        )
    }

    // --- Full Interactive Dolby Atmos DAX3 Demo Mode ---

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> {
        val activeSha = demoActiveDaxXml.toByteArray().sha256Hex()
        val oemSha = DEMO_DAX3_OEM_XML.toByteArray().sha256Hex()
        return Result.success(
            DolbyDeviceEnvironment(
                rootUid = 0,
                rootPid = 4200,
                selinuxContext = "u:r:demo_preview:s0",
                daxVersion = "DAP3 MOBILE v4.6 · XML 3.5.1",
                halInfo = "AIDL: vendor.dolby.hardware.dms.IDms/default (Demo)",
                activeXmlPath = "/vendor/etc/dolby/dax-default.xml",
                spatializerXmlPath = "/vendor/etc/dolby/dax-spatializer.xml",
                sqliteDbPath = RootPaths.DOLBY_SQLITE_DB_PATH,
                sqliteDbSizeKb = 148L,
                sqliteSignatureMd5 = "demo94f8a21bc003d14",
                activeProfileId = demoProfileId,
                dapEnabled = demoDapEnabled,
                externalMod = ExternalModInfo(
                    sourceType = if (activeSha == oemSha) ConfigSourceType.OEM_STOCK else ConfigSourceType.NLSOUND_OVERLAY,
                    moduleId = if (activeSha == oemSha) "" else RootPaths.COMPANION_MODULE_ID,
                    sourcePath = "/vendor/etc/dolby/dax-default.xml",
                    activeSha256 = activeSha,
                    oemStockSha256 = oemSha,
                    conflictWithOverlay = false,
                    lastCommittedSha256 = if (activeSha == oemSha) "" else activeSha,
                ),
                goldenBackupExists = true,
                dolbyOverlayInstalled = activeSha != oemSha,
                dapCoreVersion = "DAP3vMOBILE v4.6",
                xmlFormatVersion = "3.5.1",
                xmlToolVersion = "3.10.2",
                oemPropVersion = "DAX3_3.8.5.20_r1",
                activeTuningsByPort = mapOf(
                    "internal_speaker" to "speaker_music",
                    "headphone" to "headphone_music",
                    "bluetooth" to "bluetooth_music",
                ),
                health = DolbyHealthReport(
                    severity = if (demoDapEnabled) DolbyHealthSeverity.OK else DolbyHealthSeverity.BYPASSED,
                    xmlFound = true,
                    libsFound = true,
                    halRunning = true,
                    audioEffectAttached = true,
                    effectsXmlHasDap = true,
                    issues = if (demoDapEnabled) emptyList() else listOf(
                        DolbyHealthIssue(DolbyIssueCode.DOLBY_BYPASSED_BY_USER, DolbyHealthSeverity.BYPASSED),
                    ),
                ),
            ),
        )
    }

    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> =
        Result.success(XmlLayersResult(activeXml = demoActiveDaxXml, oemStockXml = DEMO_DAX3_OEM_XML))

    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> =
        Result.success(LiveApplyResult(true, 0, "Demo live preview (${packet.size} B)"))

    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> {
        demoDapEnabled = !bypass
        return Result.success(LiveApplyResult(true, 0, "Demo bypass=$bypass"))
    }

    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> {
        demoProfileId = profileId
        return Result.success("Demo profile #$profileId ($profileName)")
    }

    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> =
        Result.success(
            LiveSqliteState(
                profileId = demoProfileId,
                dapEnabled = demoDapEnabled,
                activeTuningsByPort = mapOf(
                    "internal_speaker" to "speaker_music",
                    "headphone" to "headphone_music",
                    "bluetooth" to "bluetooth_music",
                ),
            ),
        )

    override suspend fun commitDolbySystemlessXml(
        targetXmlPath: String,
        patchedXml: String,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> {
        demoActiveDaxXml = patchedXml
        return Result.success("Demo XML updated in memory (root required to write module)")
    }

    override suspend fun commitDolbyDirectSqlite(tuningName: String, columnName: String, newValue: String): Result<String> =
        Result.success("Demo SQLite preview ($tuningName.$columnName)")

    override suspend fun clearDolbyOverlayOnly(): Result<String> {
        demoActiveDaxXml = DEMO_DAX3_OEM_XML
        return Result.success("Demo Dolby XML reset to OEM stock")
    }

    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> =
        Result.success(
            TeeVerificationResult(
                success = true,
                lines = listOf(
                    "DlbDlbBufferAdapter: dumpParams(geon = 1)",
                    "DlbDlbBufferAdapter: dumpParams(gebs = [20 bands, peak +3.5 dB])",
                    "DlbDlbBufferAdapter: dumpParams(aoon = 1)",
                    "DlbDlbBufferAdapter: dumpParams(beb = 112 (+7.0 dB))",
                    "DlbDlbBufferAdapter: dumpParams(dvle = 0)",
                    "DlbDlbBufferAdapter: dumpParams(deon = 1, dea = 4)",
                ),
                parsedParams = linkedMapOf(
                    "geon" to "1",
                    "gebs" to "[20 bands, peak +3.5 dB]",
                    "aoon" to "1",
                    "beb" to "112 (+7.0 dB)",
                    "dvle" to "0",
                    "deon" to "1, dea = 4",
                ),
            ),
        )

    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> =
        Result.success(
            listOf(
                DolbySystemProperty(
                    name = "vendor.dolby.dap.param.tee",
                    currentValue = demoDolbyProps["vendor.dolby.dap.param.tee"].orEmpty(),
                    persistedValue = "",
                    status = PropVerificationStatus.VERIFIED_CODE_REF,
                    subsystem = PropSubsystem.AUDIO_DAP,
                    valueKind = PropValueKind.INT_RANGE,
                    rangeHint = "0–3",
                    defaultValue = "0",
                    verifiedBinaries = listOf("libswdap_sp.so"),
                    isReadOnly = false,
                    note = "note_tee",
                ),
                DolbySystemProperty(
                    name = "persist.vendor.dolby.loglevel",
                    currentValue = demoDolbyProps["persist.vendor.dolby.loglevel"].orEmpty(),
                    persistedValue = "2",
                    status = PropVerificationStatus.VERIFIED_CODE_REF,
                    subsystem = PropSubsystem.AUDIO_DAP,
                    valueKind = PropValueKind.INT_RANGE,
                    rangeHint = "0–6",
                    defaultValue = "2",
                    verifiedBinaries = listOf("libswdap_sp.so", "libdlbdsservice.so"),
                    isReadOnly = false,
                    note = "note_loglevel",
                ),
                DolbySystemProperty(
                    name = "vendor.dolby.mi.metadata.log",
                    currentValue = demoDolbyProps["vendor.dolby.mi.metadata.log"].orEmpty(),
                    persistedValue = "",
                    status = PropVerificationStatus.VERIFIED_BINARY_STR,
                    subsystem = PropSubsystem.AUDIO_DAP,
                    valueKind = PropValueKind.BOOL_ZERO_ONE,
                    rangeHint = "0–1",
                    defaultValue = "0",
                    verifiedBinaries = listOf("libswdap_sp.so"),
                    isReadOnly = false,
                    note = "note_mi_log",
                ),
                DolbySystemProperty(
                    name = "ro.vendor.dolby.dax.version",
                    currentValue = demoDolbyProps["ro.vendor.dolby.dax.version"].orEmpty(),
                    persistedValue = "",
                    status = PropVerificationStatus.UNVERIFIED_PLACEBO,
                    subsystem = PropSubsystem.SYSTEM_ID,
                    valueKind = PropValueKind.STRING,
                    verifiedBinaries = emptyList(),
                    isReadOnly = true,
                    note = "note_factory_info",
                ),
                DolbySystemProperty(
                    name = "vendor.audio.dolby.ds2.enabled",
                    currentValue = demoDolbyProps["vendor.audio.dolby.ds2.enabled"].orEmpty(),
                    persistedValue = "",
                    status = PropVerificationStatus.UNVERIFIED_PLACEBO,
                    subsystem = PropSubsystem.AUDIO_DAP,
                    valueKind = PropValueKind.BOOL_TRUE_FALSE,
                    verifiedBinaries = emptyList(),
                    isReadOnly = false,
                    note = "note_legacy_ds2",
                ),
            ),
        )

    override suspend fun setDolbyProperty(
        key: String,
        value: String,
        persistToModule: Boolean,
        appVersionName: String,
        appVersionCode: Int,
    ): Result<String> {
        demoDolbyProps[key] = value
        return Result.success("Demo $key=$value")
    }

    companion object {
        private val DEMO_TINYMIX_LINES = listOf(
            "0\tINT\t1\tRX_RX0 Digital Volume\t84 (range 0->124)",
            "1\tINT\t1\tRX_RX1 Digital Volume\t84 (range 0->124)",
            "2\tINT\t1\tTX_DEC0 Volume\t84 (range 0->124)",
            "3\tENUM\t1\tRX0 HPF cut off\tCF_NEG_3DB_4HZ, >CF_NEG_3DB_25HZ, CF_NEG_3DB_75HZ",
            "4\tENUM\t1\tRX_HPH_PWR_MODE\tULP, LOHIFI, >NORMAL, HIFI",
            "5\tBOOL\t1\tSoftclip0 Enable\tOn",
            "6\tBOOL\t1\tHiFi Filter\tOff",
            "7\tENUM\t1\tRX_CDC_DMA_RX_0 Format\tS16_LE, >S24_LE, S32_LE",
            "8\tENUM\t1\tRX_CDC_DMA_RX_0 SampleRate\tKHZ_44P1, KHZ_48, >KHZ_96, KHZ_192",
            "9\tENUM\t1\tCIRRUS SP Load Config\t>Default, Load",
        )

        private val DEMO_AUDIO_FLINGER_DUMP = """
            Output thread 0x7b901000, name AudioOut_D, tid 2410, type 1 (DIRECT):
              Standby: no
              Sample rate: 96000 Hz
              HAL format: 0x6 (pcm24)
              HAL channel count: 2
              Latency (ms): 16
              Output device: AUDIO_DEVICE_OUT_USB_HEADSET
              FastMixer: active
              Tracks of which 1 are active
              Id Active Client Session Port Id S Rate  Fmt Chn mask  Profile
               1    yes   10240      58      12 A 96000 0x6 0x00000003 0
              Effect Chains:
                Effect 0: name=Dolby Atmos, uuid=9d4921da-8225-4f29-aefa-39537a04bcaa, state=ENABLED
        """.trimIndent()

        private val DEMO_MIXER_XML = """
            <?xml version="1.0" encoding="utf-8"?>
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX_RX1 Digital Volume" value="84" />
                <ctl name="TX_DEC0 Volume" value="84" />
                <ctl name="RX0 HPF cut off" value="CF_NEG_3DB_25HZ" />
                <ctl name="RX_HPH_PWR_MODE" value="NORMAL" />
                <ctl name="Softclip0 Enable" value="1" />
                <ctl name="HiFi Filter" value="0" />
            </mixer>
        """.trimIndent()

        private val DEMO_VOLUME_TABLES_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <volumes>
                <reference name="DEFAULT_DEVICE_CATEGORY_HEADSET_VOLUME_CURVE">
                    <point>1,-6400</point>
                    <point>33,-4100</point>
                    <point>66,-2100</point>
                    <point>100,-200</point>
                </reference>
                <reference name="DEFAULT_DEVICE_CATEGORY_SPEAKER_VOLUME_CURVE">
                    <point>1,-5800</point>
                    <point>20,-4200</point>
                    <point>60,-1900</point>
                    <point>100,-150</point>
                </reference>
            </volumes>
        """.trimIndent()

        private val DEMO_AUDIO_POLICY_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <audioPolicyConfiguration version="7.0">
                <modules>
                    <module name="primary" halVersion="3.0">
                        <mixPorts>
                            <mixPort name="primary output" role="source">
                                <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="44100,48000,96000,192000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                            </mixPort>
                        </mixPorts>
                    </module>
                </modules>
            </audioPolicyConfiguration>
        """.trimIndent()

        private val DEMO_RESOURCE_MANAGER_XML = """
            <?xml version="1.0" encoding="utf-8"?>
            <resource_manager_info>
                <device_profile>
                    <out-device>
                        <id>PAL_DEVICE_OUT_WIRED_HEADPHONE</id>
                        <sample_rate>48000</sample_rate>
                        <bit_width>16</bit_width>
                        <snd_device_name>headphones</snd_device_name>
                    </out-device>
                </device_profile>
            </resource_manager_info>
        """.trimIndent()

        private val DEMO_AUDIO_EFFECTS_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <audio_effects_conf version="2.0">
                <libraries>
                    <library name="dap" path="libswdap.so"/>
                    <library name="dynamics_processing" path="libdynproc.so"/>
                </libraries>
                <effects>
                    <effect name="dap" library="dap" uuid="9d4921da-8225-4f29-aefa-39537a04bcaa"/>
                    <effect name="dynamics_processing" library="dynamics_processing" uuid="e0e6539b-1781-7261-676f-6d7573696340"/>
                </effects>
            </audio_effects_conf>
        """.trimIndent()

        private val DEMO_IO_POLICY_CONF = """
            default {
              flags AUDIO_OUTPUT_FLAG_PRIMARY
              formats AUDIO_FORMAT_PCM_16_BIT
              sampling_rates 48000
              bit_width 16
              app_type 69936
            }
        """.trimIndent()

        private val DEMO_DAX3_OEM_XML = buildDemoDax3Xml()

        private fun buildDemoDax3Xml(): String {
            val freqs20 = listOf(47, 141, 234, 328, 469, 656, 844, 1031, 1313, 1688, 2250, 3000, 3750, 4688, 5813, 7125, 9000, 11250, 13875, 19688)
            val geqMusic = listOf(48, 40, 24, 8, 0, -8, -4, 0, 8, 16, 24, 32, 24, 16, 20, 28, 36, 32, 24, 16)
            val geqMovie = listOf(64, 48, 24, 0, -12, -8, 12, 24, 32, 36, 28, 16, 12, 16, 20, 24, 16, 8, 0, 0)
            val geqGame = listOf(40, 32, 16, 0, -8, 0, 16, 24, 32, 40, 48, 40, 32, 24, 28, 36, 32, 20, 12, 8)
            val ieqDetailed = listOf(110, 125, 132, 135, 138, 140, 142, 145, 148, 150, 154, 158, 160, 162, 164, 165, 162, 156, 148, 136)
            val ieqWarm = listOf(155, 152, 146, 140, 134, 130, 126, 122, 118, 114, 110, 108, 106, 104, 102, 100, 98, 94, 90, 84)
            val optL = listOf(-48, -24, 0, 16, 12, 0, -8, 0, 12, 16, 20, 16, 8, 0, 8, 16, 20, 12, 4, -8)
            val optR = listOf(-40, -20, 4, 16, 12, 4, -4, 4, 12, 16, 16, 12, 8, 4, 12, 20, 24, 16, 8, -4)
            val flatCeq = List(77) { "1073741824,0" }.joinToString(",")

            fun geqXml(id: Int, gains: List<Int>) = buildString {
                appendLine("""  <preset id="$id" type="geq">""")
                appendLine("""    <data>""")
                appendLine("""      <graphic-equalizer-bands>""")
                freqs20.zip(gains).forEach { (f, g) ->
                    appendLine("""        <band_geq frequency="$f" gain="$g"/>""")
                }
                appendLine("""      </graphic-equalizer-bands>""")
                appendLine("""    </data>""")
                appendLine("""  </preset>""")
            }

            fun ieqXml(id: Int, name: String, targets: List<Int>) = buildString {
                appendLine("""  <preset id="$id" name="$name" type="ieq">""")
                appendLine("""    <data>""")
                appendLine("""      <ieq-bands>""")
                freqs20.zip(targets).forEach { (f, t) ->
                    appendLine("""        <band_ieq frequency="$f" target="$t"/>""")
                }
                appendLine("""      </ieq-bands>""")
                appendLine("""    </data>""")
                appendLine("""  </preset>""")
            }

            fun optXml(l: List<Int>, r: List<Int>) = buildString {
                appendLine("""      <audio-optimizer-bands>""")
                freqs20.indices.forEach { i ->
                    appendLine("""        <band_optimizer frequency="${freqs20[i]}" gain_left="${l[i]}" gain_right="${r[i]}"/>""")
                }
                appendLine("""      </audio-optimizer-bands>""")
            }

            fun regXml() = buildString {
                appendLine("""      <regulator-tuning>""")
                freqs20.forEach { f ->
                    appendLine("""        <band_regulator frequency="$f" threshold_low="-240" threshold_high="-96" isolated_band="false"/>""")
                }
                appendLine("""      </regulator-tuning>""")
            }

            return buildString {
                appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
                appendLine("""<device_data>""")
                appendLine("""  <!-- NLSound 2.0 Demo DAX3 XML Reference -->""")
                appendLine("""  <format_version major="3" minor="5" maintenance="1"/>""")
                appendLine("""  <tool_version major="3" minor="10" maintenance="2"/>""")
                append(ieqXml(1, "detailed", ieqDetailed))
                append(ieqXml(2, "warm", ieqWarm))
                append(geqXml(0, List(20) { 0 }))
                append(geqXml(1, geqMovie))
                append(geqXml(2, geqMusic))
                append(geqXml(3, geqGame))
                appendLine("""  <profile id="0" name="Dynamic" group="default">""")
                appendLine("""    <data>""")
                appendLine("""      <volume-modeler-enable value="true"/>""")
                appendLine("""      <endpoint_type id="speaker">""")
                appendLine("""        <include geq_preset="0" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="true"/>""")
                appendLine("""        <ieq-amount value="6"/>""")
                appendLine("""        <dialog-enhancer-enable value="true"/>""")
                appendLine("""        <dialog-enhancer-amount value="4"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="true"/>""")
                appendLine("""        <volume-leveler-amount value="4"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="64"/>""")
                appendLine("""        <mi-dialog-enhancer-steering-enable value="true"/>""")
                appendLine("""        <mi-surround-compressor-steering-enable value="true"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""      <endpoint_type id="headphone">""")
                appendLine("""        <include geq_preset="0" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="false"/>""")
                appendLine("""        <dialog-enhancer-enable value="false"/>""")
                appendLine("""        <dialog-enhancer-amount value="0"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="false"/>""")
                appendLine("""        <volume-leveler-amount value="0"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="48"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""    </data>""")
                appendLine("""  </profile>""")
                appendLine("""  <profile id="1" name="Movie" group="default">""")
                appendLine("""    <data>""")
                appendLine("""      <volume-modeler-enable value="true"/>""")
                appendLine("""      <endpoint_type id="speaker">""")
                appendLine("""        <include geq_preset="1" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="true"/>""")
                appendLine("""        <ieq-amount value="7"/>""")
                appendLine("""        <dialog-enhancer-enable value="true"/>""")
                appendLine("""        <dialog-enhancer-amount value="7"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="true"/>""")
                appendLine("""        <volume-leveler-amount value="6"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="96"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""      <endpoint_type id="headphone">""")
                appendLine("""        <include geq_preset="1" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <dialog-enhancer-enable value="true"/>""")
                appendLine("""        <dialog-enhancer-amount value="6"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="true"/>""")
                appendLine("""        <volume-leveler-amount value="4"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="80"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""    </data>""")
                appendLine("""  </profile>""")
                appendLine("""  <profile id="2" name="Music" group="default">""")
                appendLine("""    <data>""")
                appendLine("""      <volume-modeler-enable value="false"/>""")
                appendLine("""      <endpoint_type id="speaker">""")
                appendLine("""        <include geq_preset="2" ieq_preset="2"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="false"/>""")
                appendLine("""        <ieq-amount value="4"/>""")
                appendLine("""        <dialog-enhancer-enable value="false"/>""")
                appendLine("""        <dialog-enhancer-amount value="2"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="false"/>""")
                appendLine("""        <volume-leveler-enable value="false"/>""")
                appendLine("""        <volume-leveler-amount value="0"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="64"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""      <endpoint_type id="headphone">""")
                appendLine("""        <include geq_preset="2" ieq_preset="2"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="false"/>""")
                appendLine("""        <ieq-amount value="3"/>""")
                appendLine("""        <dialog-enhancer-enable value="false"/>""")
                appendLine("""        <dialog-enhancer-amount value="0"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="false"/>""")
                appendLine("""        <volume-leveler-amount value="0"/>""")
                appendLine("""        <surround-decoder-enable value="false"/>""")
                appendLine("""        <surround-boost value="32"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""    </data>""")
                appendLine("""  </profile>""")
                appendLine("""  <profile id="3" name="Game" group="default">""")
                appendLine("""    <data>""")
                appendLine("""      <volume-modeler-enable value="false"/>""")
                appendLine("""      <endpoint_type id="speaker">""")
                appendLine("""        <include geq_preset="3" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <ieq-enable value="true"/>""")
                appendLine("""        <ieq-amount value="5"/>""")
                appendLine("""        <dialog-enhancer-enable value="true"/>""")
                appendLine("""        <dialog-enhancer-amount value="5"/>""")
                appendLine("""        <bass-enhancer-enable value="true"/>""")
                appendLine("""        <virtualizer-enable value="true"/>""")
                appendLine("""        <volume-leveler-enable value="false"/>""")
                appendLine("""        <volume-leveler-amount value="0"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="112"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""      <endpoint_type id="headphone">""")
                appendLine("""        <include geq_preset="3" ieq_preset="1"/>""")
                appendLine("""        <graphic-equalizer-enable value="true"/>""")
                appendLine("""        <surround-decoder-enable value="true"/>""")
                appendLine("""        <surround-boost value="96"/>""")
                appendLine("""      </endpoint_type>""")
                appendLine("""    </data>""")
                appendLine("""  </profile>""")
                appendLine("""  <tuning name="speaker_music" endpoint_type="speaker" mono_device="false" tuned_rate="48000" orientation="1" output_channels="2">""")
                appendLine("""    <device_id id="default_internal_speaker" endpoint_port="internal_speaker"/>""")
                appendLine("""    <data>""")
                append(optXml(optL, optR))
                append(regXml())
                appendLine("""      <audio-optimizer-enable value="true"/>""")
                appendLine("""      <complex-equalizer-enable value="false"/>""")
                appendLine("""      <complex-equalizer-tuning-left value="$flatCeq"/>""")
                appendLine("""      <complex-equalizer-tuning-right value="$flatCeq"/>""")
                appendLine("""      <bass-enhancer-enable value="true"/>""")
                appendLine("""      <bass-enhancer-boost value="96"/>""")
                appendLine("""      <bass-enhancer-cutoff-frequency value="160"/>""")
                appendLine("""      <bass-enhancer-width value="16"/>""")
                appendLine("""      <virtual-bass-mode value="2"/>""")
                appendLine("""      <virtual-bass-overall-gain value="0"/>""")
                appendLine("""      <virtual-bass-slope-gain value="-12"/>""")
                appendLine("""      <virtual-bass-src-freqs frequency_low="40" frequency_high="151"/>""")
                appendLine("""      <virtual-bass-mix-freqs frequency_low="100" frequency_high="320"/>""")
                appendLine("""      <virtual-bass-subgains harmonic_2="-6" harmonic_3="-36" harmonic_4="-192"/>""")
                appendLine("""      <regulator-enable value="true"/>""")
                appendLine("""      <regulator-speaker-dist-enable value="false"/>""")
                appendLine("""      <regulator-overdrive value="48"/>""")
                appendLine("""      <regulator-timbre-preservation value="12"/>""")
                appendLine("""      <regulator-relaxation-amount value="6"/>""")
                appendLine("""      <volume-max-boost value="96"/>""")
                appendLine("""    </data>""")
                appendLine("""  </tuning>""")
                appendLine("""  <tuning name="headphone_music" endpoint_type="headphone" mono_device="false" tuned_rate="48000" orientation="1" output_channels="2">""")
                appendLine("""    <device_id id="default_headphone" endpoint_port="headphone"/>""")
                appendLine("""    <data>""")
                append(optXml(List(20) { 0 }, List(20) { 0 }))
                append(regXml())
                appendLine("""      <audio-optimizer-enable value="false"/>""")
                appendLine("""      <complex-equalizer-enable value="false"/>""")
                appendLine("""      <complex-equalizer-tuning-left value="$flatCeq"/>""")
                appendLine("""      <complex-equalizer-tuning-right value="$flatCeq"/>""")
                appendLine("""      <bass-enhancer-enable value="true"/>""")
                appendLine("""      <bass-enhancer-boost value="48"/>""")
                appendLine("""      <bass-enhancer-cutoff-frequency value="90"/>""")
                appendLine("""      <bass-enhancer-width value="16"/>""")
                appendLine("""      <regulator-enable value="false"/>""")
                appendLine("""      <volume-max-boost value="64"/>""")
                appendLine("""    </data>""")
                appendLine("""  </tuning>""")
                appendLine("""  <tuning name="bluetooth_music" endpoint_type="headphone" mono_device="false" tuned_rate="48000" orientation="1" output_channels="2">""")
                appendLine("""    <device_id id="default_bluetooth" endpoint_port="bluetooth"/>""")
                appendLine("""    <data>""")
                append(optXml(List(20) { 0 }, List(20) { 0 }))
                append(regXml())
                appendLine("""      <audio-optimizer-enable value="false"/>""")
                appendLine("""      <complex-equalizer-enable value="false"/>""")
                appendLine("""      <complex-equalizer-tuning-left value="$flatCeq"/>""")
                appendLine("""      <complex-equalizer-tuning-right value="$flatCeq"/>""")
                appendLine("""      <bass-enhancer-enable value="true"/>""")
                appendLine("""      <bass-enhancer-boost value="64"/>""")
                appendLine("""      <bass-enhancer-cutoff-frequency value="100"/>""")
                appendLine("""      <bass-enhancer-width value="16"/>""")
                appendLine("""      <regulator-enable value="false"/>""")
                appendLine("""      <volume-max-boost value="64"/>""")
                appendLine("""    </data>""")
                appendLine("""  </tuning>""")
                appendLine("""</device_data>""")
            }
        }
    }
}
