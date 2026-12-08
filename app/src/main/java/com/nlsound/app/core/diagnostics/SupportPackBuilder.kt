package com.nlsound.app.core.diagnostics

import android.content.Context
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    suspend fun build(shell: RootShell, hw: DeviceHardwareProfile): BuildResult =
        withContext(Dispatchers.IO) {
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "NLSound_Report_$ts.tar.gz"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val stageDir = File(context.cacheDir, "report_stage_$ts").apply { mkdirs() }
            val localArchive = File(exportDir, fileName)

            try {
                File(stageDir, "hardware_profile.json").writeText(
                    json.encodeToString(DeviceHardwareProfile.serializer(), hw)
                )

                val tm = shellQuote(shell.tinymixPath)
                File(stageDir, "audio_flinger.txt").writeText(
                    shell.exec("dumpsys media.audio_flinger 2>&1").outputText
                )
                File(stageDir, "audio_policy.txt").writeText(
                    shell.exec("dumpsys media.audio_policy 2>&1").outputText
                )
                File(stageDir, "tinymix_contents.txt").writeText(
                    shell.exec("$tm contents 2>&1").outputText
                )
                File(stageDir, "system_props.txt").writeText(
                    shell.exec("getprop 2>&1").outputText
                )
                File(stageDir, "dmesg_audio.txt").writeText(
                    shell.exec("dmesg 2>/dev/null | grep -iE 'audio|snd|codec|wcd|tas25|tfa|aw88|cs35'").outputText
                )
                File(stageDir, "logcat_audio.txt").writeText(
                    shell.exec("logcat -d -s AudioFlinger:V AudioPolicyManager:V 2>&1").outputText
                )

                shell.readText("${RootPaths.COMPANION_DIR}/service.sh")?.let {
                    File(stageDir, "service.sh").writeText(it)
                }
                shell.readText("${RootPaths.COMPANION_DIR}/system.prop")?.let {
                    File(stageDir, "system.prop").writeText(it)
                }
                shell.readText(RootPaths.JOURNAL_FILE)?.let {
                    File(stageDir, "nlsound_journal.jsonl").writeText(it)
                }
                shell.readText(RootPaths.WATCHDOG_REPORT_FILE)?.let {
                    File(stageDir, "watchdog_triggered.txt").writeText(it)
                }

                val usbActive = shell.exists(RootPaths.USB_MIC_STATE_FILE)
                File(stageDir, "usb_mic_status.txt").writeText(
                    if (usbActive) "USB Mic Fix: ACTIVE (Phone Mic)\n" else "USB Mic Fix: INACTIVE (Headset Mic)\n"
                )

                // Pack using system tar (standard on Android 13+ toybox)
                val qArchive = shellQuote(localArchive.absolutePath)
                val qParent = shellQuote(context.cacheDir.absolutePath)
                val qStageName = shellQuote(stageDir.name)
                val tarRes = shell.exec("tar -czf $qArchive -C $qParent $qStageName 2>&1")

                if (!tarRes.isSuccess || !localArchive.exists() || localArchive.length() == 0L) {
                    return@withContext BuildResult(
                        success = false,
                        error = tarRes.outputText.ifBlank { "tar failed" },
                    )
                }

                // Also copy to /sdcard/Download for easy manual access
                val publicDst = "/sdcard/Download/$fileName"
                if (!shell.isReadOnlyDemo) {
                    shell.exec("cp -f $qArchive ${shellQuote(publicDst)} 2>/dev/null || true")
                }

                BuildResult(
                    success = true,
                    shareableFile = localArchive,
                    publicPath = if (shell.isReadOnlyDemo) localArchive.absolutePath else publicDst,
                )
            } catch (t: Throwable) {
                BuildResult(success = false, error = t.message ?: "Failed to create report")
            } finally {
                stageDir.deleteRecursively()
            }
        }
}
