package com.nlsound.core.root

import android.media.audiofx.AudioEffect
import com.daxtune.core.model.DapEffectPacketEncoder
import java.util.UUID

/**
 * Pure-Kotlin live DSP transport targeting Dolby DAP AudioEffect (`libswdap*.so`).
 * Uses ephemeral AudioEffect attachment (attach -> setParameter -> immediate release) so OEM Dolby
 * controllers continue working cleanly alongside NLSound.
 */
class DapAudioEffectTransport {

    private val ctor by lazy {
        AudioEffect::class.java.getConstructor(
            UUID::class.java,
            UUID::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
    }

    private val setParamMethod by lazy {
        AudioEffect::class.java.getMethod(
            "setParameter",
            ByteArray::class.java,
            ByteArray::class.java,
        )
    }

    private val getParamMethod by lazy {
        AudioEffect::class.java.getMethod(
            "getParameter",
            ByteArray::class.java,
            ByteArray::class.java,
        )
    }

    @Synchronized
    fun sendParamPacket(packet: ByteArray): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(EFFECT_TYPE_DAP, EFFECT_UUID_DAP, CONTROL_PRIORITY, GLOBAL_SESSION_ID)
            val paramKey = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_VALUES)
            val status = (setParamMethod.invoke(fx, paramKey, packet) as? Int) ?: -1
            if (status == AudioEffect.SUCCESS) {
                LiveApplyResult(true, status, "OK (${packet.size} B)")
            } else {
                LiveApplyResult(false, status, "AudioEffect.setParameter=$status")
            }
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun setBypass(bypass: Boolean): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(EFFECT_TYPE_DAP, EFFECT_UUID_DAP, CONTROL_PRIORITY, GLOBAL_SESSION_ID)
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_BYPASS)
            val value = DapEffectPacketEncoder.int32ToLeBytes(if (bypass) 1 else 0)
            val status = (setParamMethod.invoke(fx, key, value) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "bypass=$bypass status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun setDapProfile(profileId: Int): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(EFFECT_TYPE_DAP, EFFECT_UUID_DAP, CONTROL_PRIORITY, GLOBAL_SESSION_ID)
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_DAP_PARAM)
            val payload = ByteArray(12)
            DapEffectPacketEncoder.int32ToLeBytes(DAP_OPCODE_SET_PROFILE).copyInto(payload, 0)
            DapEffectPacketEncoder.int32ToLeBytes(1).copyInto(payload, 4)
            DapEffectPacketEncoder.int32ToLeBytes(profileId).copyInto(payload, 8)
            val status = (setParamMethod.invoke(fx, key, payload) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "setDapProfile($profileId) status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun setSelectedTuningDevice(portId: Int, deviceId: String): LiveApplyResult {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(EFFECT_TYPE_DAP, EFFECT_UUID_DAP, CONTROL_PRIORITY, GLOBAL_SESSION_ID)
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_SET_SELECTED_TUNING)
            val devBytes = deviceId.toByteArray(Charsets.UTF_8)
            val payload = ByteArray(4 + devBytes.size)
            DapEffectPacketEncoder.int32ToLeBytes(portId).copyInto(payload, 0)
            devBytes.copyInto(payload, 4)
            val status = (setParamMethod.invoke(fx, key, payload) as? Int) ?: -1
            LiveApplyResult(status == AudioEffect.SUCCESS, status, "tuning($portId,$deviceId) status=$status")
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            LiveApplyResult(false, -1, "${cause.javaClass.simpleName}: ${cause.message}")
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun queryDapCoreVersion(): String = probeEffectStatus().first

    /**
     * Probes live Dolby DAP AudioEffect attachment in AudioFlinger.
     * Returns `(versionString, attachError)` — `attachError` is empty when AudioEffect
     * attached cleanly to the global output session.
     */
    @Synchronized
    fun probeEffectStatus(): Pair<String, String> {
        var fx: AudioEffect? = null
        return try {
            fx = ctor.newInstance(EFFECT_TYPE_DAP, EFFECT_UUID_DAP, 0, GLOBAL_SESSION_ID)
            val key = DapEffectPacketEncoder.int32ToLeBytes(EFFECT_PARAM_VERSION)
            val out = ByteArray(64)
            val rc = (getParamMethod.invoke(fx, key, out) as? Int) ?: -1
            val version = if (rc > 0) {
                val limit = rc.coerceAtMost(out.size)
                var end = 0
                while (end < limit && out[end] != 0.toByte()) end++
                String(out, 0, end, Charsets.UTF_8)
                    .filter { it.code in 0x20..0x7E }
                    .trim()
            } else {
                ""
            }
            version to ""
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            "" to "${cause.javaClass.simpleName}: ${cause.message ?: "init failed"}"
        } finally {
            runCatching { fx?.release() }
        }
    }

    @Synchronized
    fun release() {
        // Ephemeral handles are released immediately after each transaction.
    }

    companion object {
        val EFFECT_TYPE_DAP: UUID = com.nlsound.core.audio.DolbyEffectUuids.EFFECT_TYPE_DAP
        val EFFECT_UUID_DAP: UUID = com.nlsound.core.audio.DolbyEffectUuids.EFFECT_UUID_DAP
        const val GLOBAL_SESSION_ID: Int = 0
        const val CONTROL_PRIORITY: Int = 10

        const val EFFECT_PARAM_SET_VALUES: Int = 0x00
        const val EFFECT_PARAM_VERSION: Int = 0x03
        const val EFFECT_PARAM_SET_SELECTED_TUNING: Int = 0x04
        const val EFFECT_PARAM_SET_DAP_PARAM: Int = 0x05
        const val EFFECT_PARAM_SET_BYPASS: Int = 0x12

        const val DAP_OPCODE_SET_PROFILE: Int = 0x0A000000
    }
}
