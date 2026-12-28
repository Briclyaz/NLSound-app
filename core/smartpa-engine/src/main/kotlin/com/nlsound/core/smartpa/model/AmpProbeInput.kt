package com.nlsound.core.smartpa.model

import kotlinx.serialization.Serializable

@Serializable
data class AmpAlsaControlSnapshot(
    val numId: Int = -1,
    val name: String,
    val type: String,
    val count: Int = 1,
    val accessMask: Int = 0,
    val value: String = "",
    val min: Long? = null,
    val max: Long? = null,
    val enumItems: List<String> = emptyList(),
    val tlv: String = "",
)

@Serializable
data class AmpSysfsNodeSnapshot(
    val path: String,
    val value: String,
    val writable: Boolean = false,
)

@Serializable
data class AmpChipProbeRecord(
    val busType: AmpBusType = AmpBusType.UNKNOWN,
    val busAddress: String = "",
    val driverName: String = "",
    val compatible: String = "",
    val procEntries: Map<String, String> = emptyMap(),
)

@Serializable
data class AmpProbeInput(
    val cardId: Int = 0,
    val detectedChips: List<AmpChipProbeRecord> = emptyList(),
    val firmwarePaths: List<String> = emptyList(),
    val alsaControls: List<AmpAlsaControlSnapshot> = emptyList(),
    val sysfsNodes: List<AmpSysfsNodeSnapshot> = emptyList(),
)
