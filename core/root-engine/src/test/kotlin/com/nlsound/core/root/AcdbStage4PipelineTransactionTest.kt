package com.nlsound.core.root

import com.nlsound.core.audio.AcdbModeOption
import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.FilePatchAction
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.acdb.AcdbKeyCatalog
import com.nlsound.core.audio.acdb.AcdbParseResult
import com.nlsound.core.audio.acdb.AcdbContainerParser
import com.nlsound.core.audio.acdb.AcdbTractCategory
import com.nlsound.core.audio.acdb.AcdbVerificationReport
import com.nlsound.core.audio.acdb.ParsedAcdbContainer
import com.nlsound.core.audio.acdb.codec.ModuleEnableCodec
import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation
import com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperationEntry
import com.nlsound.core.audio.acdb.recipe.AcdbTargetSelector
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private class Stage4FakeRootBackend(
    var rejectAcdbPreFlight: Boolean = false,
) : RootBackend {
    override val tinymixPath: String = "/system/bin/tinymix"
    override val overridifyScannerPath: String = "/nonexistent/liboverridify_scan.so"

    val files = LinkedHashMap<String, ByteArray>()
    val trueOemPartitionFiles = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()
    val props = LinkedHashMap<String, String>()
    var verifyCallCount = 0

    override suspend fun detectRootStatus(): RootStatus =
        RootStatus(isRootGranted = true, managerType = RootManagerType.KERNELSU)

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
    override suspend fun disableConflictingModule(moduleId: String): Boolean = true
    override suspend fun exists(path: String): Boolean = files.containsKey(path) || dirs.contains(path)
    override suspend fun isDirectory(path: String): Boolean =
        path in dirs || files.keys.any { it.startsWith("$path/") }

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

    override suspend fun listDir(path: String): List<String> {
        val prefix = "${path.trimEnd('/')}/"
        return files.keys
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix).substringBefore('/') }
            .distinct()
    }

    override suspend fun readTrueOemStockBytes(systemPath: String): ByteArray? =
        trueOemPartitionFiles[systemPath]?.copyOf()

    override suspend fun verifyAcdbBytes(
        acdbBytes: ByteArray,
        structuralOnly: Boolean,
        requireVendorLib: Boolean,
    ): AcdbVerificationReport {
        verifyCallCount++
        if (rejectAcdbPreFlight) {
            return AcdbVerificationReport(
                ok = false,
                generation = "AUDIO_REACH",
                structuralOk = true,
                vendorLibAvailable = true,
                vendorLibVerified = false,
                acdbInitRc = -3,
                error = "Simulated libar-acdb.so acdb_init rejection (-3)",
            )
        }
        return super.verifyAcdbBytes(acdbBytes, structuralOnly, requireVendorLib)
    }

    override suspend fun scanHardwareProfile(
        remoteAcdbArchiveName: String?,
        allowColdPropScan: Boolean,
    ): DeviceHardwareProfile = DeviceHardwareProfile()

    override suspend fun collectDiagnostics(
        expectedRules: List<TinymixRule>,
        activeConfig: TweakConfig,
    ): DiagnosticsSnapshot = DiagnosticsSnapshot()

    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> = emptyList()
    override suspend fun readActiveStreams(): List<ActiveAudioStream> = emptyList()
    override suspend fun readBluetoothStatus(): BluetoothAudioStatus = BluetoothAudioStatus()
    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean = true
    override suspend fun rebuildUnifiedPostFsData(): Boolean = true

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> = Result.success(DolbyDeviceEnvironment())
    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> = Result.failure(UnsupportedOperationException())
    override suspend fun applyDolbyLivePacket(packet: ByteArray): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbyBypass(bypass: Boolean): Result<LiveApplyResult> = Result.success(LiveApplyResult(true, 0, "ok"))
    override suspend fun setDolbySystemProfile(profileId: Int, profileName: String): Result<String> = Result.success("ok")
    override suspend fun readDolbyLiveState(): Result<LiveSqliteState> = Result.success(LiveSqliteState())
    override suspend fun commitDolbySystemlessXml(targetXmlPath: String, patchedXml: String, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
    override suspend fun clearDolbyOverlayOnly(): Result<String> = Result.success("cleared")
    override suspend fun captureDolbyTeeVerification(): Result<TeeVerificationResult> = Result.success(TeeVerificationResult(true, emptyList(), emptyMap()))
    override suspend fun scanDolbyProperties(): Result<List<DolbySystemProperty>> = Result.success(emptyList())
    override suspend fun setDolbyProperty(key: String, value: String, persistToModule: Boolean, appVersionName: String, appVersionCode: Int): Result<String> = Result.success("ok")
}

class AcdbStage4PipelineTransactionTest {

    @Test
    fun `transactional ACDB pipeline self-heals zeroed foreign bind-mount via OEM peek, enforces pre-flight verify, deploys, exports JSON, and rolls back`() = runTest {
        val backend = Stage4FakeRootBackend()
        val baselineStore = BaselineStore()
        val planner = PatchPlanner()
        val companion = UnifiedCompanionModuleManager()
        val recordedTransactions = mutableListOf<com.nlsound.core.audio.AuditTransactionDetail>()
        val executor = TransactionExecutor(
            auditRecorder = { tx ->
                recordedTransactions += tx
                recordedTransactions.size.toLong()
            },
            baselineStore = baselineStore,
            companionManager = companion,
        )
        val rollback = RollbackCoordinator(
            auditRecorder = { tx ->
                recordedTransactions += tx
                recordedTransactions.size.toLong()
            },
            planner = planner,
            executor = executor,
            baselineStore = baselineStore,
            companionManager = companion,
        )

        val sysAcdbPath = "/vendor/etc/acdbdata/MTP/MTP_Speaker_cal.acdb"
        val cleanOemAcdb = buildMinimalLegacySpeakerAcdb(mbdrcEnable = true)

        // Simulate a foreign legacy zeroed-ACDB Magisk module currently hiding the live path with 0 bytes,
        // while the true RO partition holds the valid `QCMSNDDB` binary!
        backend.files[sysAcdbPath] = ByteArray(0)
        backend.trueOemPartitionFiles[sysAcdbPath] = cleanOemAcdb

        val hw = DeviceHardwareProfile(
            deviceCodename = "lavender",
            inventory = AudioFileInventory(acdbFiles = listOf(sysAcdbPath)),
            capabilities = AudioCapabilities(),
        )

        val recipe = AcdbPatchRecipe(
            name = "Disable Speaker MBDRC Flag",
            operations = listOf(
                AcdbRecipeOperationEntry(
                    id = "disable_legacy_mbdrc",
                    target = AcdbTargetSelector(tractCategories = setOf(AcdbTractCategory.SPEAKER)),
                    operation = AcdbRecipeOperation.ModuleEnableOverride(enabled = false),
                ),
            ),
        )
        val targetConfig = TweakConfig(
            acdbMode = AcdbModeOption.DECLARATIVE_RECIPE,
            acdbRecipe = recipe,
        )

        val meta = baselineStore.loadMeta(backend)
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = targetConfig,
            baselineMeta = meta,
            stockReader = { p -> baselineStore.readPristineOriginalBytes(backend, p, captureIfMissing = false) },
        )
        assertEquals(1, plan.fileChanges.size)
        assertEquals(FilePatchAction.DECLARATIVE_ACDB, plan.fileChanges.single().action)

        // 1. Simulate pre-flight rejection (e.g. libar-acdb.so ioctl failure): must abort BEFORE staging anything!
        backend.rejectAcdbPreFlight = true
        val rejected = executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.MANUAL,
            summary = "Should abort on pre-flight verify failure",
        )
        assertFalse(rejected.success)
        assertTrue(rejected.errorMessage.orEmpty().startsWith("ACDB_VERIFY_FAILED"))
        val stagedOverlayPath = "${RootPaths.COMPANION_DIR}/extra_partitions$sysAcdbPath"
        assertFalse("Rejected ACDB binary must NEVER be written to module staging", backend.exists(stagedOverlayPath))

        // Even though deploy aborted, pristine OEM stock was safely captured from RO partition (NOT the 0-byte foreign mount!)
        val capturedOriginal = baselineStore.readPristineOriginalBytes(backend, sysAcdbPath, captureIfMissing = false)
        assertArrayEquals(cleanOemAcdb, capturedOriginal)

        // 2. Re-enable pre-flight verifier -> transaction succeeds and stages verified CoW `.acdb`
        backend.rejectAcdbPreFlight = false
        val applied = executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.MANUAL,
            summary = "Apply declarative ACDB recipe",
        )
        assertTrue("Expected transaction success, got ${applied.errorMessage}", applied.success)
        assertEquals(2, backend.verifyCallCount)
        assertTrue(backend.exists(stagedOverlayPath))

        val stagedBytes = backend.readBytes(stagedOverlayPath)!!
        val parsedStaged = ((AcdbContainerParser.parse(stagedBytes, sysAcdbPath) as AcdbParseResult.Success)
            .container as ParsedAcdbContainer.LegacyQcmsnddb).db
        val enableRec = parsedStaged.parameters.single { it.paramId == AcdbKeyCatalog.LEGACY_PID_MBDRC_ENABLE }
        assertFalse(ModuleEnableCodec.decode(parsedStaged.readPayload(enableRec)))

        // Persisted active_config.json preserves full declarative recipe
        val reloadedActive = executor.loadActiveConfig(backend)
        assertEquals(AcdbModeOption.DECLARATIVE_RECIPE, reloadedActive.acdbMode)
        assertEquals(recipe, reloadedActive.acdbRecipe)

        // 3. Export & re-import recipe JSON via AcdbRecipeStore (no binary bloat)
        val store = AcdbRecipeStore()
        assertTrue(store.saveNamedRecipe(backend, "Speaker Clean", recipe))
        assertEquals(1, store.listSavedRecipes(backend).size)
        val exportedPath = store.exportRecipeToPublicStorage(backend, recipe, "speaker_clean").getOrThrow()
        val exportedBytes = backend.readBytes(exportedPath)!!
        assertTrue("Exported recipe JSON must be tiny (< 2 KB), got ${exportedBytes.size} B", exportedBytes.size < 2048)
        val imported = store.importRecipeFromFile(backend, exportedPath).getOrThrow()
        assertEquals(recipe, imported)

        // 4. Full stock restore unmounts/removes overlay and resets active config to STOCK
        val restored = rollback.fullStockRestore(backend, hw)
        assertTrue(restored.success)
        assertFalse(backend.exists(stagedOverlayPath))
        assertEquals(AcdbModeOption.STOCK, executor.loadActiveConfig(backend).acdbMode)
    }

    private fun buildMinimalLegacySpeakerAcdb(mbdrcEnable: Boolean): ByteArray {
        fun chunk8(tag8: String, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag8.toByteArray(Charsets.US_ASCII))
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.size).array())
            out.write(payload)
            return out.toByteArray()
        }

        val mod17 = "2026-12-26 22:55Z".toByteArray(Charsets.US_ASCII)
        // Device 15 = SND_DEVICE_OUT_SPEAKER
        val acgiLut = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1)
            .putInt(15).putInt(48000).putInt(0x11130).putInt(0).putInt(0)
            .array()
        val acgiCdft = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0x00010C06).putInt(0x00010C07).array()
        val acgiCdot = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(1).putInt(0).array()
        val dataPool = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(4)
            .putInt(if (mbdrcEnable) 1 else 0)
            .array()

        val chunks = ByteArrayOutputStream()
        chunks.write(chunk8("MODIFIED", mod17))
        chunks.write(chunk8("ACGILUT0", acgiLut))
        chunks.write(chunk8("ACGICDFT", acgiCdft))
        chunks.write(chunk8("ACGICDOT", acgiCdot))
        chunks.write(chunk8("DATAPOOL", dataPool))
        val chunksBytes = chunks.toByteArray()

        return ByteBuffer.allocate(32 + chunksBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("QCMSNDDB".toByteArray(Charsets.US_ASCII))
            .putLong(0L)
            .put("AVDB".toByteArray(Charsets.US_ASCII))
            .putInt(0)
            .putInt(chunksBytes.size)
            .putInt(chunksBytes.size)
            .put(chunksBytes)
            .array()
    }
}
