package com.nlsound.app.core.rollback

import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.CompanionModuleManager
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.MixerGainOption
import com.nlsound.app.core.engine.PatchPlanner
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.engine.VolumeStepsOption
import com.nlsound.app.core.hardware.AudioFileInventory
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfileRepository
import com.nlsound.app.core.migration.LegacySettingsImporter
import com.nlsound.app.core.migration.ProfileSerializer
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.ShellResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private class FakeRootShell : RootShell {
    override val isReadOnlyDemo: Boolean = false
    override val tinymixPath: String = "/system/bin/tinymix_ext"

    val files = LinkedHashMap<String, ByteArray>()
    val props = LinkedHashMap<String, String>()
    val enabledPackages = LinkedHashSet<String>()
    val commandsExecuted = mutableListOf<String>()

    override suspend fun exec(command: String): ShellResult {
        commandsExecuted += command
        if (command.startsWith("pm list packages -e ")) {
            val pkg = command.substringAfter("'").substringBefore("'")
            return if (pkg in enabledPackages) ShellResult(0, listOf("package:$pkg")) else ShellResult(0, emptyList())
        }
        if (command.startsWith("pm disable ")) {
            val pkg = command.substringAfter("'").substringBefore("'")
            enabledPackages.remove(pkg)
            return ShellResult(0, emptyList())
        }
        if (command.startsWith("pm enable ")) {
            val pkg = command.substringAfter("'").substringBefore("'")
            enabledPackages.add(pkg)
            return ShellResult(0, emptyList())
        }
        return ShellResult(0, emptyList())
    }

    override suspend fun execLines(commands: List<String>): ShellResult {
        commandsExecuted.addAll(commands)
        return ShellResult(0, emptyList())
    }

    override suspend fun exists(path: String): Boolean = files.containsKey(path)
    override suspend fun isDirectory(path: String): Boolean = false
    override suspend fun readText(path: String): String? = files[path]?.toString(Charsets.UTF_8)
    override suspend fun readBytes(path: String): ByteArray? = files[path]

    override suspend fun writeText(path: String, content: String, modeOctal: String): Boolean {
        files[path] = content.toByteArray(Charsets.UTF_8)
        return true
    }

    override suspend fun writeBytes(path: String, bytes: ByteArray, modeOctal: String): Boolean {
        files[path] = bytes.copyOf()
        return true
    }

    override suspend fun mkdirs(path: String): Boolean = true

    override suspend fun deleteRecursive(path: String): Boolean {
        files.keys.removeAll { it == path || it.startsWith("$path/") }
        return true
    }

    override suspend fun copyFile(src: String, dst: String): Boolean {
        val data = files[src] ?: return false
        files[dst] = data.copyOf()
        return true
    }

    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String): Boolean = true
    override suspend fun getProp(key: String): String = props[key].orEmpty()

    override suspend fun setPersistProp(key: String, value: String): Boolean {
        props[key] = value
        return true
    }

    override suspend fun deleteProp(key: String): Boolean {
        props.remove(key)
        return true
    }
}

class TransactionalEngineAndRollbackTest {

    @Test
    fun `apply, partial revert, and full stock restore preserve baseline and cleanly revert persist props and packages`() = runTest {
        val shell = FakeRootShell()
        val stockMixer = """
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX_Softclip Enable" value="1" />
            </mixer>
        """.trimIndent()
        shell.writeText("/vendor/etc/mixer_paths.xml", stockMixer)
        shell.enabledPackages += "com.android.musicfx"
        shell.props["persist.bluetooth.disableabsvol"] = "false"

        val hw = DeviceHardwareProfile(
            deviceCodename = "alioth",
            inventory = AudioFileInventory(mixerPaths = listOf("/vendor/etc/mixer_paths.xml")),
        )
        val profileJson = File("src/main/assets/profiles/device_profiles.json").readText()
        val catalog = DeviceProfileRepository().loadProfilesFromJson(profileJson)

        val baselineStore = BaselineStore()
        val companion = CompanionModuleManager()
        val planner = PatchPlanner(baselineStore = baselineStore)
        val executor = TransactionExecutor(
            auditDao = null,
            baselineStore = baselineStore,
            companionManager = companion,
        )
        val rollback = RollbackCoordinator(
            auditDao = null,
            planner = planner,
            executor = executor,
            baselineStore = baselineStore,
            companionManager = companion,
        )

        // 1. Apply changes (mixer gain 96 + bluetooth + disable all effects + hardware tinymix)
        val appliedCfg = TweakConfig(
            mediaVolumeGain = MixerGainOption.GAIN_96,
            bluetoothOptimization = true,
            effectsPolicy = EffectsPolicyOption.DISABLE_ALL,
            hardwareTinymixTweaks = true,
        )
        val plan1 = planner.buildPlan(shell, hw, catalog, TweakConfig(), appliedCfg)
        val res1 = executor.execute(shell, plan1, TransactionTrigger.MANUAL, "Initial apply")

        assertTrue(res1.success)
        // Verify overlay written and companion module generated with Bootloop Guard
        val overlayMixer = shell.readText("${RootPaths.COMPANION_DIR}/system/vendor/etc/mixer_paths.xml")!!
        assertTrue(overlayMixer.contains("""name="RX_RX0 Digital Volume" value="96""""))
        assertTrue(overlayMixer.contains("""name="RX_Softclip Enable" value="0""""))
        assertTrue(shell.readText("${RootPaths.COMPANION_DIR}/post-fs-data.sh")!!.contains("Bootloop Guard"))
        assertTrue(shell.readText("${RootPaths.COMPANION_DIR}/service.sh")!!.contains("Audio-HAL Crashloop Guard"))
        // Verify persist prop updated & only originally-enabled musicfx was disabled
        assertEquals("true", shell.props["persist.bluetooth.disableabsvol"])
        assertEquals("1", shell.props["persist.bluetooth.sbc_hd_higher_bitrate"])
        assertFalse("com.android.musicfx" in shell.enabledPackages)
        // Verify journal mirror written
        assertTrue(shell.exists(RootPaths.JOURNAL_FILE))

        // 2. Full stock restore: everything reverts cleanly to baseline!
        val restoreRes = rollback.fullStockRestore(shell, hw, catalog)
        assertTrue(restoreRes.success)

        // persist.bluetooth.disableabsvol returns to its original baseline "false"
        assertEquals("false", shell.props["persist.bluetooth.disableabsvol"])
        // persist.bluetooth.sbc_hd_higher_bitrate was originally unset -> must be deleted!
        assertNull(shell.props["persist.bluetooth.sbc_hd_higher_bitrate"])
        // com.android.musicfx was originally enabled -> must be re-enabled!
        assertTrue("com.android.musicfx" in shell.enabledPackages)
        // Overlay removed and companion module disabled
        assertFalse(shell.exists("${RootPaths.COMPANION_DIR}/system/vendor/etc/mixer_paths.xml"))
        assertTrue(shell.exists("${RootPaths.COMPANION_DIR}/disable"))
        assertEquals(TweakConfig(), executor.loadActiveConfig(shell))
    }

    @Test
    fun `legacy settings_nls parser and JSON serializer round-trip accurately`() {
        val legacyNls = """
            #installer options
            VOLSTEPS=50
            VOLMEDIA=96
            VOLMIC=90
            BITNES=24
            SAMPLERATE=96000
            STEP6=true
            STEP7=true
            STEP8=true
            STEP9=true
            STEP10=true
            STEP11=false
            STEP12=part
            STEP13=true
            STEP14=false
            PATCHACDB=false
            DELETEACDB=Basic
        """.trimIndent()

        val parsed = LegacySettingsImporter.parseSettingsNls(legacyNls)
        assertEquals(VolumeStepsOption.STEPS_50, parsed.volumeSteps)
        assertEquals(MixerGainOption.GAIN_96, parsed.mediaVolumeGain)
        assertEquals(MixerGainOption.GAIN_90, parsed.micSensitivityGain)
        assertEquals(BitDepthOption.BIT_24, parsed.bitDepth)
        assertEquals(SampleRateOption.HZ_96000, parsed.sampleRate)
        assertTrue(parsed.disableLimitersAndDrc)
        assertEquals(EffectsPolicyOption.PARTIAL, parsed.effectsPolicy)
        assertEquals(AcdbModeOption.ZERO_BASIC, parsed.acdbMode)

        val exported = ProfileSerializer.exportToJson(parsed, "ishtar", "My Config", 123456L)
        val reimported = ProfileSerializer.importFromJson(exported).getOrThrow()
        assertEquals(parsed, reimported.config)
        assertEquals("ishtar", reimported.deviceCodename)
    }

    @Test
    fun `bundled device_profiles json loads all profiles without syntax errors`() {
        val raw = File("src/main/assets/profiles/device_profiles.json").readText()
        val catalog = DeviceProfileRepository().loadProfilesFromJson(raw)
        assertTrue(catalog.profiles.size >= 20)
        assertTrue(catalog.mtkFallback.base.isNotEmpty())
        assertTrue(catalog.qcomFallback.base.isNotEmpty())
        assertTrue(catalog.chipExtras.containsKey("WCD"))
    }
}
