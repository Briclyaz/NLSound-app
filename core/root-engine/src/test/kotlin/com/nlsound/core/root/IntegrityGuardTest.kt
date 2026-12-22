package com.nlsound.core.root

import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AlsaControlType
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.sha256Hex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class IntegrityTestBackend : RootBackend {
    override val tinymixPath: String = "/system/bin/tinymix"
    override val overridifyScannerPath: String = "/nonexistent/liboverridify_scan.so"

    val files = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()
    val props = LinkedHashMap<String, String>()
    val disabledModules = LinkedHashSet<String>()

    override suspend fun detectRootStatus(): RootStatus = RootStatus(isRootGranted = true, managerType = RootManagerType.KERNELSU)
    override suspend fun exec(command: String): ShellExecResult = ShellExecResult(0, emptyList(), emptyList())
    override suspend fun execLines(commands: List<String>): ShellExecResult = ShellExecResult(0, emptyList(), emptyList())
    override suspend fun getProp(key: String): String = props[key].orEmpty()
    override suspend fun setPersistProp(key: String, value: String): Boolean {
        props[key] = value
        return true
    }
    override suspend fun deleteProp(key: String): Boolean {
        props.remove(key)
        return true
    }
    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) {}
    override suspend fun disableConflictingModule(moduleId: String): Boolean {
        disabledModules += moduleId
        return true
    }
    override suspend fun exists(path: String): Boolean = files.containsKey(path) || dirs.contains(path)
    override suspend fun isDirectory(path: String): Boolean = path in dirs || files.keys.any { it.startsWith("$path/") }
    override suspend fun mkdirs(path: String): Boolean {
        dirs += path
        return true
    }
    override suspend fun readBytes(path: String): ByteArray? = files[path]
    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) dirs += parent
        files[path] = bytes.copyOf()
        return true
    }
    override suspend fun deleteRecursive(path: String): Boolean {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
        dirs.removeAll { it == path || it.startsWith("$path/") }
        return true
    }
    override suspend fun listDir(path: String): List<String> = emptyList()
    override suspend fun scanHardwareProfile(
        remoteAcdbArchiveName: String?,
        allowColdPropScan: Boolean,
    ): DeviceHardwareProfile = DeviceHardwareProfile()
    override suspend fun collectDiagnostics(expectedRules: List<TinymixRule>, activeConfig: TweakConfig): DiagnosticsSnapshot = DiagnosticsSnapshot()
    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> = emptyList()
    override suspend fun readActiveStreams(): List<ActiveAudioStream> = emptyList()
    override suspend fun readBluetoothStatus(): BluetoothAudioStatus = BluetoothAudioStatus()

    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean {
        val jsonMap = systemProps.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
        writeText(RootPaths.SYSTEM_PROPS_STORE_FILE, jsonMap)
        writeText(RootPaths.SYSTEM_PROP_FILE, systemProps.entries.joinToString("\n") { "${it.key}=${it.value}" })
        return true
    }

    override suspend fun rebuildUnifiedPostFsData(): Boolean {
        writeText("${RootPaths.COMPANION_DIR}/post-fs-data.sh", "#!/system/bin/sh\n")
        return true
    }

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> = Result.success(DolbyDeviceEnvironment())
    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> = Result.failure(UnsupportedOperationException())
    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> = Result.success("ok")
    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> = Result.success(LiveSqliteState())
    override suspend fun commitDolbySystemlessXml(targetXmlPath: String, patchedXml: String, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
    override suspend fun clearDolbyOverlayOnly(): Result<String> = Result.success("ok")
    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> = Result.success(TeeVerificationResult(true, emptyList(), emptyMap()))
    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> = Result.success(emptyList())
    override suspend fun setDolbyProperty(key: String, value: String, persistToModule: Boolean, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
}

class IntegrityGuardTest {

    private val stockMixerXml = """
        <mixer>
            <ctl name="RX_RX0 Digital Volume" value="84" />
            <ctl name="RX_Softclip Enable" value="1" />
            <path name="speaker">
                <ctl name="RX_RX0 Digital Volume" value="84" />
            </path>
        </mixer>
    """.trimIndent()

    private fun testHardware() = DeviceHardwareProfile(
        deviceCodename = "test_dev",
        alsaControls = listOf(
            AlsaControlInfo(id = 0, name = "RX_RX0 Digital Volume", type = AlsaControlType.INT, currentValue = "84", minInt = 0, maxInt = 124),
            AlsaControlInfo(id = 1, name = "RX_Softclip Enable", type = AlsaControlType.BOOL, currentValue = "1"),
        ),
        capabilities = AudioCapabilities(
            hasRxVolumeControl = true,
            stockRxVolume = 84,
            rxVolumeMin = 60,
            rxVolumeMax = 120,
            rxSafeCap = 100,
        ),
        inventory = AudioFileInventory(mixerPaths = listOf("/vendor/etc/mixer_paths.xml")),
    )

    private suspend fun setupAppliedEnvironment(
        backend: IntegrityTestBackend,
        hotRestart: Boolean = false,
        bootId: String = "boot-1",
        romFp: String = "OEM/test/dev:15/BUILD1/100:user/release-keys",
    ): Triple<TweakConfig, IntegrityGuardEngine, TransactionExecutor> {
        backend.writeText("/vendor/etc/mixer_paths.xml", stockMixerXml)
        backend.writeText("/proc/sys/kernel/random/boot_id", bootId)
        backend.props["ro.build.fingerprint"] = romFp

        val guard = IntegrityGuardEngine()
        val baselineStore = BaselineStore()
        val companion = UnifiedCompanionModuleManager()
        val planner = PatchPlanner()
        val executor = TransactionExecutor(
            baselineStore = baselineStore,
            companionManager = companion,
            integrityGuard = guard,
        )
        val cfg = TweakConfig(mediaVolumeGain = 94, bluetoothOptimization = true)
        val plan = planner.buildPlan(
            hw = testHardware(),
            previousConfig = TweakConfig(),
            targetConfig = cfg,
            baselineMeta = baselineStore.loadMeta(backend),
            expertMode = true,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
        )
        assertTrue(executor.execute(backend, plan, TransactionTrigger.MANUAL, "Init", hotRestartAudio = hotRestart).success)
        return Triple(cfg, guard, executor)
    }

    @Test
    fun idleStateSuppressesAlertsForNonCollidingThirdPartyAudioModules() = runTest {
        val backend = IntegrityTestBackend()
        backend.writeText("${RootPaths.COMPANION_DIR}/module.prop", "id=nlsound_engine\n")
        val guard = IntegrityGuardEngine()
        val probe = IntegrityProbeSnapshot(
            currentBootId = "boot-1",
            currentRomFingerprint = "ROM/1",
            activeModules = listOf(
                IntegrityModuleSummary(moduleId = "viper4android", name = "ViPER4Android", touchesAudioFiles = true),
            ),
        )
        val report = guard.verify(backend, TweakConfig(), probe)
        assertEquals(IntegrityStatus.IDLE, report.status)
        assertFalse(report.hasAlert)
        assertEquals(1, report.passiveAudioModules.size)
        assertEquals("viper4android", report.passiveAudioModules.first().moduleId)
    }

    @Test
    fun pendingRebootSuppressesUnmountedTargetsButStillCatchesDirectModuleTampering() = runTest {
        val backend = IntegrityTestBackend()
        val (cfg, guard, _) = setupAppliedEnvironment(backend, hotRestart = false, bootId = "boot-1")

        // Same boot, live /vendor/etc/mixer_paths.xml is still stock (not rebooted yet) -> NO false positive!
        val probeBeforeReboot = IntegrityProbeSnapshot(
            currentBootId = "boot-1",
            currentRomFingerprint = backend.props["ro.build.fingerprint"]!!,
            liveProps = backend.props.toMap(),
        )
        val report1 = guard.verify(backend, cfg, probeBeforeReboot)
        assertEquals(IntegrityStatus.PENDING_REBOOT, report1.status)
        assertFalse(report1.hasAlert)
        assertTrue(report1.pendingRebootCount > 0)

        // Now someone tampers directly with a file INSIDE /data/adb/modules/nlsound_engine before reboot -> MUST alert!
        backend.writeText("${RootPaths.COMPANION_DIR}/extra_partitions/vendor/etc/mixer_paths.xml", "<mixer><!-- hacked --></mixer>")
        val report2 = guard.verify(backend, cfg, probeBeforeReboot)
        assertEquals(IntegrityStatus.TAMPERED, report2.status)
        assertTrue(report2.hasAlert)
        assertTrue(report2.activeIssues.any { it.kind == IntegrityIssueKind.MODULE_FILE_MODIFIED })
    }

    @Test
    fun watchdogSelfDisableNeverTriggersFalseTamperingAlert() = runTest {
        val backend = IntegrityTestBackend()
        val (cfg, guard, _) = setupAppliedEnvironment(backend, bootId = "boot-1")
        backend.writeText("${RootPaths.COMPANION_DIR}/disable", "")
        backend.writeText(RootPaths.WATCHDOG_REPORT_FILE, "AUDIO_HAL_CRASHLOOP (restarts=2)")

        val report = guard.verify(
            backend = backend,
            activeConfig = cfg,
            probe = IntegrityProbeSnapshot(currentBootId = "boot-2", currentRomFingerprint = backend.props["ro.build.fingerprint"]!!),
        )
        assertEquals(IntegrityStatus.WATCHDOG_DISABLED, report.status)
        assertFalse(report.hasAlert)
    }

    @Test
    fun detectsShadowedTargetFileAndOverriddenPropWithCulpritAttributionAndIgnoreReTrigger() = runTest {
        val backend = IntegrityTestBackend()
        val (cfg, guard, _) = setupAppliedEnvironment(backend, bootId = "boot-1")

        val otherXml = """<mixer><ctl name="RX_RX0 Digital Volume" value="70" /></mixer>"""
        backend.writeText("/vendor/etc/mixer_paths.xml", otherXml)
        backend.props["persist.bluetooth.disableabsvol"] = "false"

        val culpritMod = IntegrityModuleSummary(
            moduleId = "rival_audio_mod",
            name = "Rival Audio Mod",
            touchesAudioFiles = true,
            overriddenPropKeys = mapOf("persist.bluetooth.disableabsvol" to "false"),
        )
        val probe = IntegrityProbeSnapshot(
            currentBootId = "boot-2",
            currentRomFingerprint = backend.props["ro.build.fingerprint"]!!,
            activeModules = listOf(culpritMod),
            targetAttributions = mapOf(
                "/vendor/etc/mixer_paths.xml" to TargetAttributionInfo(
                    targetPath = "/vendor/etc/mixer_paths.xml",
                    liveSha256 = otherXml.toByteArray().sha256Hex(),
                    sourceType = "OVERLAYFS",
                    culpritModuleId = "rival_audio_mod",
                    culpritModuleName = "Rival Audio Mod",
                ),
            ),
            liveProps = backend.props.toMap(),
        )

        val report = guard.verify(backend, cfg, probe)
        assertEquals(IntegrityStatus.TAMPERED, report.status)
        assertTrue(report.hasAlert)
        val fileIssue = report.activeIssues.first { it.kind == IntegrityIssueKind.TARGET_FILE_SHADOWED }
        assertEquals("rival_audio_mod", fileIssue.culpritModuleId)
        assertTrue(fileIssue.unifiedDiff.contains("94"))
        assertTrue(report.activeIssues.any { it.kind == IntegrityIssueKind.PROP_OVERRIDDEN && it.pathOrKey == "persist.bluetooth.disableabsvol" })

        // Ignore current state -> alert disappears while state is unchanged
        guard.ignoreIssues(backend, report.activeIssues)
        val ignoredReport = guard.verify(backend, cfg, probe)
        assertFalse(ignoredReport.hasAlert)
        assertEquals(IntegrityStatus.HEALTHY, ignoredReport.status)
        assertEquals(report.activeIssues.size, ignoredReport.ignoredIssues.size)

        // Mutate the file AGAIN -> fingerprint changes -> alert automatically re-triggers!
        val mutatedXml = """<mixer><ctl name="RX_RX0 Digital Volume" value="60" /></mixer>"""
        backend.writeText("/vendor/etc/mixer_paths.xml", mutatedXml)
        val probe2 = probe.copy(
            targetAttributions = mapOf(
                "/vendor/etc/mixer_paths.xml" to TargetAttributionInfo(
                    targetPath = "/vendor/etc/mixer_paths.xml",
                    liveSha256 = mutatedXml.toByteArray().sha256Hex(),
                    sourceType = "OVERLAYFS",
                    culpritModuleId = "rival_audio_mod",
                    culpritModuleName = "Rival Audio Mod",
                ),
            ),
        )
        val retriggered = guard.verify(backend, cfg, probe2)
        assertEquals(IntegrityStatus.TAMPERED, retriggered.status)
        assertTrue(retriggered.hasAlert)
        assertTrue(retriggered.activeIssues.any { it.kind == IntegrityIssueKind.TARGET_FILE_SHADOWED })
    }

    @Test
    fun recognizesAmlSkipMountAndHybridRepairHandlesBothStrategies() = runTest {
        val backend = IntegrityTestBackend()
        val (cfg, guard, executor) = setupAppliedEnvironment(backend, bootId = "boot-1")
        backend.writeText("${RootPaths.COMPANION_DIR}/skip_mount", "")

        val amlProbe = IntegrityProbeSnapshot(
            currentBootId = "boot-2",
            currentRomFingerprint = backend.props["ro.build.fingerprint"]!!,
            activeModules = listOf(
                IntegrityModuleSummary(moduleId = "aml", name = "Audio Modification Library", isAml = true, touchesAudioFiles = true),
            ),
            liveProps = backend.props.toMap(),
        )
        val amlReport = guard.verify(backend, cfg, amlProbe)
        assertEquals(IntegrityStatus.AML_MERGED, amlReport.status)
        assertTrue(amlReport.amlDetected)
        assertTrue(amlReport.activeIssues.any { it.kind == IntegrityIssueKind.AML_ACTIVE })

        // Strategy 1: Keep culprit + force priority on boot
        val keepRes = guard.repairIntegrity(
            backend = backend,
            hw = testHardware(),
            activeConfig = cfg,
            report = amlReport,
            strategy = RepairCulpritStrategy.KEEP_AND_FORCE_PRIORITY,
            expertMode = true,
            currentRomFingerprint = backend.props["ro.build.fingerprint"]!!,
            currentBootId = "boot-2",
            baselineStore = BaselineStore(),
            planner = PatchPlanner(),
            executor = executor,
            companionManager = UnifiedCompanionModuleManager(),
        )
        assertTrue(keepRes.success)
        assertTrue(keepRes.forcedPriorityEnabled)
        assertFalse(backend.exists("${RootPaths.COMPANION_DIR}/skip_mount"))
        assertFalse("aml" in backend.disabledModules)
        assertTrue(guard.isForcePriorityOnBoot(backend))
        assertTrue(backend.readText("${RootPaths.COMPANION_DIR}/service.sh")!!.contains("FORCE_ACTIVE=\"1\""))

        // Strategy 2: Disable culprits
        val disableRes = guard.repairIntegrity(
            backend = backend,
            hw = testHardware(),
            activeConfig = cfg,
            report = amlReport,
            strategy = RepairCulpritStrategy.DISABLE_CULPRITS,
            expertMode = true,
            currentRomFingerprint = backend.props["ro.build.fingerprint"]!!,
            currentBootId = "boot-2",
            baselineStore = BaselineStore(),
            planner = PatchPlanner(),
            executor = executor,
            companionManager = UnifiedCompanionModuleManager(),
        )
        assertTrue(disableRes.success)
        assertTrue("aml" in backend.disabledModules)
        assertFalse(guard.isForcePriorityOnBoot(backend))
    }

    @Test
    fun detectsOtaUpdateAndRebasesStockOriginalsCleanly() = runTest {
        val backend = IntegrityTestBackend()
        val (cfg, guard, executor) = setupAppliedEnvironment(
            backend,
            bootId = "boot-1",
            romFp = "OEM/test/dev:15/BUILD1/100:user/release-keys",
        )

        val newRomFp = "OEM/test/dev:16/BUILD2/200:user/release-keys"
        val newOemStock = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="88" />
                <ctl name="RX_Softclip Enable" value="1" />
                <ctl name="NewOtaControl" value="1" />
                <path name="speaker">
                    <ctl name="RX_RX0 Digital Volume" value="88" />
                </path>
            </mixer>
        """.trimIndent()
        backend.props["ro.build.fingerprint"] = newRomFp

        val otaProbe = IntegrityProbeSnapshot(
            currentBootId = "boot-2",
            currentRomFingerprint = newRomFp,
            targetAttributions = mapOf(
                "/vendor/etc/mixer_paths.xml" to TargetAttributionInfo(
                    targetPath = "/vendor/etc/mixer_paths.xml",
                    liveSha256 = backend.readBytes("${RootPaths.COMPANION_DIR}/extra_partitions/vendor/etc/mixer_paths.xml")!!.sha256Hex(),
                    oemStockSha256 = newOemStock.toByteArray().sha256Hex(),
                    sourceType = "NLSOUND_OVERLAY",
                ),
            ),
            liveProps = backend.props.toMap(),
        )

        val otaReport = guard.verify(backend, cfg, otaProbe)
        assertEquals(IntegrityStatus.OTA_DETECTED, otaReport.status)
        assertTrue(otaReport.hasAlert)

        val rebaseRes = guard.rebaseAfterOta(
            backend = backend,
            hw = testHardware(),
            activeConfig = cfg,
            expertMode = true,
            currentRomFingerprint = newRomFp,
            currentBootId = "boot-2",
            baselineStore = BaselineStore(),
            planner = PatchPlanner(),
            executor = executor,
            companionManager = UnifiedCompanionModuleManager(),
            trueOemStockReader = { newOemStock.toByteArray() },
        )
        assertTrue(rebaseRes.success)

        // Overlay must now contain the new ROM's NewOtaControl PLUS our patched volume=94!
        val rebuiltOverlay = backend.readText("${RootPaths.COMPANION_DIR}/extra_partitions/vendor/etc/mixer_paths.xml")!!
        assertTrue(rebuiltOverlay.contains("NewOtaControl"))
        assertTrue(rebuiltOverlay.contains("""name="RX_RX0 Digital Volume" value="94""""))
        assertEquals(newRomFp, guard.loadManifest(backend).romFingerprint)
    }

    @Test
    fun `verify detects external conflicting module props only when propTruth is complete`() = kotlinx.coroutines.runBlocking {
        val backend = IntegrityTestBackend()
        backend.writeText("${RootPaths.COMPANION_DIR}/module.prop", "id=nlsound_engine\n")
        val guard = IntegrityGuardEngine()
        val cfg = TweakConfig(disableLimitersAndDrc = true)
        val manifest = IntegrityManifest(
            version = 1,
            commitBootId = "boot-1",
            romFingerprint = "rom/1",
            hasActiveSystemTweaks = true,
        )
        guard.saveManifest(backend, manifest)

        val probe = IntegrityProbeSnapshot(
            currentBootId = "boot-1",
            currentRomFingerprint = "rom/1",
            activeModules = listOf(
                IntegrityModuleSummary(
                    moduleId = "bad_mmap_mod",
                    name = "Bad MMAP Mod",
                    overriddenPropKeys = mapOf("aaudio.mmap_exclusive_policy" to "3"),
                ),
            ),
            liveProps = mapOf("aaudio.mmap_exclusive_policy" to "3"),
        )

        val noTruthReport = guard.verify(backend, cfg, probe, propTruth = null, dolbyPresentOnDevice = true)
        assertEquals(IntegrityStatus.HEALTHY, noTruthReport.status)

        val incompleteTruth = com.nlsound.core.audio.PropTruthReport(isComplete = false)
        val incompleteReport = guard.verify(backend, cfg, probe, propTruth = incompleteTruth, dolbyPresentOnDevice = true)
        assertEquals(IntegrityStatus.HEALTHY, incompleteReport.status)

        val completeTruth = com.nlsound.core.audio.PropTruthReport(
            isComplete = true,
            entries = mapOf(
                "aaudio.mmap_exclusive_policy" to com.nlsound.core.audio.PropTruthEntry(
                    key = "aaudio.mmap_exclusive_policy",
                    isAlive = true,
                    liveValue = "3",
                    valueOrigin = com.nlsound.core.audio.PropValueOrigin.EXTERNAL_MODULE,
                    originDetail = "bad_mmap_mod",
                ),
            ),
        )
        val conflictReport = guard.verify(
            backend = backend,
            activeConfig = cfg,
            probe = probe,
            propTruth = completeTruth,
            dolbyPresentOnDevice = true,
        )
        assertEquals(IntegrityStatus.TAMPERED, conflictReport.status)
        assertTrue(conflictReport.affectedPropCount >= 1)
        assertTrue(conflictReport.culpritModules.any { it.moduleId == "bad_mmap_mod" })
        val issue = conflictReport.activeIssues.first { it.kind == IntegrityIssueKind.EXTERNAL_CONFLICTING_PROP }
        assertEquals("aaudio.mmap_exclusive_policy", issue.pathOrKey)
        assertEquals("bad_mmap_mod", issue.culpritModuleId)
    }
}
