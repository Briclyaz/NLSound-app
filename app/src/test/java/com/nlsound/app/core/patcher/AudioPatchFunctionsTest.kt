package com.nlsound.app.core.patcher

import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.TinymixRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPatchFunctionsTest {

    @Test
    fun `patchVolumeTables uncaps OPLUS 160-step curve without breaking 16-point table`() {
        val oplusXml = """
            <volumes>
                <reference name="DEFAULT_MEDIA_VOLUME_CURVE">
                    <point>1,-5800</point>
                    <point>80,-1600</point>
                    <point>160,-350</point>
                </reference>
                <reference name="DEFAULT_SYSTEM_VOLUME_CURVE">
                    <point>100,-200</point>
                </reference>
            </volumes>
        """.trimIndent()

        val hw = DeviceHardwareProfile(deviceCodename = "OP5D55L1", isOplus = true)
        val patched = AudioPatchFunctions.patchVolumeTables(oplusXml, hw)

        assertTrue(patched.contains("<point>160,0</point>"))
        assertTrue(patched.contains("<point>100,0</point>"))
        assertTrue(patched.contains("<point>80,-1600</point>"))
        assertTrue(XmlBalanceValidator.validate(patched).isValid)
    }

    @Test
    fun `patchVolumeTables skips protected Xiaomi and MediaTek devices`() {
        val xml = """
            <reference name="DEFAULT_MEDIA_VOLUME_CURVE">
                <point>1,-5000</point>
                <point>100,-200</point>
            </reference>
        """.trimIndent()

        assertEquals(xml, AudioPatchFunctions.patchVolumeTables(xml, DeviceHardwareProfile(isXiaomi = true)))
        assertEquals(xml, AudioPatchFunctions.patchVolumeTables(xml, DeviceHardwareProfile(isMtk = true)))
    }

    @Test
    fun `patchHifiPlaybackPolicy atomically expands MTK self-closing mixPort for 24-bit`() {
        val mtkPolicy = """
            <audioPolicyConfiguration version="7.0">
                <modules>
                    <module name="usb">
                        <mixPorts>
                            <mixPort name="hifi_playback" role="source"/>
                        </mixPorts>
                    </module>
                </modules>
            </audioPolicyConfiguration>
        """.trimIndent()

        val patched = AudioPatchFunctions.patchHifiPlaybackPolicy(mtkPolicy, BitDepthOption.BIT_24)

        assertTrue(patched.contains("AUDIO_OUTPUT_FLAG_DIRECT"))
        assertTrue(patched.contains("AUDIO_FORMAT_PCM_8_24_BIT"))
        assertTrue(patched.contains("</mixPort>"))
        assertTrue(XmlBalanceValidator.validate(patched).isValid)
    }

    @Test
    fun `patchAudioPolicyBitDepth leaves MTK primary port stock while patching hifi_playback`() {
        val policy = """
            <audioPolicyConfiguration version="7.0">
                <mixPorts>
                    <mixPort name="primary output" role="source">
                        <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                    </mixPort>
                    <mixPort name="hifi_playback" role="source"/>
                </mixPorts>
            </audioPolicyConfiguration>
        """.trimIndent()

        val mtkOut = AudioPatchFunctions.patchAudioPolicyBitDepth(policy, BitDepthOption.BIT_24, DeviceHardwareProfile(isMtk = true))
        assertFalse(mtkOut.contains("AUDIO_FORMAT_PCM_24_BIT_PACKED"))
        assertTrue(mtkOut.contains("AUDIO_FORMAT_PCM_8_24_BIT"))

        val qcomOut = AudioPatchFunctions.patchAudioPolicyBitDepth(policy, BitDepthOption.BIT_24, DeviceHardwareProfile(isMtk = false))
        assertTrue(qcomOut.contains("AUDIO_FORMAT_PCM_24_BIT_PACKED"))
        assertTrue(XmlBalanceValidator.validate(qcomOut).isValid)
    }

    @Test
    fun `patchAudioPolicySampleRate appends without duplicating`() {
        val xml = """<profile name="" format="AUDIO_FORMAT_PCM_24_BIT_PACKED" samplingRates="44100,48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>"""
        val once = AudioPatchFunctions.patchAudioPolicySampleRate(xml, 96000)
        val twice = AudioPatchFunctions.patchAudioPolicySampleRate(once, 96000)

        assertTrue(once.contains("""samplingRates="44100,48000,96000""""))
        assertEquals(once, twice)
    }

    @Test
    fun `patchMixerPathsDrc preserves voice handset compander while zeroing media paths`() {
        val xml = """
            <mixer>
                <ctl name="RX_COMP1 Switch" value="1" />
                <ctl name="EAR_COMP Switch" value="1" />
                <ctl name="RX_Softclip Enable" value="1" />
                <ctl name="RX INT0 DEM MUX" value="NORMAL_DSM_OUT" />
            </mixer>
        """.trimIndent()

        val patched = AudioPatchFunctions.patchMixerPathsDrc(xml)

        assertTrue(patched.contains("""name="RX_COMP1 Switch" value="0""""))
        assertTrue(patched.contains("""name="EAR_COMP Switch" value="1""""))
        assertTrue(patched.contains("""name="RX_Softclip Enable" value="0""""))
        assertTrue(patched.contains("""name="RX INT0 DEM MUX" value="CLSH_DSM_OUT""""))
    }

    @Test
    fun `patchAudioEffectsXmlFull strips non-essential effects and keeps volume and aec`() {
        val xml = """
            <audio_effects_conf version="2.0">
                <effects>
                    <effect name="volume" library="bundle" uuid="1"/>
                    <effect name="aec" library="pre" uuid="2"/>
                    <effect name="misound" library="misound" uuid="3"/>
                    <effectProxy name="virtualizer" library="proxy" uuid="4">
                        <libsw library="sw" uuid="5"/>
                    </effectProxy>
                </effects>
                <postprocess>
                    <stream type="music">
                        <apply effect="misound"/>
                    </stream>
                </postprocess>
            </audio_effects_conf>
        """.trimIndent()

        val patched = AudioPatchFunctions.patchAudioEffectsXmlFull(xml)

        assertTrue(patched.contains("""name="volume""""))
        assertTrue(patched.contains("""name="aec""""))
        assertFalse(patched.contains("misound"))
        assertFalse(patched.contains("effectProxy"))
        assertTrue(XmlBalanceValidator.validate(patched).isValid)
    }

    @Test
    fun `applyTinymixToMixerPaths updates existing ctl, adds missing root ctl, and handles TFA Profile`() {
        val mixerXml = """
            <mixer>
                <ctl name="RX_Softclip Enable" value="1" />
                <path name="speaker">
                    <ctl name="TFA Profile" value="music" />
                    <ctl name="RX_Softclip Enable" value="1" />
                </path>
            </mixer>
        """.trimIndent()

        val rules = listOf(
            TinymixRule("RX_Softclip Enable", "0"),
            TinymixRule("TFA98XX ANA Volume", "3"),
            TinymixRule("DEC0 MODE", "ADC_HIGH_PERF"),
        )

        val patched = AudioPatchFunctions.applyTinymixToMixerPaths(mixerXml, rules)

        assertFalse(patched.contains("""name="RX_Softclip Enable" value="1""""))
        assertTrue(patched.contains("""    <ctl name="DEC0 MODE" value="ADC_HIGH_PERF" />"""))
        assertTrue(patched.contains("""        <ctl name="TFA98XX ANA Volume" value="3" />"""))
        assertTrue(XmlBalanceValidator.validate(patched).isValid)
    }

    @Test
    fun `patchDolbyDax differentiates ishtar from generic devices`() {
        val dax = """
            <dolby>
                <endpoint_type id="headphone">
                    <volume-leveler-enable value="true"/>
                    <volmax-boost value="96"/>
                </endpoint_type>
                <tuning name="speaker_landscape">
                    <bass-enhancer-boost value="64"/>
                </tuning>
            </dolby>
        """.trimIndent()

        val ishtarOut = AudioPatchFunctions.patchDolbyDax(dax, DeviceHardwareProfile(deviceCodename = "ishtar"))
        assertTrue(ishtarOut.contains("""volume-leveler-enable value="false""""))
        assertTrue(ishtarOut.contains("""volmax-boost value="0""""))
        assertTrue(ishtarOut.contains("""bass-enhancer-boost value="192""""))

        val genericOut = AudioPatchFunctions.patchDolbyDax(dax, DeviceHardwareProfile(deviceCodename = "marble"))
        assertTrue(genericOut.contains("""bass-enhancer-boost value="112""""))
    }

    @Test
    fun `normalizeOverlayPath routes odm and my_product to extra_partitions`() {
        assertEquals("/extra_partitions/odm/etc/mixer_paths.xml" to true, AudioPatchFunctions.normalizeOverlayPath("/odm/etc/mixer_paths.xml"))
        assertEquals("/extra_partitions/my_product/etc/audio_policy.xml" to true, AudioPatchFunctions.normalizeOverlayPath("/my_product/etc/audio_policy.xml"))
        assertEquals("/system/vendor/etc/mixer_paths.xml" to false, AudioPatchFunctions.normalizeOverlayPath("/vendor/etc/mixer_paths.xml"))
    }
}
