package com.nlsound.core.root

import com.nlsound.core.audio.ActiveAudioStream
import com.nlsound.core.audio.AlsaControlInfo
import com.nlsound.core.audio.AudioCapabilities
import com.nlsound.core.audio.AudioFileInventory
import com.nlsound.core.audio.AudioPatchFunctions
import com.nlsound.core.audio.BaselineSnapshotMeta
import com.nlsound.core.audio.BluetoothAudioStatus
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DiagnosticsSnapshot
import com.nlsound.core.audio.MountEnvironment
import com.nlsound.core.audio.MountStrategy
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.TinymixRule
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.sha256Hex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class MountStrategyFakeBackend(
    private val env: MountEnvironment,
) : RootBackend {
    override val tinymixPath: String = "/system/bin/tinymix"
    override val overridifyScannerPath: String = "/nonexistent/liboverridify_scan.so"

    val files = LinkedHashMap<String, ByteArray>()
    val dirs = LinkedHashSet<String>()
    val commands = mutableListOf<String>()

    override suspend fun detectRootStatus(): RootStatus = RootStatus(
        isRootGranted = true,
        managerType = if (env.rootType.contains("Magisk", ignoreCase = true)) {
            RootManagerType.MAGISK
        } else {
            RootManagerType.KERNELSU
        },
        mountEnv = env,
    )

    override suspend fun detectMountEnvironment(): MountEnvironment = env

    override suspend fun exec(command: String): ShellExecResult {
        commands += command
        return ShellExecResult(0, emptyList(), emptyList())
    }

    override suspend fun execLines(commands: List<String>): ShellExecResult {
        this.commands += commands
        return ShellExecResult(0, emptyList(), emptyList())
    }

    override suspend fun getProp(key: String): String = ""
    override suspend fun setPersistProp(key: String, value: String): Boolean = true
    override suspend fun deleteProp(key: String): Boolean = true
    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String) {}
    override suspend fun disableConflictingModule(moduleId: String): Boolean = true
    override suspend fun exists(path: String): Boolean = files.containsKey(path) || dirs.contains(path)
    override suspend fun isDirectory(path: String): Boolean = dirs.contains(path)
    override suspend fun mkdirs(path: String): Boolean {
        dirs += path
        return true
    }

    override suspend fun readBytes(path: String): ByteArray? = files[path]
    override suspend fun writeBytes(path: String, bytes: ByteArray, mode: String): Boolean {
        files[path] = bytes
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) dirs += parent
        return true
    }

    override suspend fun deleteRecursive(path: String): Boolean {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
        dirs.removeAll { it == path || it.startsWith("$path/") }
        return true
    }

    override suspend fun listDir(path: String): List<String> = emptyList()
    override suspend fun scanHardwareProfile(remoteAcdbArchiveName: String?, allowColdPropScan: Boolean): DeviceHardwareProfile = DeviceHardwareProfile()
    override suspend fun collectDiagnostics(expectedRules: List<TinymixRule>, activeConfig: TweakConfig): DiagnosticsSnapshot = DiagnosticsSnapshot()
    override suspend fun readLiveAlsaControls(): List<AlsaControlInfo> = emptyList()
    override suspend fun readActiveStreams(): List<ActiveAudioStream> = emptyList()
    override suspend fun readBluetoothStatus(): BluetoothAudioStatus = BluetoothAudioStatus()
    override suspend fun saveSystemPropsAndRebuildMerged(systemProps: Map<String, String>): Boolean = true
    override suspend fun rebuildUnifiedPostFsData(): Boolean = true
    override suspend fun collectIntegrityProbe(
        targetPaths: List<String>,
        managedPropKeys: List<String>,
        checkOemStock: Boolean,
    ): IntegrityProbeSnapshot = IntegrityProbeSnapshot()

    override suspend fun probeDolbyEnvironment(): Result<DolbyDeviceEnvironment> = Result.success(DolbyDeviceEnvironment())
    override suspend fun loadDolbyXmlLayers(activeXmlPath: String): Result<XmlLayersResult> = Result.success(XmlLayersResult("", null))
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

class MountStrategyFallbackTest {

    // --- 1. Detection of all 4 tiers ---

    @Test
    fun `detects tier 1 NOMOUNT_VFS when active nomount module and authentic nm CLI are present`() {
        val env = MountEnvironmentDetector.parseProbeOutput(
            managerType = RootManagerType.KERNELSU,
            managerVersion = "v1.0.5-next",
            probeLines = listOf(
                "METAMODULE_LINK|meta-overlayfs|Meta OverlayFS|/data/adb/modules/meta-overlayfs",
                "NOMOUNT_MOD|nomount|NoMount|/data/adb/modules/nomount",
                "NM_BIN|/data/adb/modules/nomount/bin/nm|1",
                "SYS_SYMLINK|vendor",
                "SYS_SYMLINK|product",
                "SYS_SYMLINK|system_ext",
            ),
        )
        assertEquals(MountStrategy.NOMOUNT_VFS, env.strategy)
        assertEquals("KernelSU Next", env.rootType)
        assertEquals("/data/adb/modules/nomount/bin/nm", env.nmBinaryPath)
        assertTrue(env.nmUsesRuleSubcommand)
        assertTrue(env.supportsHotApplyXml)
        assertTrue(env.usesZeroBindMounts)
        assertEquals(setOf("vendor", "product", "system_ext"), env.systemSymlinkedPartitions)
    }

    @Test
    fun `detects tier 2 METAMODULE on Kitsune Magisk with mountify metamodule=true and no symlink`() {
        val env = MountEnvironmentDetector.parseProbeOutput(
            managerType = RootManagerType.MAGISK,
            managerVersion = "46f5f839-kitsune:MAGISK:R",
            probeLines = listOf(
                "METAMODULE_PROP|mountify|mountify|/data/adb/modules/mountify",
                "SYS_SYMLINK|product",
                "SYS_SYMLINK|system_ext",
                "SYS_SYMLINK|vendor",
                "VENDOR_ODM_SYMLINK|1",
            ),
        )
        assertEquals(MountStrategy.METAMODULE, env.strategy)
        assertEquals("Kitsune Magisk", env.rootType)
        assertTrue(env.isKitsuneMagisk)
        assertEquals("mountify", env.metamoduleId)
        assertEquals("mountify", env.metamoduleName)
        assertFalse(env.supportsHotApplyXml)
        assertTrue(env.usesZeroBindMounts)
        assertTrue(env.vendorOdmSymlink)
    }

    @Test
    fun `detects tier 3 MAGISK_NATIVE on Kitsune Magisk when mountify is disabled`() {
        val env = MountEnvironmentDetector.parseProbeOutput(
            managerType = RootManagerType.MAGISK,
            managerVersion = "46f5f839-kitsune:MAGISK:R",
            probeLines = listOf(
                "SYS_SYMLINK|product",
                "SYS_SYMLINK|system_ext",
                "SYS_SYMLINK|vendor",
                "VENDOR_ODM_SYMLINK|1",
            ),
        )
        assertEquals(MountStrategy.MAGISK_NATIVE, env.strategy)
        assertEquals("Kitsune Magisk", env.rootType)
        assertTrue(env.isKitsuneMagisk)
        assertNull(env.metamoduleId)
        assertFalse(env.supportsHotApplyXml)
        assertFalse(env.usesZeroBindMounts)
    }

    @Test
    fun `detects tier 4 BIND_FALLBACK on KernelSU without metamodule and captures ksu_susfs`() {
        val env = MountEnvironmentDetector.parseProbeOutput(
            managerType = RootManagerType.KERNELSU,
            managerVersion = "12100-sukisu",
            probeLines = listOf(
                "SUSFS_BIN|/data/adb/ksu/bin/ksu_susfs",
                "SYS_SYMLINK|vendor",
            ),
        )
        assertEquals(MountStrategy.BIND_FALLBACK, env.strategy)
        assertEquals("SukiSU", env.rootType)
        assertEquals("/data/adb/ksu/bin/ksu_susfs", env.susfsBinaryPath)
        assertFalse(env.supportsHotApplyXml)
        assertTrue(env.allowsLiveBindMount)
    }

    // --- 2. normalizeOverlayPath across all 4 strategies ---

    @Test
    fun `normalizeOverlayPath routes partitions cleanly for every strategy`() {
        val noMountEnv = MountEnvironment(
            strategy = MountStrategy.NOMOUNT_VFS,
            nmBinaryPath = "/data/adb/modules/nomount/bin/nm",
            supportsHotApplyXml = true,
            systemSymlinkedPartitions = setOf("vendor", "product", "system_ext"),
        )
        assertEquals("/system/vendor/etc/audio_policy.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/audio_policy.xml", noMountEnv))
        assertEquals("/system/my_product/etc/audio_policy.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/my_product/etc/audio_policy.xml", noMountEnv))
        assertEquals("/system/etc/audio_effects.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/system/etc/audio_effects.xml", noMountEnv))

        val metaEnv = MountEnvironment(
            strategy = MountStrategy.METAMODULE,
            metamoduleId = "mountify",
            systemSymlinkedPartitions = setOf("vendor", "product", "system_ext"),
            vendorOdmSymlink = true,
        )
        assertEquals("/system/etc/audio_effects.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/system/etc/audio_effects.xml", metaEnv))
        assertEquals("/system/vendor/etc/mixer_paths.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/mixer_paths.xml", metaEnv))
        assertEquals("/system/odm/etc/audio_policy.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/odm/etc/audio_policy.xml", metaEnv))
        assertEquals("/system/my_product/etc/audio_policy.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/my_product/etc/audio_policy.xml", metaEnv))

        val magiskOppoEnv = MountEnvironment(
            strategy = MountStrategy.MAGISK_NATIVE,
            isKitsuneMagisk = true,
            systemSymlinkedPartitions = setOf("vendor", "product", "system_ext"),
            vendorOdmSymlink = true,
        )
        assertEquals("/system/etc/audio_effects.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/system/etc/audio_effects.xml", magiskOppoEnv))
        assertEquals("/system/vendor/etc/mixer_paths.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/mixer_paths.xml", magiskOppoEnv))
        assertEquals("/system/vendor/odm/etc/mixer.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/odm/etc/mixer.xml", magiskOppoEnv))
        assertEquals("/extra_partitions/my_product/etc/audio_policy.xml" to true, AudioPatchFunctions.normalizeOverlayPath("/my_product/etc/audio_policy.xml", magiskOppoEnv))

        val bindEnv = MountEnvironment(strategy = MountStrategy.BIND_FALLBACK)
        assertEquals("/extra_partitions/vendor/etc/mixer_paths.xml" to true, AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/mixer_paths.xml", bindEnv))
        assertEquals("/extra_partitions/my_product/etc/audio_policy.xml" to true, AudioPatchFunctions.normalizeOverlayPath("/my_product/etc/audio_policy.xml", bindEnv))
    }

    // --- 3. post-fs-data.sh & service.sh zero bind-mount guarantees ---

    @Test
    fun `post-fs-data has zero bind mounts on NOMOUNT_VFS and METAMODULE, and adds susfs on BIND_FALLBACK`() {
        val noMountScript = PureKotlinRootOps.buildUnifiedPostFsDataScript(
            MountEnvironment(
                strategy = MountStrategy.NOMOUNT_VFS,
                nmBinaryPath = "/data/adb/modules/nomount/bin/nm",
                nmUsesRuleSubcommand = true,
                supportsHotApplyXml = true,
            ),
        )
        assertFalse("NOMOUNT_VFS must not use mount -o bind", noMountScript.contains("mount -o bind"))
        assertFalse("NOMOUNT_VFS must not use mount --bind", noMountScript.contains("mount --bind"))
        assertTrue(noMountScript.contains("rule add"))
        assertTrue(noMountScript.contains("MODDIR/system"))
        assertFalse("vfs_payload must not be used anymore", noMountScript.contains("vfs_payload"))

        val metaScript = PureKotlinRootOps.buildUnifiedPostFsDataScript(
            MountEnvironment(
                strategy = MountStrategy.METAMODULE,
                metamoduleId = "mountify",
                metamoduleName = "mountify",
            ),
        )
        assertFalse("METAMODULE must not use mount -o bind", metaScript.contains("mount -o bind"))
        assertFalse("METAMODULE must not use mount --bind", metaScript.contains("mount --bind"))
        assertTrue(metaScript.contains("Tier 2: Metamodule (mountify)"))

        val bindScript = PureKotlinRootOps.buildUnifiedPostFsDataScript(
            MountEnvironment(
                strategy = MountStrategy.BIND_FALLBACK,
                susfsBinaryPath = "/data/adb/ksu/bin/ksu_susfs",
            ),
        )
        assertTrue(bindScript.contains("mount -o bind"))
        assertTrue(bindScript.contains("add_try_umount"))
    }

    // --- 4. Deploy, skip_mount, PatchPlanner requiresReboot, and IntegrityGuard ---

    @Test
    fun `deploy on NOMOUNT_VFS writes skip_mount, uses nm rule add, and IntegrityGuard accepts skip_mount`() = runTest {
        val noMountEnv = MountEnvironment(
            strategy = MountStrategy.NOMOUNT_VFS,
            rootType = "KernelSU Next",
            metamoduleId = "nomount",
            metamoduleName = "NoMount",
            nmBinaryPath = "/data/adb/modules/nomount/bin/nm",
            nmUsesRuleSubcommand = true,
            supportsHotApplyXml = true,
        )
        val stockXml = """
            <audioPolicyConfiguration version="1.0">
              <modules><module name="usb">
                <devicePorts><devicePort tagName="USB Headset In" type="AUDIO_DEVICE_IN_USB_HEADSET" role="source"/></devicePorts>
              </module></modules>
            </audioPolicyConfiguration>
        """.trimIndent()
        val targetPath = "/vendor/etc/usb_audio_policy_configuration.xml"
        val hw = DeviceHardwareProfile(
            inventory = AudioFileInventory(audioPolicies = listOf(targetPath)),
            capabilities = AudioCapabilities(),
        )
        val backend = MountStrategyFakeBackend(noMountEnv).apply {
            files[targetPath] = stockXml.toByteArray()
            files[RootPaths.PROC_BOOT_ID_PATH] = "boot-1".toByteArray()
        }

        val plan = PatchPlanner().buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = TweakConfig(usbDacMicFix = true),
            baselineMeta = BaselineSnapshotMeta(),
            stockReader = { p -> backend.readBytes(p) },
            mountEnv = noMountEnv,
        )
        // XML-only edit on NoMount VFS does NOT require reboot!
        assertFalse("XML changes on NOMOUNT_VFS should not require reboot", plan.requiresReboot)
        assertTrue(plan.fileChanges.single().overlayPath.startsWith("/system/"))

        val execRes = TransactionExecutor().execute(
            backend = backend,
            plan = plan,
            trigger = com.nlsound.core.audio.TransactionTrigger.MANUAL,
            summary = "test nomount",
            hotRestartAudio = true,
        )
        assertTrue(execRes.success)
        assertTrue(backend.exists("${RootPaths.COMPANION_DIR}/skip_mount"))
        assertTrue(backend.exists("${RootPaths.COMPANION_DIR}/skip_mountify"))
        assertTrue(backend.exists(RootPaths.MOUNT_MODE_CONF_FILE))
        assertTrue(backend.commands.any { it.contains("rule add") && it.contains(targetPath) })
        assertFalse("NOMOUNT_VFS must never invoke mount -o bind", backend.commands.any { it.contains("mount -o bind") })

        // Verify IntegrityGuard treats skip_mount as healthy on NOMOUNT_VFS
        val patchedBytes = plan.targetState.files.getValue(targetPath).patchedBytes
        backend.files[targetPath] = patchedBytes
        val report = IntegrityGuardEngine().verify(
            backend = backend,
            activeConfig = TweakConfig(usbDacMicFix = true),
            probe = IntegrityProbeSnapshot(
                currentBootId = "boot-1",
                targetAttributions = mapOf(
                    targetPath to TargetAttributionInfo(
                        targetPath = targetPath,
                        liveSha256 = patchedBytes.sha256Hex(),
                        sourceType = "OEM_STOCK",
                    ),
                ),
            ),
        )
        assertEquals(IntegrityStatus.HEALTHY, report.status)
        assertTrue(report.activeIssues.none { it.kind == IntegrityIssueKind.MODULE_SKIP_MOUNT })
    }

    @Test
    fun `deploy on METAMODULE places OEM files under system, uses zero bind mounts, and flags unmounted partition after reboot`() = runTest {
        val metaEnv = MountEnvironment(
            strategy = MountStrategy.METAMODULE,
            rootType = "Kitsune Magisk",
            metamoduleId = "mountify",
            metamoduleName = "mountify",
            isKitsuneMagisk = true,
            supportsHotApplyXml = false,
            systemSymlinkedPartitions = setOf("vendor", "product", "system_ext"),
            vendorOdmSymlink = true,
        )
        val stockXml = """
            <audioPolicyConfiguration version="1.0">
              <modules><module name="usb">
                <devicePorts><devicePort tagName="USB Headset In" type="AUDIO_DEVICE_IN_USB_HEADSET" role="source"/></devicePorts>
              </module></modules>
            </audioPolicyConfiguration>
        """.trimIndent()
        val oemPath = "/my_product/etc/audio_policy_configuration.xml"
        val hw = DeviceHardwareProfile(
            inventory = AudioFileInventory(audioPolicies = listOf(oemPath)),
            capabilities = AudioCapabilities(),
        )
        val backend = MountStrategyFakeBackend(metaEnv).apply {
            files[oemPath] = stockXml.toByteArray()
            files[RootPaths.PROC_BOOT_ID_PATH] = "boot-1".toByteArray()
        }

        val plan = PatchPlanner().buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = TweakConfig(usbDacMicFix = true),
            baselineMeta = BaselineSnapshotMeta(),
            stockReader = { p -> backend.readBytes(p) },
            mountEnv = metaEnv,
        )
        assertTrue("METAMODULE file changes require reboot", plan.requiresReboot)
        assertEquals("/system/my_product/etc/audio_policy_configuration.xml", plan.fileChanges.single().overlayPath)
        assertFalse(plan.hasExtraPartitionBindMounts)

        val execRes = TransactionExecutor().execute(
            backend = backend,
            plan = plan,
            trigger = com.nlsound.core.audio.TransactionTrigger.MANUAL,
            summary = "test metamodule",
            hotRestartAudio = true, // Even if requested, METAMODULE must execute 0 bind mounts
        )
        assertTrue(execRes.success)
        assertFalse(backend.exists("${RootPaths.COMPANION_DIR}/skip_mount"))
        assertTrue(backend.exists("${RootPaths.COMPANION_DIR}/system/my_product/etc/audio_policy_configuration.xml"))
        assertFalse("METAMODULE must never invoke mount -o bind", backend.commands.any { it.contains("mount -o bind") })
        assertTrue(
            "METAMODULE must symlink standalone OEM partition in module root -> system/<part>",
            backend.commands.any { it.contains("ln -sfn 'system/my_product' '${RootPaths.COMPANION_DIR}/my_product'") },
        )
        assertFalse(
            "Standard partitions like vendor must not get root-level symlinks",
            AudioPatchFunctions.isStandaloneOemPartition("vendor", metaEnv),
        )
        assertTrue(
            "OEM partition my_product must be recognized as standalone",
            AudioPatchFunctions.isStandaloneOemPartition("my_product", metaEnv),
        )

        // Simulate post-reboot check where metamodule failed to mount /my_product (still stock SHA)
        val report = IntegrityGuardEngine().verify(
            backend = backend,
            activeConfig = TweakConfig(usbDacMicFix = true),
            probe = IntegrityProbeSnapshot(
                currentBootId = "boot-2",
                targetAttributions = mapOf(
                    oemPath to TargetAttributionInfo(
                        targetPath = oemPath,
                        liveSha256 = stockXml.toByteArray().sha256Hex(),
                        sourceType = "OEM_STOCK",
                    ),
                ),
            ),
        )
        assertEquals(IntegrityStatus.TAMPERED, report.status)
        val issue = report.activeIssues.firstOrNull { it.kind == IntegrityIssueKind.TARGET_FILE_SHADOWED }
        assertNotNull(issue)
        assertEquals("METAMODULE_UNMOUNTED:mountify", issue?.sourceType)
    }

    @Test
    fun `MountEnvironment shell config round-trips cleanly`() {
        val original = MountEnvironment(
            strategy = MountStrategy.METAMODULE,
            rootType = "Kitsune Magisk",
            metamoduleId = "mountify",
            metamoduleName = "mountify",
            nmBinaryPath = null,
            nmUsesRuleSubcommand = true,
            susfsBinaryPath = "/data/adb/ksu/bin/ksu_susfs",
            isKitsuneMagisk = true,
            supportsHotApplyXml = false,
            systemSymlinkedPartitions = setOf("vendor", "product", "system_ext"),
            vendorOdmSymlink = true,
        )
        val parsed = MountEnvironment.parseShellConfig(original.toShellConfig())
        assertEquals(original, parsed)
    }
}
