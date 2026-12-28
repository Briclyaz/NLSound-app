package com.nlsound.core.root

import android.content.Context
import com.nlsound.core.audio.DeviceHardwareProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin diagnostic support pack builder (works in both Root and Demo modes without shelling out to `tar`).
 */
class SupportPackBuilder(
    private val context: Context,
    private val json: Json = Json { prettyPrint = true; encodeDefaults = true },
) {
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
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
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
            files["tinymix_contents.txt"] = backend.exec("$tm -t contents 2>&1 || $tm contents 2>&1").outputText
            files["system_props.txt"] = backend.exec("getprop 2>&1").outputText
            files["dmesg_audio.txt"] = backend.exec("dmesg 2>/dev/null | grep -iE 'audio|snd|codec|wcd|tas25|tfa|aw88|cs35|dolby'").outputText
            files["logcat_audio.txt"] = backend.exec("logcat -d -s AudioFlinger:V AudioPolicyManager:V DlbDlbBufferAdapter:V 2>&1").outputText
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

            ZipOutputStream(FileOutputStream(localArchive)).use { zos ->
                for ((name, content) in files) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }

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
}
