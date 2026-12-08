package com.nlsound.app.core.migration

import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.BitDepthOption
import com.nlsound.app.core.engine.EffectsPolicyOption
import com.nlsound.app.core.engine.MixerGainOption
import com.nlsound.app.core.engine.SampleRateOption
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.engine.VolumeStepsOption
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote

object LegacySettingsImporter {

    /**
     * Parses legacy Magisk/KSU module settings.nls (KEY=VALUE shell format from customize.sh).
     */
    fun parseSettingsNls(rawContent: String): TweakConfig {
        val map = mutableMapOf<String, String>()
        for (rawLine in rawContent.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim().trim('"', '\'')
            map[key] = value
        }

        val volSteps = when (map["VOLSTEPS"]) {
            "30" -> VolumeStepsOption.STEPS_30
            "50" -> VolumeStepsOption.STEPS_50
            "100" -> VolumeStepsOption.STEPS_100
            else -> VolumeStepsOption.STOCK
        }
        val volMedia = parseGain(map["VOLMEDIA"])
        val volMic = parseGain(map["VOLMIC"])
        val bitDepth = when (map["BITNES"]?.lowercase()) {
            "16" -> BitDepthOption.BIT_16
            "24" -> BitDepthOption.BIT_24
            "32" -> BitDepthOption.BIT_32
            "float" -> BitDepthOption.FLOAT
            else -> BitDepthOption.STOCK
        }
        val sampleRate = when (map["SAMPLERATE"]) {
            "44100" -> SampleRateOption.HZ_44100
            "48000" -> SampleRateOption.HZ_48000
            "96000" -> SampleRateOption.HZ_96000
            "192000" -> SampleRateOption.HZ_192000
            "384000" -> SampleRateOption.HZ_384000
            else -> SampleRateOption.STOCK
        }
        val effects = when (map["STEP12"]?.lowercase()) {
            "part" -> EffectsPolicyOption.PARTIAL
            "full" -> EffectsPolicyOption.DISABLE_ALL
            else -> EffectsPolicyOption.STOCK
        }
        val acdb = when {
            map["PATCHACDB"].equals("true", ignoreCase = true) -> AcdbModeOption.PREPATCHED_GITHUB
            map["DELETEACDB"].equals("Basic", ignoreCase = true) -> AcdbModeOption.ZERO_BASIC
            map["DELETEACDB"].equals("General", ignoreCase = true) -> AcdbModeOption.ZERO_GENERAL
            map["DELETEACDB"].equals("Speaker", ignoreCase = true) -> AcdbModeOption.ZERO_SPEAKER
            else -> AcdbModeOption.STOCK
        }

        return TweakConfig(
            volumeSteps = volSteps,
            mediaVolumeGain = volMedia,
            micSensitivityGain = volMic,
            bitDepth = bitDepth,
            sampleRate = sampleRate,
            disableLimitersAndDrc = map["STEP6"].equals("true", ignoreCase = true),
            unlockVendorFeatures = map["STEP7"].equals("true", ignoreCase = true),
            headphoneHpf4Hz = map["STEP8"].equals("true", ignoreCase = true),
            buildPropEngineTweaks = map["STEP9"].equals("true", ignoreCase = true),
            bluetoothOptimization = map["STEP10"].equals("true", ignoreCase = true),
            directPcmRouting = map["STEP11"].equals("true", ignoreCase = true),
            effectsPolicy = effects,
            hardwareTinymixTweaks = map["STEP13"].equals("true", ignoreCase = true),
            dolbyAtmosTuning = map["STEP14"].equals("true", ignoreCase = true),
            acdbMode = acdb,
        )
    }

    suspend fun disableLegacyModule(shell: RootShell): Boolean {
        val flagPath = "${RootPaths.LEGACY_MODULE_DIR}/disable"
        return shell.exec("touch ${shellQuote(flagPath)}").isSuccess
    }

    private fun parseGain(raw: String?): MixerGainOption = when (raw) {
        "78" -> MixerGainOption.GAIN_78
        "84" -> MixerGainOption.GAIN_84
        "90" -> MixerGainOption.GAIN_90
        "96" -> MixerGainOption.GAIN_96
        "102" -> MixerGainOption.GAIN_102
        "108" -> MixerGainOption.GAIN_108
        else -> MixerGainOption.STOCK
    }
}
