package com.nlsound.app.core.diagnostics

import com.nlsound.app.core.hardware.TinymixRule
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote

class DiagnosticsCollector {

    suspend fun collect(
        shell: RootShell,
        expectedTinymixRules: List<TinymixRule>,
    ): DiagnosticsSnapshot {
        val rawAudioFlinger = readRawAudioFlingerDump(shell)
        val afReport = AudioFlingerParser.parse(rawAudioFlinger)
        val streams = readBitPerfectStreams(shell, afReport)
        val bluetooth = readBluetoothStatus(shell)
        val effects = extractEffectStatus(rawAudioFlinger, afReport)
        val tinymix = verifyTinymix(shell, expectedTinymixRules)
        val usbMicActive = shell.exists(RootPaths.USB_MIC_STATE_FILE)

        return DiagnosticsSnapshot(
            timestampMillis = System.currentTimeMillis(),
            streams = streams,
            bluetooth = bluetooth,
            effects = effects,
            audioFlinger = afReport,
            tinymix = tinymix,
            usbMicFixActive = usbMicActive,
        )
    }

    private suspend fun readRawAudioFlingerDump(shell: RootShell): String {
        val out = shell.exec("dumpsys media.audio_flinger 2>/dev/null").outputText
        // Cap raw text cleanly to keep memory footprint low on extremely verbose dumps
        return if (out.length > 220_000) out.take(220_000) + "\n... [truncated]" else out
    }

    private fun extractEffectStatus(rawDump: String, report: AudioFlingerReport): EffectChainStatus {
        val lines = rawDump.lines()
            .filter { line ->
                line.contains("Effect", ignoreCase = true) || line.contains("uuid", ignoreCase = true)
            }
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
            .take(60)
        return EffectChainStatus(
            activeLines = lines,
            hasActiveEffects = report.coloringEffects.isNotEmpty() || report.effects.any { it.isEnabled },
        )
    }

    suspend fun readBitPerfectStreams(
        shell: RootShell,
        preParsedAf: AudioFlingerReport? = null,
    ): List<ActiveAudioStream> {
        val streams = mutableListOf<ActiveAudioStream>()

        // 1. Check /proc/asound ALSA PCM hw_params
        val alsaScript = """
            for hw in /proc/asound/card*/pcm*p/sub*/hw_params /proc/asound/card*/pcm*p/hw_params; do
              [ -f "${'$'}hw" ] || continue
              data=${'$'}(cat "${'$'}hw" 2>/dev/null | tr -d '\r')
              case "${'$'}data" in
                ""|*"closed"*|*"no setup"*) continue ;;
              esac
              card_dir=${'$'}(echo "${'$'}hw" | sed -E 's|(.*card[0-9]+).*|\1|')
              card_name="Unknown"
              [ -f "${'$'}card_dir/id" ] && card_name=${'$'}(cat "${'$'}card_dir/id" 2>/dev/null)
              echo "===ALSA==="
              echo "PATH:${'$'}hw"
              echo "CARD:${'$'}card_name"
              echo "${'$'}data"
            done
            for st in /proc/asound/card*/stream*; do
              [ -f "${'$'}st" ] || continue
              if grep -qi "Status:[[:space:]]*Running" "${'$'}st" 2>/dev/null; then
                card_dir=${'$'}(dirname "${'$'}st")
                card_name="USB Audio Device"
                [ -f "${'$'}card_dir/id" ] && card_name=${'$'}(cat "${'$'}card_dir/id" 2>/dev/null)
                echo "===USB==="
                echo "PATH:${'$'}st"
                echo "CARD:${'$'}card_name"
                awk '/Playback:/ {p=1} p && /Status:[[:space:]]*Running/ {print; run=1; next} run && /^[[:space:]]*(Interface|Altset|Format|Channels|Momentary freq|Rates)/ {print} p && /^[^[:space:]]/ && !/Playback:/ {p=0; run=0}' "${'$'}st" 2>/dev/null
              fi
            done
        """.trimIndent()

        val hwOut = shell.exec(alsaScript).stdout
        parseProcAsoundBlocks(hwOut, streams)

        // 2. Fallback: AudioFlinger parsed primary thread
        if (streams.isEmpty()) {
            val af = preParsedAf ?: AudioFlingerParser.parse(readRawAudioFlingerDump(shell))
            val primary = af.primaryThread
            if (primary != null && (primary.halSampleRateHz != null || primary.halFormatRaw.isNotBlank())) {
                streams += ActiveAudioStream(
                    source = "AudioFlinger",
                    cardName = "${primary.name} (${primary.rawType})",
                    path = "media.audio_flinger",
                    format = primary.halFormatLabel,
                    sampleRate = primary.halSampleRateHz?.let { AudioFlingerParser.formatHz(it) } ?: "-",
                    channels = primary.channelCount?.toString() ?: "-",
                    rawDetails = primary.halFormatRaw,
                )
            }
        }

        return streams
    }

    private fun parseProcAsoundBlocks(lines: List<String>, out: MutableList<ActiveAudioStream>) {
        var currentSource: String? = null
        var path = ""
        var card = ""
        val body = mutableListOf<String>()

        fun flush() {
            val src = currentSource ?: return
            val raw = body.joinToString("\n").trim()
            val fmt = Regex("""format:\s*(.+)""", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.get(1)?.trim() ?: "-"
            val rate = Regex("""(?:rate|Momentary freq):\s*([0-9]+(?:\s*Hz)?)""", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.get(1)?.trim()
                ?.let { if (it.contains("Hz", ignoreCase = true)) it else "$it Hz" } ?: "-"
            val ch = Regex("""channels:\s*([0-9]+)""", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.get(1)?.trim() ?: "-"
            out += ActiveAudioStream(
                source = src,
                cardName = card.ifBlank { "ALSA" },
                path = path,
                format = fmt,
                sampleRate = rate,
                channels = ch,
                rawDetails = raw,
            )
            currentSource = null
            path = ""
            card = ""
            body.clear()
        }

        for (line in lines) {
            when {
                line == "===ALSA===" -> {
                    flush()
                    currentSource = "ALSA PCM"
                }

                line == "===USB===" -> {
                    flush()
                    currentSource = "USB DAC"
                }

                line.startsWith("PATH:") -> path = line.removePrefix("PATH:").trim()
                line.startsWith("CARD:") -> card = line.removePrefix("CARD:").trim()
                currentSource != null -> body += line
            }
        }
        flush()
    }

    suspend fun readBluetoothStatus(shell: RootShell): BluetoothAudioStatus {
        val audioOut = shell.exec("dumpsys audio 2>/dev/null | grep -A 10 -i 'A2DP current codec'").stdout
        val btOut = shell.exec("dumpsys bluetooth_manager 2>/dev/null | grep -A 20 -i 'A2DP state'").stdout
        val combined = (audioOut + btOut).joinToString("\n").trim()
        if (combined.isBlank()) {
            return BluetoothAudioStatus(false, "", "", "", "", "")
        }

        val codec = Regex("""codecType\s*[:=]\s*([A-Za-z0-9_+ ]+)""", RegexOption.IGNORE_CASE)
            .find(combined)?.groupValues?.get(1)?.trim()
            ?: Regex("""\b(LDAC|LHDC|aptX HD|aptX Adaptive|aptX|AAC|SBC|LC3)\b""", RegexOption.IGNORE_CASE)
                .find(combined)?.value.orEmpty()

        val rate = Regex("""sampleRate\s*[:=]\s*([0-9]+)""", RegexOption.IGNORE_CASE)
            .find(combined)?.groupValues?.get(1)?.let { "$it Hz" }.orEmpty()

        val bits = Regex("""bitsPerSample\s*[:=]\s*([0-9]+)""", RegexOption.IGNORE_CASE)
            .find(combined)?.groupValues?.get(1)?.let { "$it-bit" }.orEmpty()

        val chMode = Regex("""channelMode\s*[:=]\s*([A-Za-z0-9_ ]+)""", RegexOption.IGNORE_CASE)
            .find(combined)?.groupValues?.get(1)?.trim().orEmpty()

        val connected = codec.isNotBlank() ||
            combined.contains("STATE_CONNECTED", ignoreCase = true) ||
            combined.contains("PLAYING", ignoreCase = true)

        return BluetoothAudioStatus(
            isConnected = connected,
            codecName = codec.ifBlank { "-" },
            sampleRate = rate.ifBlank { "-" },
            bitsPerSample = bits.ifBlank { "-" },
            channelMode = chMode.ifBlank { "-" },
            rawExcerpt = combined.take(1200),
        )
    }

    suspend fun readEffectChains(shell: RootShell): EffectChainStatus {
        val lines = shell.exec(
            "dumpsys media.audio_flinger 2>/dev/null | grep -A 20 -E 'Effect Chains|effects:' | head -n 40"
        ).stdout.map { it.trimEnd() }.filter { it.isNotBlank() }

        val hasActive = lines.any { line ->
            !line.contains("0 effects", ignoreCase = true) &&
                (line.contains("Effect ", ignoreCase = true) || line.contains("uuid", ignoreCase = true))
        }
        return EffectChainStatus(activeLines = lines, hasActiveEffects = hasActive)
    }

    suspend fun verifyTinymix(
        shell: RootShell,
        expectedRules: List<TinymixRule>,
    ): TinymixCheckReport {
        if (expectedRules.isEmpty()) {
            return TinymixCheckReport("default", emptyList())
        }

        val tm = shellQuote(shell.tinymixPath)
        val cardsOut = shell.exec(
            "for c in /proc/asound/card[0-9]*; do [ -d \"\${c}\" ] && echo \"\${c##*card}\"; done"
        ).stdout.map { it.trim() }.filter { it.all(Char::isDigit) && it.isNotEmpty() }

        val cardsToTry = if (cardsOut.isNotEmpty()) cardsOut else listOf("0", "1", "2")
        var activeCard = "default"
        var contentsLines: List<String> = emptyList()

        for (c in cardsToTry) {
            val res = shell.exec("$tm -D $c -t contents 2>/dev/null || $tm -D $c contents 2>/dev/null")
            if (res.stdout.any { Regex("""\s(INT|BOOL|ENUM|BYTE)\s""").containsMatchIn(it) }) {
                activeCard = c
                contentsLines = res.stdout
                break
            }
        }
        if (contentsLines.isEmpty()) {
            val res = shell.exec("$tm -t contents 2>/dev/null || $tm contents 2>/dev/null")
            if (res.stdout.any { Regex("""\s(INT|BOOL|ENUM|BYTE)\s""").containsMatchIn(it) }) {
                contentsLines = res.stdout
            }
        }

        return compareTinymixDump(activeCard, contentsLines, expectedRules)
    }

    companion object {
        /**
         * Pure parser & verifier matching action.sh lines 536-649 (BOOL, ENUM, INT, BYTE normalization).
         */
        fun compareTinymixDump(
            cardId: String,
            contentsLines: List<String>,
            expectedRules: List<TinymixRule>,
        ): TinymixCheckReport {
            val typeMap = HashMap<String, String>()
            val valMap = HashMap<String, String>()

            val controlLineRegex = Regex("""^[0-9]+[ \t]+(INT|BOOL|ENUM|BYTE)""")

            for (raw in contentsLines) {
                if (!controlLineRegex.containsMatchIn(raw)) continue
                var type = ""
                var ctrl = ""
                var value = ""

                val tabParts = raw.split('\t')
                if (tabParts.size >= 4) {
                    type = tabParts[1].trim()
                    ctrl = tabParts[3].trim()
                    value = when {
                        tabParts.size >= 6 && tabParts[4].trim().all(Char::isDigit) -> tabParts[5]
                        tabParts.size >= 5 -> tabParts[4]
                        else -> {
                            val m = Regex("""[ ]{2,}""").find(ctrl)
                            if (m != null) {
                                val v = ctrl.substring(m.range.last + 1)
                                ctrl = ctrl.substring(0, m.range.first)
                                v
                            } else {
                                tabParts.last()
                            }
                        }
                    }
                } else {
                    val m = Regex("""^[0-9]+[ \t]+(INT|BOOL|ENUM|BYTE)[ \t]+[0-9]+[ \t]+(.+)$""").find(raw)
                    if (m != null) {
                        type = m.groupValues[1]
                        val rest = m.groupValues[2]
                        val sep = Regex("""[ ]{2,}""").find(rest)
                        if (sep != null) {
                            ctrl = rest.substring(0, sep.range.first)
                            value = rest.substring(sep.range.last + 1)
                        }
                    }
                }

                ctrl = ctrl.trim()
                value = value.substringBefore('(').trim()
                if (ctrl.isNotEmpty()) {
                    typeMap[ctrl] = type
                    valMap[ctrl] = value
                }
            }

            val rows = expectedRules.map { rule ->
                val ctrl = rule.control.trim()
                val expected = rule.value.trim()
                if (expected.isEmpty()) {
                    TinymixCheckRow(ctrl, expected, "-", TinymixCheckStatus.INVALID)
                } else if (!typeMap.containsKey(ctrl)) {
                    TinymixCheckRow(ctrl, expected, "-", TinymixCheckStatus.ABSENT)
                } else {
                    val type = typeMap.getValue(ctrl)
                    val rawVal = valMap.getValue(ctrl)
                    when (type) {
                        "BOOL" -> {
                            val expB = parseBool(expected)
                            val actB = parseBool(rawVal)
                            val actualText = when (actB) {
                                1 -> "1"
                                0 -> "0"
                                else -> rawVal
                            }
                            val status = when {
                                expB == -1 || actB == -1 -> TinymixCheckStatus.INVALID
                                expB == actB -> TinymixCheckStatus.OK
                                else -> TinymixCheckStatus.MISMATCH
                            }
                            TinymixCheckRow(ctrl, expected, actualText, status)
                        }

                        "ENUM" -> {
                            val afterArrow = if (rawVal.contains('>')) {
                                rawVal.substringAfterLast('>').trim()
                            } else {
                                rawVal.trim()
                            }
                            val actualToken = afterArrow.split(Regex("[, ]+")).firstOrNull().orEmpty()
                            val status = if (expected == actualToken) {
                                TinymixCheckStatus.OK
                            } else {
                                TinymixCheckStatus.MISMATCH
                            }
                            TinymixCheckRow(ctrl, expected, actualToken, status)
                        }

                        "INT", "BYTE" -> {
                            val actNorm = normalizeIntList(rawVal)
                            val expNorm = normalizeIntList(expected)
                            val status = if (expNorm == actNorm) {
                                TinymixCheckStatus.OK
                            } else {
                                TinymixCheckStatus.MISMATCH
                            }
                            TinymixCheckRow(ctrl, expected, actNorm, status)
                        }

                        else -> {
                            val status = if (expected == rawVal) {
                                TinymixCheckStatus.OK
                            } else {
                                TinymixCheckStatus.MISMATCH
                            }
                            TinymixCheckRow(ctrl, expected, rawVal, status)
                        }
                    }
                }
            }

            return TinymixCheckReport(cardId = cardId, rows = rows)
        }

        private fun parseBool(v: String): Int = when {
            v.equals("on", ignoreCase = true) || v == "1" -> 1
            v.equals("off", ignoreCase = true) || v == "0" -> 0
            else -> -1
        }

        private fun normalizeIntList(raw: String): String {
            val cleaned = raw.replace(Regex("[^0-9, ]"), "").replace(',', ' ').trim()
            if (cleaned.isEmpty()) return ""
            return cleaned.split(Regex("\\s+")).joinToString(" ") { token ->
                val stripped = token.trimStart('0')
                stripped.ifEmpty { "0" }
            }
        }
    }
}
