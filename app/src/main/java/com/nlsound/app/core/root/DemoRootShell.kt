package com.nlsound.app.core.root

/**
 * Read-only preview shell used when the device is not rooted or superuser is denied.
 * Lets the user inspect the UI, tweak options, and sample diff preview safely without root.
 */
class DemoRootShell : RootShell {
    override val isReadOnlyDemo: Boolean = true
    override val tinymixPath: String = "tinymix_ext"

    private val demoProps = mapOf(
        "ro.product.device" to "ishtar",
        "ro.product.manufacturer" to "Xiaomi",
        "ro.product.brand" to "Xiaomi",
        "ro.product.model" to "2304FPN6DG (Preview)",
        "ro.board.platform" to "kalama",
        "ro.hardware" to "qcom",
        "ro.mi.os.version.name" to "OS2.0",
        "ro.build.version.release" to "15",
    )

    private val demoFiles = mapOf(
        "/vendor/etc/mixer_paths.xml" to """
            <?xml version="1.0" encoding="ISO-8859-1"?>
            <mixer>
                <ctl name="RX_RX0 Digital Volume" value="84" />
                <ctl name="RX_RX1 Digital Volume" value="84" />
                <ctl name="DEC0 Volume" value="84" />
                <ctl name="RX0 HPF cut off" value="CF_NEG_3DB_25HZ" />
                <ctl name="RX_HPH_PWR_MODE" value="ULP" />
                <ctl name="RX HPH Mode" value="CLS_H_ULP" />
                <ctl name="RX_Softclip Enable" value="1" />
                <ctl name="Cirrus SP Load Config" value="None" />
            </mixer>
        """.trimIndent(),
        "/vendor/etc/audio_policy_configuration.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <audioPolicyConfiguration version="7.0">
                <modules>
                    <module name="primary" halVersion="3.0">
                        <attachedDevices>
                            <item>Speaker</item>
                        </attachedDevices>
                        <mixPorts>
                            <mixPort name="primary output" role="source" flags="AUDIO_OUTPUT_FLAG_PRIMARY">
                                <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                            </mixPort>
                            <mixPort name="hifi_playback" role="source"/>
                        </mixPorts>
                        <devicePorts>
                            <devicePort tagName="Speaker" type="AUDIO_DEVICE_OUT_SPEAKER" role="sink">
                                <profile name="" format="AUDIO_FORMAT_PCM_16_BIT" samplingRates="48000" channelMasks="AUDIO_CHANNEL_OUT_STEREO"/>
                            </devicePort>
                            <devicePort tagName="USB Headset Mic" type="AUDIO_DEVICE_IN_USB_HEADSET" role="source"/>
                        </devicePorts>
                    </module>
                </modules>
                <globalConfiguration speaker_drc_enabled="true"/>
            </audioPolicyConfiguration>
        """.trimIndent(),
        "/vendor/etc/resourcemanager_kalama.xml" to """
            <?xml version="1.0" encoding="ISO-8859-1"?>
            <resource_manager_info>
                <config_params>
                    <param key="lowbattery_speaker_profile_support" value="true"/>
                    <param key="hifi_filter" value="false"/>
                    <param key="logging_level" value="3"/>
                </config_params>
                <out-device>
                    <id>PAL_DEVICE_OUT_SPEAKER</id>
                    <bit_width>24</bit_width>
                    <supported_bit_format>PAL_AUDIO_FMT_PCM_S24_LE</supported_bit_format>
                    <fractional_sr>0</fractional_sr>
                </out-device>
            </resource_manager_info>
        """.trimIndent(),
        "/vendor/etc/audio_effects.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <audio_effects_conf version="2.0">
                <libraries>
                    <library name="bundle" path="libbundlewrapper.so"/>
                    <library name="misound" path="libmisoundfx.so"/>
                </libraries>
                <effects>
                    <effect name="volume" library="bundle" uuid="119341a0-8469-11df-81f9-0002a5d5c51b"/>
                    <effect name="reverb" library="bundle" uuid="172cdf00-a3bc-11df-a72f-0002a5d5c51b"/>
                    <effect name="misound" library="misound" uuid="5b8e36a5-144a-4c38-b1d7-0002a5d5c51b"/>
                </effects>
                <postprocess>
                    <stream type="music">
                        <apply effect="misound"/>
                    </stream>
                </postprocess>
            </audio_effects_conf>
        """.trimIndent(),
        "/vendor/etc/dolby/dax-default.xml" to """
            <?xml version="1.0" encoding="utf-8"?>
            <dolby>
                <endpoint_type id="headphone">
                    <volume-leveler-enable value="true"/>
                    <virtualizer-enable value="true"/>
                    <volmax-boost value="96"/>
                    <bass-enhancer-enable value="false"/>
                </endpoint_type>
            </dolby>
        """.trimIndent(),
    )

    override suspend fun exec(command: String): ShellResult {
        return when {
            command.contains("/sys/bus/i2c") -> ShellResult(0, listOf("cs35l41"))
            command.contains("/sys/bus/soundwire") -> ShellResult(0, listOf("wcd9385"))
            command.contains("find -H") -> ShellResult(0, demoFiles.keys.toList())
            command.contains("tinymix") && command.contains("contents") -> ShellResult(
                0,
                listOf(
                    "0\tINT\t1\tRX_RX0 Digital Volume\t84 (range 0->124)",
                    "1\tINT\t1\tRX_RX1 Digital Volume\t84 (range 0->124)",
                    "2\tENUM\t1\tDEC0 MODE\tADC_DEFAULT, >ADC_HIGH_PERF",
                    "3\tENUM\t1\tDEC1 MODE\t>ADC_DEFAULT, ADC_HIGH_PERF",
                ),
            )
            command.contains("dumpsys media.audio_flinger") -> ShellResult(
                0,
                listOf(
                    "Output thread 0x7b20, name AudioOut_D, tid 1821, type 0 (MIXER):",
                    "  Standby: no",
                    "  Output device: 0x2 (AUDIO_DEVICE_OUT_SPEAKER)",
                    "  Sample rate: 96000 Hz",
                    "  HAL format: 0x6 (AUDIO_FORMAT_PCM_24_BIT_PACKED)",
                    "  HAL channel count: 2",
                    "  Latency (ms): 24",
                    "  FastMixer: active",
                    "  Tracks of which 1 are active",
                    "    Id Active Client Session Format SRate",
                    "    42 yes 10412 18 0x6 48000",
                    "  Effect Chains:",
                    "    1 effects for session 0",
                    "    Effect 0xb4007200 name=Dolby Atmos state=ACTIVE uuid=9d4921da-8225-4f29-aefa-39537a04bcaa",
                    "",
                    "Output thread 0x7c80, name AudioOut_15, tid 1844, type 1 (DIRECT):",
                    "  Standby: yes",
                    "  Output device: 0x4000 (AUDIO_DEVICE_OUT_USB_DEVICE)",
                    "  Sample rate: 192000 Hz",
                    "  HAL format: 0x3 (AUDIO_FORMAT_PCM_32_BIT)",
                    "  HAL channel count: 2",
                    "  Latency (ms): 12",
                    "  Effect Chains:",
                    "    0 effects for session 0",
                ),
            )
            command.contains("dumpsys audio") -> ShellResult(0, emptyList())
            else -> ShellResult(1, emptyList(), listOf("Preview mode (no root)"))
        }
    }

    override suspend fun execLines(commands: List<String>): ShellResult =
        ShellResult(1, emptyList(), listOf("Preview mode (no root)"))

    override suspend fun exists(path: String): Boolean = demoFiles.containsKey(path)
    override suspend fun isDirectory(path: String): Boolean = false
    override suspend fun readText(path: String): String? = demoFiles[path]
    override suspend fun readBytes(path: String): ByteArray? = demoFiles[path]?.toByteArray()
    override suspend fun writeText(path: String, content: String, modeOctal: String): Boolean = false
    override suspend fun writeBytes(path: String, bytes: ByteArray, modeOctal: String): Boolean = false
    override suspend fun mkdirs(path: String): Boolean = false
    override suspend fun deleteRecursive(path: String): Boolean = false
    override suspend fun copyFile(src: String, dst: String): Boolean = false
    override suspend fun cloneSelinuxContext(referencePath: String, targetPath: String): Boolean = false
    override suspend fun getProp(key: String): String = demoProps[key].orEmpty()
    override suspend fun setPersistProp(key: String, value: String): Boolean = false
    override suspend fun deleteProp(key: String): Boolean = false
}
