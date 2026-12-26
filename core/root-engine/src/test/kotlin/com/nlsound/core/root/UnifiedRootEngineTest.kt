package com.nlsound.core.root

import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AlsaControlType
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.EffectsPolicyOption
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeRootBackend(
    private val blockPrimaryStorage: Boolean = false,
    private val corruptBackupWrites: Boolean = false,
    private val emulatedStorageMounted: Boolean = false,
) : RootBackend {
    override val tinymixPath: String = "/system/bin/tinymix"
    override val overridifyScannerPath: String = "/nonexistent/liboverridify_scan.so"

    val files = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()
    val props = LinkedHashMap<String, String>()
    val enabledPackages = LinkedHashSet<String>()
    var dolbyCleared = false
    var mergedSystemProps: Map<String, String> = emptyMap()

    override suspend fun detectRootStatus(): RootStatus = RootStatus(isRootGranted = true, managerType = RootManagerType.KERNELSU)

    override suspend fun exec(command: String): ShellExecResult {
        if (command.startsWith("pm list packages -e ")) {
            val pkg = command.substringAfter("'").substringBefore("'")
            return if (pkg in enabledPackages) ShellExecResult(0, listOf("package:$pkg"), emptyList())
            else ShellExecResult(0, emptyList(), emptyList())
        }
        if (command.startsWith("pm disable ")) {
            enabledPackages.remove(command.substringAfter("'").substringBefore("'"))
            return ShellExecResult(0, emptyList(), emptyList())
        }
        if (command.startsWith("pm enable ")) {
            enabledPackages.add(command.substringAfter("'").substringBefore("'"))
            return ShellExecResult(0, emptyList(), emptyList())
        }
        return ShellExecResult(0, emptyList(), emptyList())
    }

    override suspend fun execLines(commands: List<String>): ShellExecResult = ShellExecResult(0, emptyList(), emptyList())
    override suspend fun getProp(key: String): String = props[key].orEmpty()

    override suspend fun readText(path: String): String? = when (path) {
        "/proc/mounts" -> if (emulatedStorageMounted) {
            "tmpfs /storage/emulated tmpfs rw,seclabel,gid=1023 0 0\n"
        } else {
            "tmpfs /tmp tmpfs rw 0 0\n"
        }
        else -> super.readText(path)
    }
    override suspend fun setPersistProp(key: String, value: String): Boolean {
        props[key] = value
        return true
    }

    override suspend fun deleteProp(key: String): Boolean {
        props.remove(key)
        return true
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) {}
    override suspend fun disableConflictingModule(moduleId: String): Boolean = true

    override suspend fun exists(path: String): Boolean = files.containsKey(path) || dirs.contains(path)
    override suspend fun isDirectory(path: String): Boolean =
        path in dirs || files.keys.any { it.startsWith("$path/") }

    override suspend fun mkdirs(path: String): Boolean {
        if (blockPrimaryStorage && path.startsWith("/storage/emulated/0")) return false
        dirs += path
        return true
    }

    override suspend fun readBytes(path: String): ByteArray? = files[path]

    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean {
        if (blockPrimaryStorage && path.startsWith("/storage/emulated/0")) return false
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) dirs += parent
        files[path] = if (corruptBackupWrites && path.contains("/backups/") && !path.endsWith(".nlsound_probe")) {
            bytes.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0].toInt() xor 0xFF).toByte() }
        } else {
            bytes.copyOf()
        }
        return true
    }

    override suspend fun deleteRecursive(path: String): Boolean {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
        dirs.removeAll { it == path || it.startsWith("$path/") }
        return true
    }

    override suspend fun listDir(path: String): List<String> {
        val prefix = if (path.endsWith("/")) path else "$path/"
        return files.keys.mapNotNull { k ->
            if (k.startsWith(prefix)) k.removePrefix(prefix).substringBefore('/') else null
        }.distinct()
    }

    override suspend fun scanHardwareProfile(
        remoteAcdbArchiveName: String?,
        allowColdPropScan: Boolean,
    ): DeviceHardwareProfile = DeviceHardwareProfile()
    override suspend fun collectDiagnostics(expectedRules: List<TinymixRule>, activeConfig: TweakConfig): DiagnosticsSnapshot = DiagnosticsSnapshot()
    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> = emptyList()
    override suspend fun readActiveStreams(): List<ActiveAudioStream> = emptyList()
    override suspend fun readBluetoothStatus(): BluetoothAudioStatus = BluetoothAudioStatus()

    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean {
        mergedSystemProps = systemProps
        writeText(RootPaths.SYSTEM_PROP_FILE, systemProps.entries.joinToString("\n") { "${it.key}=${it.value}" })
        return true
    }

    override suspend fun rebuildUnifiedPostFsData(): Boolean {
        writeText("${RootPaths.COMPANION_DIR}/post-fs-data.sh", "#!/system/bin/sh\n# Unified Bootloop Guard\n")
        return true
    }

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> = Result.success(DolbyDeviceEnvironment())
    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> = Result.failure(UnsupportedOperationException())
    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> = Result.success("ok")
    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> = Result.success(LiveSqliteState())
    override suspend fun commitDolbySystemlessXml(targetXmlPath: String, patchedXml: String, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
    override suspend fun clearDolbyOverlayOnly(): Result<String> {
        dolbyCleared = true
        return Result.success("cleared")
    }

    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> = Result.success(TeeVerificationResult(true, emptyList(), emptyMap()))
    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> = Result.success(emptyList())
    override suspend fun setDolbyProperty(key: String, value: String, persistToModule: Boolean, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
}

class UnifiedRootEngineTest {

    @Test
    fun publicBackupManagerWritesImmutableStockAndVerifiesSha256() = runTest {
        val backend = FakeRootBackend(emulatedStorageMounted = true)
        val stockMixer = "<mixer><ctl name=\"RX_RX0 Digital Volume\" value=\"84\"/></mixer>".toByteArray()
        backend.files["/vendor/etc/mixer_paths.xml"] = stockMixer

        val mgr = PublicBackupManager()
        val res1 = mgr.backupFilesBeforeApply(
            backend = backend,
            filePaths = listOf("/vendor/etc/mixer_paths.xml"),
            deviceCodename = "test_device",
            reason = "First tweak",
            nowMillis = 1710000000000L,
        )
        assertTrue(res1.success)
        assertEquals(1, res1.copiedStockCount)
        assertEquals(1, res1.copiedSnapshotCount)

        // Root is resolved from the live /proc/mounts emulated-storage mount, not a hardcoded user id
        val stockDst = "/storage/emulated/NLSound/backups/stock/vendor/etc/mixer_paths.xml"
        assertArrayEquals(stockMixer, backend.files[stockDst])

        // Modify live file and run backup again: stock must remain untouched
        backend.files["/vendor/etc/mixer_paths.xml"] = "<mixer><ctl name=\"RX_RX0 Digital Volume\" value=\"96\"/></mixer>".toByteArray()
        val res2 = mgr.backupFilesBeforeApply(
            backend = backend,
            filePaths = listOf("/vendor/etc/mixer_paths.xml"),
            deviceCodename = "test_device",
            reason = "Second tweak",
            nowMillis = 1710000060000L,
        )
        assertTrue(res2.success)
        assertEquals(0, res2.copiedStockCount)
        assertEquals(1, res2.copiedSnapshotCount)
        assertArrayEquals(stockMixer, backend.files[stockDst])
    }

    @Test
    fun publicBackupManagerAbortsOnSha256MismatchAndSupportsDataMediaFallback() = runTest {
        val corruptBackend = FakeRootBackend(corruptBackupWrites = true, emulatedStorageMounted = true)
        corruptBackend.files["/vendor/etc/mixer_paths.xml"] = "<mixer/>".toByteArray()
        val corruptRes = PublicBackupManager().backupFilesBeforeApply(corruptBackend, listOf("/vendor/etc/mixer_paths.xml"), "test_device", "corrupt")
        assertFalse(corruptRes.success)
        assertNotNull(corruptRes.errorMessage)

        val fallbackBackend = FakeRootBackend(blockPrimaryStorage = true)
        val xml = "<policy/>".toByteArray()
        fallbackBackend.files["/vendor/etc/audio_policy_configuration.xml"] = xml
        val fbRes = PublicBackupManager().backupFilesBeforeApply(fallbackBackend, listOf("/vendor/etc/audio_policy_configuration.xml"), "test_device", "fallback")
        assertTrue(fbRes.success)
        assertArrayEquals(xml, fallbackBackend.files["/data/local/nlsound_backups/stock/vendor/etc/audio_policy_configuration.xml"])
    }

    @Test
    fun findUnbackedStockFilesSkipsPromptOnceVerifiedAndRechecksNewOrCorruptedFiles() = runTest {
        val backend = FakeRootBackend(emulatedStorageMounted = true)
        val mixerPath = "/vendor/etc/mixer_paths.xml"
        val policyPath = "/vendor/etc/audio_policy_configuration.xml"
        backend.files[mixerPath] = "<mixer/>".toByteArray()
        backend.files[policyPath] = "<policy/>".toByteArray()

        val mgr = PublicBackupManager()

        // Before any backup: all requested files are reported unbacked
        assertEquals(listOf(mixerPath), mgr.findUnbackedStockFiles(backend, listOf(mixerPath)))
        assertFalse(mgr.areStockFilesBackedUp(backend, listOf(mixerPath)))

        // After backing up mixer_paths.xml: subsequent checks report empty (skip backup prompt)
        val res1 = mgr.backupFilesBeforeApply(backend, listOf(mixerPath), "test_device", "initial")
        assertTrue(res1.success)
        assertTrue(mgr.findUnbackedStockFiles(backend, listOf(mixerPath)).isEmpty())
        assertTrue(mgr.areStockFilesBackedUp(backend, listOf(mixerPath)))

        // When a new tweak touches a brand-new stock file, only the new file is unbacked
        assertEquals(listOf(policyPath), mgr.findUnbackedStockFiles(backend, listOf(mixerPath, policyPath)))

        // If the backed-up stock file on storage is corrupted or removed, it is flagged again
        backend.files["/storage/emulated/NLSound/backups/stock/vendor/etc/mixer_paths.xml"] = "<corrupt/>".toByteArray()
        assertEquals(listOf(mixerPath), mgr.findUnbackedStockFiles(backend, listOf(mixerPath)))
    }

    @Test
    fun transactionExecutorAndUnifiedFullStockRestoreRevertSystemAndDolbyCleanly() = runTest {
        val backend = FakeRootBackend()
        val stockMixer = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX_Softclip Enable" value="1" />
                <path name="speaker">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
            </mixer>
        """.trimIndent()
        backend.writeText("/vendor/etc/mixer_paths.xml", stockMixer)
        backend.enabledPackages += "com.android.musicfx"
        backend.props["persist.bluetooth.disableabsvol"] = "false"

        val hw = DeviceHardwareProfile(
            deviceCodename = "generic_test",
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
                installedEffectPackages = listOf("com.android.musicfx"),
            ),
            inventory = AudioFileInventory(mixerPaths = listOf("/vendor/etc/mixer_paths.xml")),
        )

        val baselineStore = BaselineStore()
        val companion = UnifiedCompanionModuleManager()
        val planner = PatchPlanner()
        val executor = TransactionExecutor(
            auditRecorder = null,
            baselineStore = baselineStore,
            companionManager = companion,
        )
        val rollback = RollbackCoordinator(
            auditRecorder = null,
            planner = planner,
            executor = executor,
            baselineStore = baselineStore,
            companionManager = companion,
        )

        val appliedCfg = TweakConfig(
            mediaVolumeGain = 94,
            bluetoothOptimization = true,
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
            hardwareTinymixTweaks = true,
        )
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = appliedCfg,
            baselineMeta = baselineStore.loadMeta(backend),
            expertMode = true,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
        )
        val execRes = executor.execute(backend, plan, TransactionTrigger.MANUAL, "Apply dynamic gain")
        assertTrue(execRes.success)

        val overlayMixer = backend.readText("${RootPaths.COMPANION_DIR}/extra_partitions/vendor/etc/mixer_paths.xml")!!
        assertFalse(backend.exists("${RootPaths.COMPANION_DIR}/system/vendor/etc/mixer_paths.xml"))
        assertTrue(overlayMixer.contains("""name="RX_RX0 Digital Volume" value="94""""))
        assertTrue(overlayMixer.contains("""name="RX_Softclip Enable" value="0""""))
        assertEquals("true", backend.props["persist.bluetooth.disableabsvol"])
        assertFalse("com.android.musicfx" in backend.enabledPackages)

        val restoreRes = rollback.fullStockRestore(backend, hw)
        assertTrue(restoreRes.success)
        assertTrue(backend.dolbyCleared)
        assertEquals("false", backend.props["persist.bluetooth.disableabsvol"])
        assertNull(backend.props["persist.bluetooth.sbc_hd_higher_bitrate"])
        assertTrue("com.android.musicfx" in backend.enabledPackages)
        assertFalse(backend.exists("${RootPaths.COMPANION_DIR}/extra_partitions/vendor/etc/mixer_paths.xml"))
        assertEquals(TweakConfig(), executor.loadActiveConfig(backend))
    }

    @Test
    fun selinuxContextHelperUsesToyboxSafeVendorContextsWithoutReferenceFlag() {
        assertEquals("u:object_r:vendor_configs_file:s0", SelinuxContextHelper.fallbackContextForPath("/vendor/etc"))
        assertEquals("u:object_r:vendor_configs_file:s0", SelinuxContextHelper.fallbackContextForPath("/vendor/etc/mixer_paths_kalama_mtp.xml"))
        assertEquals("u:object_r:vendor_configs_file:s0", SelinuxContextHelper.fallbackContextForPath("/odm/etc/audio/resourcemanager.xml"))
        assertEquals("u:object_r:vendor_file:s0", SelinuxContextHelper.fallbackContextForPath("/vendor"))
        assertEquals("u:object_r:vendor_file:s0", SelinuxContextHelper.fallbackContextForPath("/odm"))
        assertEquals("u:object_r:system_file:s0", SelinuxContextHelper.fallbackContextForPath("/system/etc/audio_policy.conf"))

        val cloneCmd = SelinuxContextHelper.buildCloneContextCommand(
            "/vendor/etc/mixer_paths_kalama_mtp.xml",
            "/data/adb/modules/nlsound_engine/system/vendor/etc/mixer_paths_kalama_mtp.xml",
        )
        assertFalse("Must never use GNU-only chcon --reference on Android Toybox", cloneCmd.contains("--reference"))
        assertTrue(cloneCmd.contains("u:object_r:vendor_configs_file:s0"))
        assertTrue(cloneCmd.contains("u:object_r:ksu_file:*"))
        assertTrue(cloneCmd.contains("u:object_r:adb_data_file:*"))

        val relabelCmd = SelinuxContextHelper.buildRelabelOverlayTreeCommand(RootPaths.COMPANION_DIR)
        assertFalse("Must never use GNU-only chcon --reference on Android Toybox", relabelCmd.contains("--reference"))
        assertTrue(relabelCmd.contains("stat -c %C"))
        assertTrue(relabelCmd.contains("ls -dZ"))
    }

    @Test
    fun cleanRebuildPrunesStaleOverlaysPropsAndPackagesWhilePreservingDolby() = runTest {
        val backend = FakeRootBackend()
        val stockMixer = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <path name="speaker">
                    <ctl name="RX_RX0 Digital Volume" value="84" />
                </path>
            </mixer>
        """.trimIndent()
        backend.files["/vendor/etc/mixer_paths.xml"] = stockMixer.toByteArray()
        backend.files["/vendor/etc/dolby/dax-default.xml"] = "<dolby/>".toByteArray()
        backend.enabledPackages += "com.legacy.stale.eq"

        // Simulate stale artifacts left over from an older NLSound app version
        val modDir = RootPaths.COMPANION_DIR
        val dolbyOverlay = "$modDir/extra_partitions/vendor/etc/dolby/dax-default.xml"
        backend.files[RootPaths.DOLBY_TARGET_PATH_FILE] = "/vendor/etc/dolby/dax-default.xml".toByteArray()
        backend.files[RootPaths.DOLBY_PAYLOAD_FILE] = "<dolby patched='1'/>".toByteArray()
        backend.files[dolbyOverlay] = "<dolby patched='1'/>".toByteArray()
        backend.files["$modDir/extra_partitions/vendor/etc/stale_old.xml"] = "<stale/>".toByteArray()
        backend.files["$modDir/system/etc/audio_effects.xml"] = "<legacy_overlayfs/>".toByteArray()
        backend.props["persist.vendor.audio.stale_old"] = "true"

        val baselineStore = BaselineStore()
        val meta = baselineStore.loadMeta(backend)
        meta.originalProps["persist.vendor.audio.stale_old"] = null
        meta.originallyEnabledPackages += "com.legacy.stale.eq"
        meta.disabledByUsPackages += "com.legacy.stale.eq"
        backend.enabledPackages -= "com.legacy.stale.eq"
        baselineStore.saveMeta(backend, meta)

        val hw = DeviceHardwareProfile(
            deviceCodename = "test_clean_reapply",
            inventory = AudioFileInventory(
                mixerPaths = listOf("/vendor/etc/mixer_paths.xml"),
            ),
            capabilities = AudioCapabilities(
                hasRxVolumeControl = true,
                stockRxVolume = 84,
                rxVolumeMin = 60,
                rxVolumeMax = 120,
                rxSafeCap = 100,
            ),
        )

        val companion = UnifiedCompanionModuleManager()
        val planner = PatchPlanner()
        val executor = TransactionExecutor(
            auditRecorder = null,
            baselineStore = baselineStore,
            companionManager = companion,
        )

        val activeCfg = TweakConfig(mediaVolumeGain = 94)
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = activeCfg,
            baselineMeta = baselineStore.loadMeta(backend),
            expertMode = true,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
        ).copy(requiresReboot = true)

        val res = executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.CLEAN_REAPPLY,
            summary = "Clean reapply",
            hotRestartAudio = false,
            cleanRebuild = true,
        )
        assertTrue(res.success)
        assertEquals(TransactionTrigger.CLEAN_REAPPLY, res.transaction?.trigger)

        // Freshly rebuilt tweak is deployed from pristine stock
        val rebuiltMixer = backend.readText("$modDir/extra_partitions/vendor/etc/mixer_paths.xml")!!
        assertTrue(rebuiltMixer.contains("""name="RX_RX0 Digital Volume" value="94""""))

        // Stale overlays (both extra_partitions and legacy /system), stale prop, and stale disabled package are cleaned up
        assertFalse(backend.exists("$modDir/extra_partitions/vendor/etc/stale_old.xml"))
        assertFalse(backend.exists("$modDir/system/etc/audio_effects.xml"))
        assertNull(backend.props["persist.vendor.audio.stale_old"])
        assertTrue("com.legacy.stale.eq" in backend.enabledPackages)

        // Dolby Atmos overlay is preserved untouched
        assertTrue(backend.exists(dolbyOverlay))
        assertEquals("<dolby patched='1'/>", backend.readText(dolbyOverlay))
    }

    @Test
    fun githubAcdbFetcherDiscoversViaRateLimitFreeHeadProbeAndReportsNetworkErrors() = runTest {
        // 1. Direct HEAD probe finds ishtar.zip even when GitHub REST API returns HTTP 403 rate-limit
        val rateLimitedFetcher = GitHubAcdbFetcher(
            headProbe = { name -> if (name == "ishtar.zip") HttpProbeResponse.Found else HttpProbeResponse.NotFound },
            listingFetcher = { ListingFetchResponse.Error(httpCode = 403, detail = "HTTP 403") },
        )
        assertEquals(
            AcdbDiscoveryResult.Found("ishtar.zip"),
            rateLimitedFetcher.discoverRemoteArchive(listOf("ishtar")),
        )
        // Regional suffix stripped (ishtar_global -> ishtar.zip)
        assertEquals(
            AcdbDiscoveryResult.Found("ishtar.zip"),
            rateLimitedFetcher.discoverRemoteArchive(listOf("ishtar_global")),
        )

        // 2. Mixed-case & alias discovery (Nothing Pong.zip, Realme RE5C82L1.zip via vendor alias)
        val mixedCaseFetcher = GitHubAcdbFetcher(
            headProbe = { name ->
                if (name == "Pong.zip" || name == "RE5C82L1.zip") HttpProbeResponse.Found else HttpProbeResponse.NotFound
            },
            listingFetcher = { ListingFetchResponse.Error(httpCode = 403, detail = "HTTP 403") },
        )
        assertEquals(
            AcdbDiscoveryResult.Found("Pong.zip"),
            mixedCaseFetcher.discoverRemoteArchive(listOf("pong")),
        )
        assertEquals(
            AcdbDiscoveryResult.Found("RE5C82L1.zip"),
            mixedCaseFetcher.discoverRemoteArchive(listOf("RMX3800", "re5c82l1")),
        )

        // 3. Transport failure returns NetworkError instead of falsely claiming NotFound
        val offlineFetcher = GitHubAcdbFetcher(
            headProbe = { HttpProbeResponse.Error(detail = "Unable to resolve host", isTransportFailure = true) },
            listingFetcher = { ListingFetchResponse.Error(detail = "Unable to resolve host") },
        )
        val offlineRes = offlineFetcher.discoverRemoteArchive(listOf("ishtar"))
        assertTrue(offlineRes is AcdbDiscoveryResult.NetworkError)

        // 4. Genuine 404 on CDN + API 403 returns NotFound cleanly
        val notFoundFetcher = GitHubAcdbFetcher(
            headProbe = { HttpProbeResponse.NotFound },
            listingFetcher = { ListingFetchResponse.Error(httpCode = 403, detail = "HTTP 403") },
        )
        assertEquals(AcdbDiscoveryResult.NotFound, notFoundFetcher.discoverRemoteArchive(listOf("tokay")))

        // 5. Fallback to API listing matches fuzzy stem when direct HEAD returns 404
        val fuzzyFetcher = GitHubAcdbFetcher(
            headProbe = { HttpProbeResponse.NotFound },
            listingFetcher = { ListingFetchResponse.Success(listOf("marble_pro.zip", "ishtar.zip")) },
        )
        assertEquals(
            AcdbDiscoveryResult.Found("marble_pro.zip"),
            fuzzyFetcher.discoverRemoteArchive(listOf("marble")),
        )
    }

    @Test
    fun directBypassOwnerExcludesSystemHalDaemonsAndKeepsUserApps() {
        // System / vendor HAL daemons must never be flagged as Direct ALSA Bypass
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("vendor.qti.hardware.agm@1.0-service", uid = 1041))
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("vendor.qti.hardware.agm@1.0-service", uid = null))
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("/system/bin/audioserver", uid = 1041))
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("media.hwcodec", uid = 1046))
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("oplus.audio.daemon", uid = 2900))
        assertFalse(PureKotlinRootOps.isDirectBypassOwner("", uid = 10285))

        // User apps forked from Zygote (/system/bin/app_process64) with appId >= 10000 ARE bypass owners
        assertTrue(
            PureKotlinRootOps.isDirectBypassOwner(
                cmdline = "com.extreamsd.usbaudioplayerpro",
                uid = 10285,
                exePath = "/system/bin/app_process64",
            ),
        )
        assertTrue(
            PureKotlinRootOps.isDirectBypassOwner(
                cmdline = "com.hiby.music",
                uid = 1010190,
                exePath = "/system/bin/app_process64",
            ),
        )
    }

    @Test
    fun substreamStatusActiveAndProcUidParsing() {
        assertTrue(PureKotlinRootOps.isSubstreamStatusActive("state: RUNNING\nowner_pid: 1965"))
        assertTrue(PureKotlinRootOps.isSubstreamStatusActive("state: DRAINING\nowner_pid: 1965"))
        assertTrue(PureKotlinRootOps.isSubstreamStatusActive("owner_pid: 1965"))
        assertFalse(PureKotlinRootOps.isSubstreamStatusActive("closed"))
        assertFalse(PureKotlinRootOps.isSubstreamStatusActive("state: PREPARED\nowner_pid: 1965"))
        assertFalse(PureKotlinRootOps.isSubstreamStatusActive("state: SUSPENDED\nowner_pid: 1965"))
        assertFalse(PureKotlinRootOps.isSubstreamStatusActive("state: PAUSED\nowner_pid: 1965"))
        assertFalse(PureKotlinRootOps.isSubstreamStatusActive("state: SETUP\nowner_pid: 1965"))

        val procStatus = "Name:\tandroid.hardwar\nUid:\t1041\t1041\t1041\t1041\nGid:\t1005\t1005\t1005\t1005\n"
        assertEquals(1041, PureKotlinRootOps.parseUidFromProcStatus(procStatus))
        assertNull(PureKotlinRootOps.parseUidFromProcStatus("Name:\tfoo\n"))
    }

    @Test
    fun parseUsbPlaybackStreamSelectsActiveAltsetAndIgnoresCaptureOnly() {
        val multiAltsetDump = """
            MOONDROP Dawn Pro at usb-xhci-hcd.1.auto-1, high speed : USB Audio

            Playback:
              Status: Running
                Interface = 1
                Altset = 2
                Packet Size = 54
                Momentary freq = 48000 Hz (0x6.0000)
              Interface 1
                Altset 1
                Format: S16_LE
                Channels: 2
                Rates: 44100, 48000, 96000
              Interface 1
                Altset 2
                Format: S24_3LE
                Channels: 2
                Rates: 44100, 48000, 96000, 192000
              Interface 1
                Altset 3
                Format: S32_LE
                Channels: 2
                Rates: 44100, 48000, 96000, 192000, 384000
        """.trimIndent()
        val parsed = PureKotlinRootOps.parseUsbPlaybackStream(multiAltsetDump)
        assertNotNull(parsed)
        assertEquals("S24_3LE", parsed!!.format)
        assertEquals("48000", parsed.rateHz)
        assertEquals("2", parsed.channels)

        val captureOnlyDump = """
            Playback:
              Status: Stop
              Interface 1
                Altset 1
                Format: S16_LE
                Channels: 2

            Capture:
              Status: Running
                Interface = 2
                Altset = 1
              Interface 2
                Altset 1
                Format: S16_LE
                Channels: 1
                Rates: 48000
        """.trimIndent()
        assertNull(PureKotlinRootOps.parseUsbPlaybackStream(captureOnlyDump))

        val nestedAltsetsDump = """
            Playback:
              Status: Running
                Interface = 1
                Altset = 3
              Interface 1
                Altset 1
                Format: S16_LE
                Channels: 2
                Rates: 44100, 48000
                Altset 3
                Format: S32_LE
                Channels: 2
                Rates: 96000, 192000
        """.trimIndent()
        val nested = PureKotlinRootOps.parseUsbPlaybackStream(nestedAltsetsDump)
        assertNotNull(nested)
        assertEquals("S32_LE", nested!!.format)
        assertEquals("96000", nested.rateHz)
        assertEquals("2", nested.channels)
    }

    @Test
    fun ensureAlsaBaselineIsWriteOnceAndSurvivesReboots() = runTest {
        val backend = FakeRootBackend()
        val store = BaselineStore()

        // First edit captures factory stock "0" before user sets "1"
        val first = store.ensureAlsaBaseline(backend, "TAS25XX_ALGO_BYPASS", "FALSE")
        assertEquals("FALSE", first)

        // Subsequent edits or post-reboot scans with live value "TRUE" must NEVER overwrite stock
        val afterReboot = store.ensureAlsaBaseline(backend, "TAS25XX_ALGO_BYPASS", "TRUE")
        assertEquals("FALSE", afterReboot)

        val reloaded = store.loadMeta(backend)
        assertEquals("FALSE", reloaded.originalAlsa["TAS25XX_ALGO_BYPASS"])
    }
}
