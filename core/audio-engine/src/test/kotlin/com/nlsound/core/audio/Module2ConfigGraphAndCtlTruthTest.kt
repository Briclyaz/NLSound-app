package com.nlsound.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Module2ConfigGraphAndCtlTruthTest {

    @Test
    fun `find x6 pro layout resolves exact active config per domain and skips templates and ftm`() {
        val raw = AudioFileInventory(
            audioPolicies = listOf(
                "/my_product/etc/audio_policy_configuration.xml",
                "/vendor/etc/audio_policy_configuration.xml",
                "/vendor/etc/audio/sku_kalama/audio_policy_configuration.xml",
                "/vendor/etc/usb_audio_policy_configuration.xml",
                "/odm/etc/virtual_audio_policy_configuration.xml",
            ),
            volumeTables = listOf(
                "/my_product/etc/audio_policy_volumes.xml",
                "/my_product/etc/default_volume_tables.xml",
                "/vendor/etc/audio_policy_volumes.xml",
                "/vendor/etc/default_volume_tables.xml",
            ),
            resourceManagers = listOf(
                "/odm/etc/resourcemanager.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_cdp.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_mtp.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_qrd.xml",
            ),
            mixerPaths = listOf(
                "/odm/etc/mixer_paths.xml",
                "/odm/etc/ftm_mixer_paths.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_cdp.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_qrd.xml",
            ),
            audioEffectsXml = listOf(
                "/odm/etc/audio_effects.xml",
                "/vendor/etc/audio/sku_kalama/audio_effects.xml",
                "/system/etc/audio_effects.xml",
            ),
        )

        val rootPolicyXml = """
            <audioPolicyConfiguration version="7.0" xmlns:xi="http://www.w3.org/2001/XInclude">
                <modules>
                    <module name="primary" halVersion="2.0">
                        <devicePorts>
                            <devicePort tagName="USB Device Out" type="AUDIO_DEVICE_OUT_USB_DEVICE" role="sink"/>
                        </devicePorts>
                    </module>
                    <xi:include href="/odm/etc/virtual_audio_policy_configuration.xml"/>
                </modules>
                <xi:include href="audio_policy_volumes.xml"/>
                <xi:include href="default_volume_tables.xml"/>
            </audioPolicyConfiguration>
        """.trimIndent()

        val result = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = "/my_product/etc/audio_policy_configuration.xml",
            policyXmlByPath = mapOf("/my_product/etc/audio_policy_configuration.xml" to rootPolicyXml),
            existingPaths = (
                raw.audioPolicies + raw.volumeTables + raw.resourceManagers +
                    raw.mixerPaths + raw.audioEffectsXml
                ).toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "",
        )

        assertEquals(listOf("/my_product/etc/audio_policy_configuration.xml"), result.activeInventory.audioPolicies)
        assertEquals(
            listOf("/my_product/etc/audio_policy_volumes.xml", "/my_product/etc/default_volume_tables.xml"),
            result.activeInventory.volumeTables,
        )
        assertEquals(listOf("/odm/etc/resourcemanager.xml"), result.activeInventory.resourceManagers)
        assertEquals(listOf("/odm/etc/mixer_paths.xml"), result.activeInventory.mixerPaths)
        assertEquals(listOf("/odm/etc/audio_effects.xml"), result.activeInventory.audioEffectsXml)

        assertEquals(ConfigProofSource.DUMPSYS_AUDIO_POLICY, result.graph.domain(ConfigDomain.AUDIO_POLICY)?.proofSource)
        assertEquals(ConfigProofSource.XI_INCLUDE_GRAPH, result.graph.domain(ConfigDomain.VOLUME_TABLES)?.proofSource)
        assertEquals(ConfigProofSource.PAL_ODM_OVERRIDE, result.graph.domain(ConfigDomain.RESOURCE_MANAGER)?.proofSource)
        assertEquals(ConfigProofSource.PAL_ODM_OVERRIDE, result.graph.domain(ConfigDomain.MIXER_PATHS)?.proofSource)
        assertEquals(ConfigProofSource.AOSP_SEARCH_ORDER, result.graph.domain(ConfigDomain.AUDIO_EFFECTS)?.proofSource)
        assertTrue("/odm/etc/ftm_mixer_paths.xml" in result.graph.domain(ConfigDomain.MIXER_PATHS)!!.skippedPaths)
    }

    @Test
    fun `non-odm qualcomm sku picks exact card variant over cdp qrd or mtp_apq`() {
        val raw = AudioFileInventory(
            resourceManagers = listOf(
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_cdp.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_mtp_apq.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_mtp.xml",
                "/vendor/etc/audio/sku_kalama/resourcemanager_kalama_qrd.xml",
            ),
            mixerPaths = listOf(
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_cdp.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp_apq.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_qrd.xml",
            ),
        )

        val result = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = (raw.resourceManagers + raw.mixerPaths).toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "",
        )

        assertEquals(
            listOf("/vendor/etc/audio/sku_kalama/resourcemanager_kalama_mtp.xml"),
            result.activeInventory.resourceManagers,
        )
        assertEquals(
            listOf("/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml"),
            result.activeInventory.mixerPaths,
        )
        assertEquals(ConfigProofSource.PAL_CARD_VARIANT, result.graph.domain(ConfigDomain.RESOURCE_MANAGER)?.proofSource)
        assertEquals(ConfigProofSource.PAL_CARD_VARIANT, result.graph.domain(ConfigDomain.MIXER_PATHS)?.proofSource)
    }

    @Test
    fun `usb fallback guard includes usb_audio_policy when root policy lacks usb and ignores commented includes`() {
        val raw = AudioFileInventory(
            audioPolicies = listOf(
                "/vendor/etc/audio_policy_configuration.xml",
                "/vendor/etc/usb_audio_policy_configuration.xml",
            ),
            volumeTables = listOf(
                "/vendor/etc/audio_policy_volumes.xml",
                "/vendor/etc/other_volume_tables.xml",
            ),
        )
        val xml = """
            <audioPolicyConfiguration>
                <!-- <xi:include href="other_volume_tables.xml"/> -->
                <xi:include href="audio_policy_volumes.xml"/>
            </audioPolicyConfiguration>
        """.trimIndent()

        val result = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = "/vendor/etc/audio_policy_configuration.xml",
            policyXmlByPath = mapOf("/vendor/etc/audio_policy_configuration.xml" to xml),
            existingPaths = (raw.audioPolicies + raw.volumeTables).toSet(),
            soundCardName = "",
            boardPlatform = "",
            hardwareSku = "",
        )

        assertEquals(
            listOf("/vendor/etc/audio_policy_configuration.xml", "/vendor/etc/usb_audio_policy_configuration.xml"),
            result.activeInventory.audioPolicies,
        )
        assertEquals(listOf("/vendor/etc/audio_policy_volumes.xml"), result.activeInventory.volumeTables)
    }

    @Test
    fun `kernel ctl tsv parser decodes access flags, tlv, enum, bool and dsrange fallback`() {
        val tsv = listOf(
            "49\tINT\t1\t0x13\tTX_DEC0 Volume\t84\t0\t124\t\tSCALE:0:1:0",
            "118\tINT\t1\t0x1\tRO Gain\t96\t0\t124\t\tMINMAX:-6000:0:1",
            "132\tENUM\t1\t0x3\tRX_HPH_PWR_MODE\tLOHIFI\t\t\tULP|LOHIFI\t",
            "134\tBOOL\t1\t0x103\tRX_Softclip Enable\t0\t\t\t\t",
            "196\tBOOL\t1\t0x203\tLPI Enable\t0\t\t\t\t",
        )
        val controls = TinymixParser.parseKernelCtlTsv(tsv)
        assertEquals(5, controls.size)

        val tx = controls[0]
        assertTrue(tx.fromKernelIoctl)
        assertTrue(tx.isMutableByUserspace)
        assertEquals(0, tx.minInt)
        assertEquals(124, tx.maxInt)
        assertEquals(0, tx.tlvMinCentibel)
        assertEquals(1, tx.tlvStepCentibel)
        assertFalse(tx.tlvMuteAtMin)

        val ro = controls[1]
        assertFalse(ro.isWritable)
        assertFalse(ro.isMutableByUserspace)
        assertEquals(-6000, ro.tlvMinCentibel)
        assertEquals(0, ro.tlvMaxCentibel)
        assertTrue(ro.tlvMuteAtMin)

        val inactive = controls[3]
        assertTrue(inactive.isInactive)
        assertFalse(inactive.isMutableByUserspace)

        val locked = controls[4]
        assertTrue(locked.isLocked)
        assertFalse(locked.isMutableByUserspace)

        val report = TinymixParser.compareControls(
            cardId = "0",
            controls = controls,
            expectedRules = listOf(
                TinymixRule("RX_HPH_PWR_MODE", "LOHIFI"),
                TinymixRule("TX_DEC0 Volume", "84"),
            ),
        )
        assertEquals(2, report.okCount)
        assertFalse(report.hasIssues)

        val dsrange = TinymixParser.parseControls(listOf("0\tINT\t1\tRX_RX0 Digital Volume\t96 (dsrange 0->124)"))
        assertEquals(0, dsrange.single().minInt)
        assertEquals(124, dsrange.single().maxInt)
    }

    @Test
    fun `dynamic alsa rules and analog hifi respect kernel mutability and per-route pcmTruth`() {
        val controls = TinymixParser.parseKernelCtlTsv(
            listOf(
                "1\tBOOL\t1\t0x1\tRX_Softclip Enable\t0\t\t\t\t", // read-only
                "2\tBOOL\t1\t0x103\tLPI Enable\t0\t\t\t\t", // inactive
                "3\tENUM\t1\t0x3\tRX_HPH_PWR_MODE\tLOHIFI\t\t\tULP|LOHIFI\t",
                "4\tENUM\t1\t0x3\tRX_CDC_DMA_RX_0 SampleRate\tKHZ_48\t\t\tKHZ_44P1|KHZ_48|KHZ_96|KHZ_192\t",
                "5\tENUM\t1\t0x3\tTERT_MI2S_RX SampleRate\tKHZ_48\t\t\tKHZ_48|KHZ_96\t",
            ),
        )
        val pcmTruth = PcmTruthReport(
            routes = mapOf(
                PcmOutputRoute.WIRED to PcmRouteCapability(
                    route = PcmOutputRoute.WIRED,
                    maxBitDepth = BitDepthOption.BIT_32,
                    maxSampleRate = SampleRateOption.HZ_192000,
                    supportedBitDepths = listOf(BitDepthOption.STOCK, BitDepthOption.BIT_16, BitDepthOption.BIT_24, BitDepthOption.BIT_32),
                    supportedSampleRates = listOf(SampleRateOption.STOCK, SampleRateOption.HZ_48000, SampleRateOption.HZ_96000, SampleRateOption.HZ_192000),
                    confidence = PcmProofConfidence.KERNEL_BE_PROVEN,
                ),
                PcmOutputRoute.SPEAKER to PcmRouteCapability(
                    route = PcmOutputRoute.SPEAKER,
                    maxBitDepth = BitDepthOption.BIT_24,
                    maxSampleRate = SampleRateOption.HZ_48000,
                    supportedBitDepths = listOf(BitDepthOption.STOCK, BitDepthOption.BIT_16, BitDepthOption.BIT_24),
                    supportedSampleRates = listOf(SampleRateOption.STOCK, SampleRateOption.HZ_48000),
                    confidence = PcmProofConfidence.KERNEL_BE_PROVEN,
                ),
            ),
        )
        val hw = DeviceHardwareProfile(
            alsaControls = controls,
            capabilities = AudioCapabilities(pcmTruth = pcmTruth),
        )

        val rules = AudioCapabilityExtractor.synthesizeDynamicAlsaRules(
            config = TweakConfig(
                hardwareTinymixTweaks = true,
                sampleRate = SampleRateOption.HZ_192000,
            ),
            hw = hw,
        ).associate { it.control to it.value }

        assertNull(rules["RX_Softclip Enable"])
        assertNull(rules["LPI Enable"])
        assertEquals("LOHIFI", rules["RX_HPH_PWR_MODE"])
        assertEquals("KHZ_192", rules["RX_CDC_DMA_RX_0 SampleRate"])
        assertEquals("KHZ_48", rules["TERT_MI2S_RX SampleRate"])

        val analogTargets = AudioPatchFunctions.resolveAnalogHifiTargets(
            xml = """<ctl name="RX_HPH_PWR_MODE" value="ULP" /><ctl name="NonExistent Control" value="1" />""",
            hw = hw,
        )
        assertNotNull(analogTargets["RX_HPH_PWR_MODE"])
        assertNull(analogTargets["LPI Enable"])
        assertNull(analogTargets["NonExistent Control"])
    }

    @Test
    fun `nested xi include inside audio_policy_volumes resolves default_volume_tables`() {
        val raw = AudioFileInventory(
            audioPolicies = listOf("/vendor/etc/audio_policy_configuration.xml"),
            volumeTables = listOf(
                "/vendor/etc/audio_policy_volumes.xml",
                "/vendor/etc/default_volume_tables.xml",
            ),
        )
        val policyXml = """
            <audioPolicyConfiguration>
                <xi:include href="audio_policy_volumes.xml"/>
            </audioPolicyConfiguration>
        """.trimIndent()
        val volumesXml = """
            <volumes>
                <xi:include href="default_volume_tables.xml"/>
            </volumes>
        """.trimIndent()

        val result = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = "/vendor/etc/audio_policy_configuration.xml",
            policyXmlByPath = mapOf(
                "/vendor/etc/audio_policy_configuration.xml" to policyXml,
                "/vendor/etc/audio_policy_volumes.xml" to volumesXml,
            ),
            existingPaths = (raw.audioPolicies + raw.volumeTables).toSet(),
            soundCardName = "",
            boardPlatform = "",
            hardwareSku = "",
        )

        assertEquals(
            listOf("/vendor/etc/audio_policy_volumes.xml", "/vendor/etc/default_volume_tables.xml"),
            result.activeInventory.volumeTables,
        )
    }

    @Test
    fun `paired overlay mixer files are preserved alongside primary mixer`() {
        val raw = AudioFileInventory(
            mixerPaths = listOf(
                "/vendor/etc/mixer_paths.xml",
                "/vendor/etc/mixer_paths_overlay_static.xml",
                "/vendor/etc/mixer_paths_overlay_dynamic.xml",
                "/vendor/etc/ftm_mixer_paths.xml",
            ),
        )

        val result = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = raw.mixerPaths.toSet(),
            soundCardName = "",
            boardPlatform = "",
            hardwareSku = "",
        )

        assertEquals(
            listOf(
                "/vendor/etc/mixer_paths.xml",
                "/vendor/etc/mixer_paths_overlay_dynamic.xml",
                "/vendor/etc/mixer_paths_overlay_static.xml",
            ),
            result.activeInventory.mixerPaths,
        )
        assertTrue("/vendor/etc/ftm_mixer_paths.xml" in result.graph.provenObsoletePaths)
    }

    @Test
    fun `palReadsOdmEtc false skips odm override and kernel overlap keeps richer mixer when odm is stub`() {
        val raw = AudioFileInventory(
            mixerPaths = listOf(
                "/odm/etc/mixer_paths.xml",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml",
            ),
        )
        val noOdm = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = raw.mixerPaths.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "",
            palReadsOdmEtc = false,
        )
        assertEquals(
            listOf("/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml"),
            noOdm.activeInventory.mixerPaths,
        )

        val controls = TinymixParser.parseKernelCtlTsv(
            listOf(
                "1\tINT\t1\t0x3\tCTL_A\t0\t0\t10\t\t",
                "2\tINT\t1\t0x3\tCTL_B\t0\t0\t10\t\t",
                "3\tINT\t1\t0x3\tCTL_C\t0\t0\t10\t\t",
                "4\tINT\t1\t0x3\tCTL_D\t0\t0\t10\t\t",
            ),
        )
        val withStubOdm = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = raw.mixerPaths.toSet(),
            soundCardName = "kalama-mtp-snd-card",
            boardPlatform = "kalama",
            hardwareSku = "",
            alsaControls = controls,
            palReadsOdmEtc = true,
            mixerXmlByPath = mapOf(
                "/odm/etc/mixer_paths.xml" to """<mixer><ctl name="CTL_A" value="0"/></mixer>""",
                "/vendor/etc/audio/sku_kalama/mixer_paths_kalama_mtp.xml" to
                    """<mixer><ctl name="CTL_A" value="0"/><ctl name="CTL_B" value="0"/><ctl name="CTL_C" value="0"/><ctl name="CTL_D" value="0"/></mixer>""",
            ),
        )
        assertEquals(2, withStubOdm.activeInventory.mixerPaths.size)
    }

    @Test
    fun `live effect uuids prove active audio_effects and heuristic skips are not marked proven obsolete`() {
        val dolbyUuid = "9d4921da-8225-4f29-aefa-39537a04bcaa"
        val raw = AudioFileInventory(
            audioEffectsXml = listOf(
                "/my_product/etc/audio_effects.xml",
                "/vendor/etc/audio_effects.xml",
                "/system/etc/audio_effects.xml",
            ),
        )
        val liveMatch = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = raw.audioEffectsXml.toSet(),
            soundCardName = "",
            boardPlatform = "",
            hardwareSku = "",
            audioEffectsXmlByPath = mapOf(
                "/my_product/etc/audio_effects.xml" to """<audio_effects_conf><effect name="dap" uuid="$dolbyUuid"/></audio_effects_conf>""",
                "/vendor/etc/audio_effects.xml" to """<audio_effects_conf/>""",
                "/system/etc/audio_effects.xml" to """<audio_effects_conf/>""",
            ),
            liveEffectUuids = setOf(dolbyUuid),
        )
        assertEquals(listOf("/my_product/etc/audio_effects.xml"), liveMatch.activeInventory.audioEffectsXml)
        assertEquals(ConfigProofSource.LIVE_KERNEL_MATCH, liveMatch.graph.domain(ConfigDomain.AUDIO_EFFECTS)?.proofSource)

        val heuristic = ActiveConfigGraphResolver.resolve(
            rawInventory = raw,
            audioPolicyConfigSource = null,
            policyXmlByPath = emptyMap(),
            existingPaths = raw.audioEffectsXml.toSet(),
            soundCardName = "",
            boardPlatform = "",
            hardwareSku = "",
        )
        assertEquals(ConfigProofSource.AOSP_SEARCH_ORDER, heuristic.graph.domain(ConfigDomain.AUDIO_EFFECTS)?.proofSource)
        assertEquals(listOf("/my_product/etc/audio_effects.xml"), heuristic.activeInventory.audioEffectsXml)
        assertTrue(heuristic.graph.provenObsoletePaths.isEmpty())
    }
}
