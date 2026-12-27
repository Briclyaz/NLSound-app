package com.nlsound.core.audio.acdb

/**
 * Unified entry point for inspecting and parsing Qualcomm `.acdb` containers across both
 * AudioReach (`ACDB` / `CLIVers_1+`) and Legacy AudioDB (`QCMSNDDB` / `AVDB` & `GCDB`) generations
 * without requiring `.qwsp` workspace files.
 */
object AcdbContainerParser {

    fun detectGeneration(bytes: ByteArray): AcdbGeneration =
        when {
            AudioReachAcdbParser.isAudioReachMagic(bytes) -> AcdbGeneration.AUDIO_REACH
            LegacyQcmsnddbParser.isLegacyQcmsnddbMagic(bytes) -> AcdbGeneration.LEGACY_QCMSNDDB
            else -> AcdbGeneration.UNKNOWN
        }

    fun buildAudioReachDictionary(
        kvh2XmlTexts: List<String> = emptyList(),
        usecaseKvXmlTexts: List<String> = emptyList(),
    ): AcdbExternalDictionary {
        var dict = AcdbExternalDictionary()
        for (xml in kvh2XmlTexts) {
            dict += AcdbKeyCatalog.parseKvh2Xml(xml)
        }
        for (xml in usecaseKvXmlTexts) {
            dict += AcdbKeyCatalog.parseUsecaseKvManagerXml(xml)
        }
        return dict
    }

    fun buildLegacyDictionary(
        platformInfoXmlTexts: List<String> = emptyList(),
    ): LegacyPlatformDictionary {
        var dict = LegacyPlatformDictionary()
        for (xml in platformInfoXmlTexts) {
            dict += AcdbKeyCatalog.parseLegacyPlatformInfoXml(xml)
        }
        return dict
    }

    fun parse(
        bytes: ByteArray,
        sourcePath: String = "",
        audioReachDictionary: AcdbExternalDictionary = AcdbExternalDictionary(),
        legacyDictionary: LegacyPlatformDictionary = LegacyPlatformDictionary(),
    ): AcdbParseResult {
        if (bytes.isEmpty() || bytes.all { it == 0.toByte() }) {
            return AcdbParseResult.ZeroedEmptyFile(sourcePath)
        }
        return when (detectGeneration(bytes)) {
            AcdbGeneration.AUDIO_REACH ->
                AudioReachAcdbParser.parse(bytes, sourcePath, audioReachDictionary)
            AcdbGeneration.LEGACY_QCMSNDDB ->
                LegacyQcmsnddbParser.parse(bytes, sourcePath, legacyDictionary)
            AcdbGeneration.UNKNOWN ->
                AcdbParseResult.UnsupportedFormat(
                    sourcePath,
                    "Unrecognized ACDB header magic (size=${bytes.size})",
                )
        }
    }
}
