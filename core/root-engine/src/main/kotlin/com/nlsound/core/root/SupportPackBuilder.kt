package com.nlsound.core.root

import android.content.Context
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.PropTruthReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Privacy filter stripping device identifiers, telephony/SIM data, network addresses,
 * owner names/timezone, and secrets before exporting property dumps into support archives.
 */
object PropPrivacyFilter {
    private val SENSITIVE_PREFIXES = listOf(
        "ro.serialno",
        "ro.boot.serialno",
        "ro.ril.oem.sno",
        "ril.serialnumber",
        "ril.imei",
        "ril.iccid",
        "persist.sys.serial",
        "persist.radio.imei",
        "persist.sys.timezone",
        "persist.sys.device_name",
        "persist.bluetooth.name",
        "bluetooth.device.default_name",
        "net.hostname",
        "net.dns",
        "dhcp.",
        "gsm.sim.",
        "gsm.operator.",
        "gsm.network.",
        "gsm.current.",
        "cache_key.telephony.",
        "debug.tracing.mcc",
        "debug.tracing.mnc",
        "wlan.driver.mac",
        "ro.boot.wifimacaddr",
        "ro.boot.btmacaddr",
        "persist.vendor.bt.addr",
        "ro.boot.pcba",
    )

    private val SENSITIVE_SUBSTRINGS = listOf(
        "serialno",
        ".serial",
        "imei",
        "meid",
        "imsi",
        "iccid",
        "msisdn",
        "macaddr",
        "wifimac",
        "btmac",
        "bt.addr",
        "bssid",
        "ssid",
        "ipaddr",
        "android_id",
        "device_id",
        "machine_id",
        "board_id",
        "chipid",
        "cpuid",
        "hwid",
        "udid",
        "uuid",
        "guid",
        "oaid",
        "vaid",
        "aaid",
        "pcba",
        "pcb_",
        "keybox",
        "attestation",
        "widevine",
        "provision",
        "token",
        "secret",
        "password",
        "passwd",
        "apikey",
        "api_key",
        "cookie",
        "credential",
        "private_key",
        "phone_number",
        "email",
        "account",
        ".auth",
        "_auth",
    )

    private val GETPROP_LINE_REGEX = Regex("""^\[([^]]+)]\s*:\s*\[(.*)$""")

    fun isSensitivePropKey(key: String): Boolean {
        val low = key.trim().lowercase(Locale.ROOT)
        if (low.isEmpty()) return false
        if (SENSITIVE_PREFIXES.any { low == it || low.startsWith(it) }) return true
        if (SENSITIVE_SUBSTRINGS.any { low.contains(it) }) return true
        if (low.endsWith(".sn") || low.endsWith("_sn") || low.endsWith(".sno") || low.endsWith("_sno") || low.endsWith(".esn")) {
            return true
        }
        return false
    }

    fun filterGetpropOutput(raw: String): String {
        var redactedCount = 0
        val kept = ArrayList<String>()
        for (line in raw.lineSequence()) {
            val match = GETPROP_LINE_REGEX.matchEntire(line)
            if (match != null && isSensitivePropKey(match.groupValues[1])) {
                redactedCount++
            } else {
                kept += line
            }
        }
        return buildString {
            appendLine("# NLSound sanitized getprop dump (excluded $redactedCount sensitive properties)")
            kept.forEach { appendLine(it) }
        }
    }

    fun formatOverridifyTsv(report: PropTruthReport): String {
        var redactedCount = 0
        val rows = ArrayList<String>(report.entries.size)
        for ((key, entry) in report.entries.entries.sortedBy { it.key }) {
            if (isSensitivePropKey(key)) {
                redactedCount++
                continue
            }
            val sources = entry.hits
                .take(4)
                .joinToString(",") { "${it.binaryName}(${it.hookSource.name}:${it.verdict.name})" }
            rows += listOf(
                key,
                if (entry.isAlive) "1" else "0",
                entry.primaryVerdict.name,
                entry.compiledDefault.orEmpty().replace('\t', ' ').replace('\n', ' '),
                entry.liveValue.orEmpty().replace('\t', ' ').replace('\n', ' '),
                entry.effectiveCurrentValue().orEmpty().replace('\t', ' ').replace('\n', ' '),
                entry.valueOrigin.name,
                entry.originDetail.replace('\t', ' ').replace('\n', ' '),
                sources.replace('\t', ' '),
            ).joinToString("\t")
        }
        return buildString {
            appendLine("# NLSound Overridify Property Truth Dump")
            appendLine(
                "# scanner=${report.scannerVersion.ifBlank { "unknown" }} complete=${report.isComplete} " +
                    "elf=${report.scannedElfCount} dex=${report.scannedDexCount} rc=${report.scannedRcCount} " +
                    "duration_ms=${report.scanDurationMs} total_alive=${report.allAlivePropKeysCount} " +
                    "exported=${rows.size} excluded_sensitive=$redactedCount",
            )
            if (!report.errorMessage.isNullOrBlank()) {
                appendLine("# error=${report.errorMessage}")
            }
            appendLine("key\talive\tverdict\tcompiled_default\tlive_value\teffective_value\torigin\torigin_detail\tsources")
            rows.forEach { appendLine(it) }
        }
    }
}

/**
 * Pure-Kotlin diagnostic support pack builder (works in both Root and Demo modes without shelling out to `tar`).
 */
class SupportPackBuilder(
    private val context: Context,
    private val json: Json = Json { prettyPrint = true; encodeDefaults = true },
) {
    private val fileTimestampFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

    data class BuildResult(
        val success: Boolean,
        val shareableFile: File? = null,
        val publicPath: String? = null,
        val error: String? = null,
    )

    suspend fun build(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        dolbyEnv: DolbyDeviceEnvironment? = null,
    ): BuildResult = withContext(Dispatchers.IO) {
        val ts = fileTimestampFormatter.format(Instant.now().atZone(ZoneId.systemDefault()))
        val fileName = "NLSound_Report_$ts.zip"
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val localArchive = File(exportDir, fileName)

        try {
            val files = linkedMapOf<String, String>()
            files["hardware_profile.json"] = json.encodeToString(DeviceHardwareProfile.serializer(), hw)
            val cg = hw.capabilities.configGraph
            files["config_graph.txt"] = buildString {
                appendLine("AudioPolicy Root: ${cg.audioPolicyRoot.ifBlank { "-" }}")
                appendLine("Sound Card: ${cg.soundCardName.ifBlank { "-" }}")
                appendLine(
                    "ALSA Controls: kernelIoctl=${cg.kernelControlProbed} " +
                        "total=${cg.totalAlsaControls} writable=${cg.writableAlsaControls} skippedRo=${cg.readOnlyOrLockedSkipped}",
                )
                cg.domains.forEach { d ->
                    appendLine()
                    appendLine("[${d.domain}] proof=${d.proofSource} (${d.proofDetail})")
                    d.activePaths.forEach { appendLine("  ACTIVE:  $it") }
                    d.skippedPaths.forEach { appendLine("  SKIPPED: $it") }
                }
                val vt = hw.capabilities.volumeTruth
                appendLine()
                appendLine("[VOLUME_TRUTH]")
                appendLine("  RX: ${vt.rxScale.controlName} [${vt.rxScale.minRaw}..${vt.rxScale.maxRaw}] stock=${vt.rxScale.stockRaw} stepDb=${vt.rxScale.stepDb ?: "-"} zeroDb=${vt.rxScale.zeroDbRaw ?: "-"} proof=${vt.rxScale.proofSource}")
                appendLine("  MIC: ${vt.micScale.controlName} [${vt.micScale.minRaw}..${vt.micScale.maxRaw}] stock=${vt.micScale.stockRaw} stepDb=${vt.micScale.stepDb ?: "-"} zeroDb=${vt.micScale.zeroDbRaw ?: "-"} proof=${vt.micScale.proofSource}")
                appendLine("  STREAM_MUSIC max=${vt.liveStreamMusicMaxSteps ?: "-"} classicStock=${hw.capabilities.stockVolumeSteps} romCap=${vt.romMaxStepsCap ?: "-"} (${vt.romMaxStepsProof.ifBlank { "none" }}) subStepFactor=${vt.detectedSubStepFactor} stepless=${vt.steplessVolumeActive} propAlive=${vt.mediaVolStepsPropAlive ?: "-"} status=${vt.stepsStatus} (${vt.stepsReason})")
                val ht = hw.capabilities.halTruth
                appendLine()
                appendLine("[HAL_BINARY_TRUTH]")
                appendLine("  complete=${ht.isComplete} arch=${ht.architecture} libs=${ht.scannedLibraries.size} (${ht.scannedLibraries.joinToString(", ")})")
                appendLine("  float=${ht.halSupportsPlaybackFloat ?: "-"} palOdmEtc=${ht.palReadsOdmEtc ?: "-"} ioPolicy=${ht.readsIoPolicyConf} audioConfigs=${ht.readsAudioConfigsXml} audioPro=${ht.hasFeatureAudioPro ?: "-"} dolby=${ht.hasDolbyStack ?: "-"} dolbySwMax=${ht.dolbySwDapMaxSampleRateHz ?: "-"} dolbyHwOnly=${ht.dolbyIsHardwareOnly}")
                appendLine("  aliveKeys(${ht.aliveKeys.size}): ${ht.aliveKeys.sorted().joinToString(", ")}")
            }

            if (dolbyEnv != null) {
                files["dolby_environment.txt"] = buildString {
                    appendLine("DAX Version: ${dolbyEnv.daxVersion}")
                    appendLine("HAL: ${dolbyEnv.halInfo}")
                    appendLine("Active XML: ${dolbyEnv.activeXmlPath}")
                    appendLine("SQLite DB: ${dolbyEnv.sqliteDbPath} (${dolbyEnv.sqliteDbSizeKb} KB)")
                    appendLine("DAP Enabled: ${dolbyEnv.dapEnabled}")
                    appendLine("Active Profile ID: ${dolbyEnv.activeProfileId}")
                    appendLine("Source Type: ${dolbyEnv.externalMod.sourceType}")
                    appendLine("External Mod ID: ${dolbyEnv.externalMod.moduleId}")
                    appendLine("Active SHA256: ${dolbyEnv.externalMod.activeSha256}")
                    appendLine("OEM SHA256: ${dolbyEnv.externalMod.oemStockSha256}")
                    appendLine("Golden Backup: ${dolbyEnv.goldenBackupExists}")
                    appendLine("Health Severity: ${dolbyEnv.health.severity}")
                    appendLine("Health Checks: xml=${dolbyEnv.health.xmlFound} libs=${dolbyEnv.health.libsFound} hal=${dolbyEnv.health.halRunning} effect=${dolbyEnv.health.audioEffectAttached} fxXml=${dolbyEnv.health.effectsXmlHasDap}")
                    if (dolbyEnv.health.audioEffectError.isNotBlank()) appendLine("Effect Attach Error: ${dolbyEnv.health.audioEffectError}")
                    if (dolbyEnv.health.issues.isNotEmpty()) {
                        appendLine("Health Issues:")
                        dolbyEnv.health.issues.forEach { appendLine("  - [${it.severity}] ${it.code}: ${it.details}") }
                    }
                }
            }

            val tm = shellQuote(backend.tinymixPath)
            files["audio_flinger.txt"] = backend.exec("dumpsys media.audio_flinger 2>&1").outputText
            files["audio_policy.txt"] = backend.exec("dumpsys media.audio_policy 2>&1").outputText
            val liveAlsaControls = runCatching { backend.readLiveAlsaControls() }.getOrDefault(emptyList())
            files["tinymix_contents.txt"] = if (liveAlsaControls.isNotEmpty()) {
                buildString {
                    appendLine("# ALSA controls via libalsa_pcm_probe.so (${liveAlsaControls.size} controls)")
                    appendLine("# id\ttype\taccess\tcount\tname\tvalue\tbounds\tenums\ttlv")
                    for (c in liveAlsaControls) {
                        val rw = if (c.isMutableByUserspace) "rw" else "ro"
                        val bounds = if (c.minInt != null && c.maxInt != null) "${c.minInt}..${c.maxInt}" else ""
                        val enums = c.enumOptions.joinToString("|")
                        val tlv = when {
                            c.tlvMinCentibel != null && c.tlvStepCentibel != null ->
                                "SCALE:${c.tlvMinCentibel}:${c.tlvStepCentibel}:${if (c.tlvMuteAtMin) 1 else 0}"
                            c.tlvMinCentibel != null && c.tlvMaxCentibel != null ->
                                "MINMAX:${c.tlvMinCentibel}:${c.tlvMaxCentibel}:${if (c.tlvMuteAtMin) 1 else 0}"
                            else -> ""
                        }
                        appendLine("${c.id}\t${c.type}\t$rw\t${c.valueCount}\t${c.name}\t${c.currentValue}\t$bounds\t$enums\t$tlv")
                    }
                }
            } else {
                backend.exec("$tm -t contents 2>&1 || $tm contents 2>&1").outputText
            }
            files["system_props.txt"] = PropPrivacyFilter.filterGetpropOutput(
                backend.exec("getprop 2>&1").outputText,
            )
            val propTruth = hw.propTruth?.takeIf { it.isComplete }
                ?: runCatching { backend.scanAudioPropTruth(forceRescan = false, cacheOnly = false) }.getOrNull()
            if (propTruth != null) {
                files["overridify_props.tsv"] = PropPrivacyFilter.formatOverridifyTsv(propTruth)
            }
            files["dmesg_audio.txt"] = backend.exec("dmesg 2>/dev/null | grep -iE 'audio|snd|codec|wcd|tas25|tfa|aw88|cs35|dolby'").outputText
            val logcatAudio = backend.exec(
                "logcat -b main -b system -b crash -d 2>/dev/null | " +
                    "grep -iE 'AudioFlinger|AudioPolicy|APM_|AudioService|AudioTrack|audio_hw|audiohal|PAL:|AGM:|acdb|Dolby|Dlb|Spatializer|SoundTrigger|SmartPA|tfa98|aw88|cs35l|tas25|tinymix|NLSound' | " +
                    "tail -n 1500",
            ).outputText
            files["logcat_audio.txt"] = if (logcatAudio.isNotBlank()) {
                logcatAudio
            } else {
                val bufInfo = backend.exec("logcat -g 2>&1").outputText.trim()
                "# No matching audio/HAL/Dolby entries found in current logcat ring buffers.\n" +
                    if (bufInfo.isNotEmpty()) "$bufInfo\n" else ""
            }
            backend.readText("${RootPaths.COMPANION_DIR}/service.sh")?.let { files["service.sh"] = it }
            backend.readText("${RootPaths.COMPANION_DIR}/post-fs-data.sh")?.let { files["post-fs-data.sh"] = it }
            backend.readText(RootPaths.SYSTEM_PROP_FILE)?.let { files["system.prop"] = it }
            backend.readText(RootPaths.JOURNAL_FILE)?.let { files["nlsound_journal.jsonl"] = it }
            backend.readText(RootPaths.WATCHDOG_REPORT_FILE)?.let { files["watchdog_triggered.txt"] = it }

            val usbActive = backend.exists(RootPaths.USB_MIC_STATE_FILE)
            files["usb_mic_status.txt"] = if (usbActive) "USB Mic Fix: ACTIVE\n" else "USB Mic Fix: INACTIVE\n"

            val activeStreams = runCatching { backend.readActiveStreams() }.getOrDefault(emptyList())
            files["alsa_streams.txt"] = if (activeStreams.isEmpty()) {
                "No active ALSA/USB streams\n"
            } else {
                buildString {
                    activeStreams.forEach { s ->
                        appendLine(
                            "${s.source} | card=${s.cardName} | fmt=${s.format} | rate=${s.sampleRate} | ch=${s.channels} | " +
                                "pid=${s.ownerPid ?: "-"} | pkg=${s.ownerPackage.ifBlank { "-" }} | " +
                                "app=${s.ownerApp.ifBlank { "-" }} | directBypass=${s.isDirectBypass}",
                        )
                    }
                }
            }

            writeUltraCompressedZip(localArchive, files)

            val publicDst = PublicStoragePaths.underRoot(
                PublicStoragePaths.discoverEmulatedStorageRoot(backend)
                    ?: RootPaths.PUBLIC_DOWNLOADS_DIR,
                fileName,
            )
            backend.writeBytes(publicDst, localArchive.readBytes(), "0664")

            BuildResult(
                success = true,
                shareableFile = localArchive,
                publicPath = publicDst,
            )
        } catch (t: Throwable) {
            BuildResult(success = false, error = t.message ?: "Failed to create report")
        }
    }

    companion object {
        internal fun writeUltraCompressedZip(target: File, files: Map<String, String>) {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(target), 64 * 1024)).use { zos ->
                zos.setMethod(ZipOutputStream.DEFLATED)
                zos.setLevel(Deflater.BEST_COMPRESSION)
                for ((name, content) in files) {
                    val entry = ZipEntry(name).apply { method = ZipEntry.DEFLATED }
                    zos.putNextEntry(entry)
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
        }
    }
}
