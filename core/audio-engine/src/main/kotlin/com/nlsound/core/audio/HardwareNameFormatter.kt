package com.nlsound.core.audio

/**
 * Normalizes raw Android device marketing names and Linux kernel / SoundWire / ALSA
 * codec & SmartPA driver tokens into clean, human-readable hardware names.
 */
object HardwareNameFormatter {

    private val invalidMarketNames = setOf(
        "unknown",
        "null",
        "none",
        "default",
        "android",
        "generic",
        "aosp",
        "qti",
    )

    // Typical OEM SKU patterns like "2304FPN6DG", "SM-S928B", "CPH2581", "V2324A", "2211133G"
    private val skuLikeRegex = Regex("""^(?:[0-9]{4}[A-Z0-9]{4,8}|[A-Z]{2,4}[-_]?[A-Z0-9]{4,8})$""")

    private val leadingDriverPrefixRegex = Regex(
        """^(?:[0-9a-f]+-[0-9a-f]+[-_]|swr[0-9]*[-_]|sdw[0-9]*[-_]|i2c[-_]|spi[-_]|snd[-_]soc[-_]|qcom[-_,]|qualcomm[-_,]|cirrus[-_,]|nxp[-_,]|ti[-_,]|awinic[-_,]|maxim[-_,]|ess[-_,]|akm[-_,]|realtek[-_,]|mediatek[-_,]|mtk[-_,]|msm[-_]|snd[-_])""",
        RegexOption.IGNORE_CASE,
    )

    private val trailingDriverSuffixRegex = Regex(
        """(?:[-_](?:slave|master|codec|drv|driver|dev|device|snd|swr|sw|i2c|spi|audio|rx|tx|mbhc|macro|dig|digital|ana|analog|pa|amp|spkr|speaker|left|right|top|bot|bottom|ch[0-9]+|l|r)|\.[0-9a-f]+|[-_][0-9]+)$""",
        RegexOption.IGNORE_CASE,
    )

    private val trailingWildcardXRegex = Regex("""([0-9])X$""")

    private val ofModaliasWrapperRegex = Regex("""^N([a-zA-Z0-9_.-]+)T(?:<NULL>)?$""")

    private val genericPackageSegments = setOf(
        // Generic & country-code TLDs
        "com", "org", "net", "io", "me", "co", "tv", "gg", "ai", "dev", "xyz", "pro", "info", "edu", "gov",
        "tw", "ru", "ua", "by", "kz", "cn", "jp", "kr", "de", "fr", "uk", "eu", "in", "ch", "nl", "us",
        "ca", "au", "br", "it", "es", "pl", "tr", "id", "vn", "th", "sg", "hk", "su", "cc", "im",
        // Generic Android package / media segments
        "app", "apps", "android", "music", "audio", "player", "media", "mobile", "client", "service",
        "free", "lite", "beta", "plus", "google", "sec", "uid", "system",
    )

    /**
     * Converts a raw Android package name (e.g. `tw.nekomimi.nekogram`, `com.spotify.music`)
     * into a readable application name when PackageManager metadata is unavailable.
     */
    fun humanizePackageName(packageName: String): String {
        val clean = packageName.substringBefore(':').trim()
        if (clean.isBlank()) return ""
        val segments = clean.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) return ""
        val meaningful = segments.filter { seg ->
            val low = seg.lowercase()
            low !in genericPackageSegments && low.length > 2
        }
        val candidate = meaningful.lastOrNull()
            ?: segments.lastOrNull { it.lowercase() !in genericPackageSegments }
            ?: segments.last()
        return candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    /**
     * Resolves a clean user-facing device marketing name (e.g. "Xiaomi 13 Ultra") from OEM
     * system properties, falling back gracefully to [model] / [brand].
     */
    fun resolveDeviceDisplayName(
        marketNameCandidates: List<String>,
        manufacturer: String,
        brand: String,
        model: String,
    ): String {
        val cleanedCandidates = marketNameCandidates
            .map { it.trim().replace(Regex("""\s+"""), " ") }
            .filter { it.isNotBlank() && it.lowercase() !in invalidMarketNames }

        val preferredMarket = cleanedCandidates.firstOrNull { cand ->
            !cand.equals(model.trim(), ignoreCase = true) && !looksLikeRawSku(cand)
        } ?: cleanedCandidates.firstOrNull { !looksLikeRawSku(it) }
            ?: cleanedCandidates.firstOrNull()

        if (!preferredMarket.isNullOrBlank()) {
            return attachBrandIfNeeded(preferredMarket, brand = brand, manufacturer = manufacturer)
        }

        val cleanModel = model.trim().replace(Regex("""\s+"""), " ")
        if (cleanModel.isNotBlank() && cleanModel.lowercase() !in invalidMarketNames) {
            return if (looksLikeRawSku(cleanModel)) {
                val prefix = brand.trim().ifBlank { manufacturer.trim() }
                if (prefix.isNotBlank() && !cleanModel.startsWith(prefix, ignoreCase = true)) {
                    "${formatBrandCase(prefix)} $cleanModel"
                } else {
                    cleanModel
                }
            } else {
                attachBrandIfNeeded(cleanModel, brand = brand, manufacturer = manufacturer)
            }
        }
        return brand.ifBlank { manufacturer }.ifBlank { "Android" }
    }

    private fun looksLikeRawSku(value: String): Boolean {
        if (' ' in value) return false
        return skuLikeRegex.matches(value.trim())
    }

    private fun attachBrandIfNeeded(name: String, brand: String, manufacturer: String): String {
        val low = name.lowercase()
        val knownSelfBranded = listOf(
            "xiaomi", "redmi", "poco", "pixel", "galaxy", "oneplus", "oppo", "realme",
            "vivo", "iqoo", "nothing", "sony", "xperia", "rog", "zenfone", "huawei",
            "honor", "motorola", "moto", "nokia", "meizu", "nubia", "redmagic", "lenovo",
            "lg ", "htc", "fairphone",
        )
        if (knownSelfBranded.any { low.contains(it) }) return name

        val prefix = brand.trim().ifBlank { manufacturer.trim() }
        if (prefix.isBlank() || low.contains(prefix.lowercase())) return name
        return "${formatBrandCase(prefix)} $name"
    }

    private fun formatBrandCase(raw: String): String {
        val t = raw.trim()
        return when (t.lowercase()) {
            "xiaomi" -> "Xiaomi"
            "redmi" -> "Redmi"
            "poco" -> "POCO"
            "oneplus" -> "OnePlus"
            "oppo" -> "OPPO"
            "realme" -> "realme"
            "vivo" -> "vivo"
            "iqoo" -> "iQOO"
            "samsung" -> "Samsung"
            "google" -> "Google"
            "sony" -> "Sony"
            "asus" -> "ASUS"
            "huawei" -> "HUAWEI"
            "honor" -> "HONOR"
            "motorola" -> "Motorola"
            else -> t.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    /**
     * Cleans raw kernel/SoundWire/ALSA chip token (e.g. `wcd938x-slave` -> `WCD938x`,
     * `qcom,wcd9385-codec` -> `WCD9385`, `cirrus,cs35l45` -> `CS35L45`).
     */
    fun normalizeChipToken(raw: String): String {
        var cur = raw.trim()
        if (cur.isEmpty()) return ""

        // Unwrap Linux OpenFirmware modalias like "of:Nwcd937x-codecT<NULL>Cqcom,wcd937x-codec"
        if (cur.startsWith("of:", ignoreCase = true)) {
            val compatPart = cur.substringAfter('C', "")
            cur = if (compatPart.isNotBlank()) {
                compatPart.substringBefore('C')
            } else {
                cur.removePrefix("of:").removePrefix("OF:")
            }
        }
        ofModaliasWrapperRegex.matchEntire(cur)?.let { m ->
            cur = m.groupValues[1]
        }

        // If compatible string like "qcom,wcd9385-codec" or path/address prefix
        if (',' in cur) cur = cur.substringAfterLast(',')
        if (':' in cur) cur = cur.substringAfterLast(':')
        if ('/' in cur) cur = cur.substringAfterLast('/')
        ofModaliasWrapperRegex.matchEntire(cur)?.let { m ->
            cur = m.groupValues[1]
        }

        // Strip leading bus / vendor prefixes repeatedly
        repeat(4) {
            val next = leadingDriverPrefixRegex.replace(cur, "")
            if (next == cur || next.isBlank()) return@repeat
            cur = next
        }

        // Strip trailing driver / bus / instance suffixes repeatedly
        repeat(5) {
            val next = trailingDriverSuffixRegex.replace(cur, "")
            if (next == cur || next.isBlank()) return@repeat
            cur = next
        }

        cur = cur.trim('_', '-', ' ')
        if (cur.isEmpty()) return ""

        val upper = cur.uppercase()
        // Format wildcard X as lowercase x (e.g. WCD938X -> WCD938x, CS35LXX -> CS35Lxx, TFA98XX -> TFA98xx)
        val normalized = when {
            upper.endsWith("XXX") -> upper.dropLast(3) + "xxx"
            upper.endsWith("XX") -> upper.dropLast(2) + "xx"
            trailingWildcardXRegex.containsMatchIn(upper) -> trailingWildcardXRegex.replace(upper, "$1x")
            else -> upper
        }
        return normalized.take(24)
    }

    private val nonChipInfraRegex = Regex(
        """(?:^|[_-])(?:clk|clock|core|macro|vreg|reg|supply|gpio|pinctrl|reset|irq|stub|dummy|ctrl|gdsc|pll|phy|bus|bridge|domain)(?:$|[_-])""",
        RegexOption.IGNORE_CASE,
    )

    private val realChipPartRegex = Regex("""^[A-Z]{2,5}[0-9]{2,5}[A-Z0-9]*$""", RegexOption.IGNORE_CASE)

    /**
     * Picks the cleanest, most specific chip model from raw driver/sysfs/mixer candidates.
     * Filters out kernel infrastructure nodes (clocks, macros, regulators) and prefers genuine
     * part numbers (e.g. `WCD9385` > `WCD937x` > fallback tokens).
     */
    fun selectBestChipModel(rawCandidates: Collection<String>): String? {
        val cleaned = rawCandidates
            .filterNot { nonChipInfraRegex.containsMatchIn(it.trim()) }
            .map { normalizeChipToken(it) }
            .filter {
                it.length >= 4 &&
                    it.any(Char::isDigit) &&
                    !nonChipInfraRegex.containsMatchIn(it)
            }
            .distinct()
        if (cleaned.isEmpty()) return null

        return cleaned.sortedWith(
            compareByDescending<String> { realChipPartRegex.matches(it) }
                .thenByDescending { it.count(Char::isDigit) >= 2 }
                .thenByDescending { !it.endsWith("x", ignoreCase = true) }
                .thenByDescending { it.count(Char::isDigit) }
                .thenBy { it.length },
        ).firstOrNull()
    }

    fun codecVendorDisplayName(vendor: CodecVendor, chipModel: String = ""): String {
        val low = chipModel.lowercase()
        return when {
            low.startsWith("wcd") || low.startsWith("wsa") -> "Qualcomm"
            low.startsWith("es9") -> "ESS Sabre"
            low.startsWith("ak4") -> "AKM"
            low.startsWith("cs4") -> "Cirrus Logic"
            low.startsWith("rt5") -> "Realtek"
            low.startsWith("mt6") -> "MediaTek"
            low.startsWith("max98") -> "Maxim"
            low.startsWith("s2m") || low.startsWith("aud3") -> "Samsung"
            else -> when (vendor) {
                CodecVendor.QUALCOMM_WCD -> "Qualcomm"
                CodecVendor.ESS_SABRE -> "ESS Sabre"
                CodecVendor.AKM -> "AKM"
                CodecVendor.CIRRUS_CODEC -> "Cirrus Logic"
                CodecVendor.REALTEK -> "Realtek"
                CodecVendor.MEDIATEK -> "MediaTek"
                CodecVendor.MAXIM -> "Maxim"
                CodecVendor.SAMSUNG -> "Samsung"
                CodecVendor.INTEGRATED_SOC -> "SoC Integrated"
            }
        }
    }

    fun ampVendorDisplayName(vendor: AmpVendor, chipModel: String = ""): String {
        val low = chipModel.lowercase()
        return when {
            low.startsWith("cs35") || low.contains("cirrus") -> "Cirrus Logic"
            low.startsWith("tfa") -> "NXP"
            low.startsWith("wsa") -> "Qualcomm"
            low.startsWith("tas") -> "Texas Instruments"
            low.startsWith("aw8") -> "Awinic"
            low.startsWith("max98") -> "Maxim"
            low.startsWith("fs18") || low.startsWith("fs19") -> "FourSemi"
            low.startsWith("sia8") || low.startsWith("sipa") -> "Sillumin"
            else -> when (vendor) {
                AmpVendor.CIRRUS -> "Cirrus Logic"
                AmpVendor.TFA -> "NXP"
                AmpVendor.WSA -> "Qualcomm"
                AmpVendor.TAS -> "Texas Instruments"
                AmpVendor.AWINIC -> "Awinic"
                AmpVendor.MAXIM -> "Maxim"
                AmpVendor.FOURSEMI -> "FourSemi"
                AmpVendor.SILLUMIN -> "Sillumin"
                AmpVendor.NONE -> "SmartPA"
            }
        }
    }
}
