package com.nlsound.app.core.root

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootPaths {
    const val COMPANION_MODULE_ID = "nlsound_engine"
    const val COMPANION_DIR = "/data/adb/modules/$COMPANION_MODULE_ID"
    const val LEGACY_MODULE_DIR = "/data/adb/modules/NLSound"
    const val STATE_DIR = "/data/adb/nlsound_state"
    const val ORIGINALS_DIR = "$STATE_DIR/originals"
    const val JOURNAL_FILE = "$STATE_DIR/journal.jsonl"
    const val BOOT_ATTEMPTS_FILE = "$STATE_DIR/boot_attempts"
    const val WATCHDOG_REPORT_FILE = "$STATE_DIR/watchdog_triggered.txt"
    const val ACTIVE_CONFIG_FILE = "$STATE_DIR/active_config.json"
    const val BASELINE_META_FILE = "$STATE_DIR/baseline_meta.json"
    const val USB_MIC_STATE_FILE = "$COMPANION_DIR/.usb_mic_fix_active"
    const val USB_MIC_MOUNTS_FILE = "$COMPANION_DIR/.usb_mic_mounts"
}

class RootEnvironmentDetector {

    suspend fun checkRootGranted(): Boolean = withContext(Dispatchers.IO) {
        try {
            val shell = Shell.getShell()
            shell.isRoot
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun inspect(shell: RootShell): RootEnvironment {
        if (shell.isReadOnlyDemo) {
            return RootEnvironment(
                isRootGranted = false,
                isDemoMode = true,
                managerType = RootManagerType.NONE,
                managerVersion = "Preview",
                tinymixBin = shell.tinymixPath,
                companionStatus = CompanionModuleStatus.NOT_INSTALLED,
            )
        }

        val (managerType, managerVersion) = detectManager(shell)
        val resetprop = shell.exec("command -v resetprop 2>/dev/null").stdout.firstOrNull()?.trim()
            .takeUnless { it.isNullOrBlank() } ?: "resetprop"

        val watchdogReport = if (shell.exists(RootPaths.WATCHDOG_REPORT_FILE)) {
            shell.readText(RootPaths.WATCHDOG_REPORT_FILE)?.trim()
        } else {
            null
        }

        val companionStatus = when {
            !shell.exists("${RootPaths.COMPANION_DIR}/module.prop") -> CompanionModuleStatus.NOT_INSTALLED
            watchdogReport != null && shell.exists("${RootPaths.COMPANION_DIR}/disable") ->
                CompanionModuleStatus.WATCHDOG_DISABLED
            shell.exists("${RootPaths.COMPANION_DIR}/disable") -> CompanionModuleStatus.DISABLED
            else -> CompanionModuleStatus.ACTIVE
        }

        val legacyPresent = shell.exists("${RootPaths.LEGACY_MODULE_DIR}/module.prop")
        val legacyEnabled = legacyPresent && !shell.exists("${RootPaths.LEGACY_MODULE_DIR}/disable")
        val legacySettings = if (shell.exists("${RootPaths.LEGACY_MODULE_DIR}/settings.nls")) {
            "${RootPaths.LEGACY_MODULE_DIR}/settings.nls"
        } else {
            null
        }

        return RootEnvironment(
            isRootGranted = true,
            isDemoMode = false,
            managerType = managerType,
            managerVersion = managerVersion,
            resetpropBin = resetprop,
            tinymixBin = shell.tinymixPath,
            companionStatus = companionStatus,
            legacyModulePresent = legacyPresent,
            legacyModuleEnabled = legacyEnabled,
            legacySettingsPath = legacySettings,
            watchdogReport = watchdogReport,
        )
    }

    private suspend fun detectManager(shell: RootShell): Pair<RootManagerType, String> {
        val ap = shell.exec("/data/adb/ap/bin/apd -V 2>/dev/null")
        if (ap.isSuccess && ap.outputText.isNotBlank()) {
            return RootManagerType.APATCH to ap.outputText.trim()
        }

        val ksu = shell.exec("/data/adb/ksu/bin/ksud -V 2>/dev/null")
        if (ksu.isSuccess && ksu.outputText.isNotBlank()) {
            val ver = ksu.outputText.trim()
            val type = if (ver.contains("next", ignoreCase = true) ||
                shell.exists("/data/adb/ksu/bin/ksud_next")
            ) {
                RootManagerType.KERNELSU_NEXT
            } else {
                RootManagerType.KERNELSU
            }
            return type to ver
        }

        val magisk = shell.exec("magisk -v 2>/dev/null")
        if (magisk.isSuccess && magisk.outputText.isNotBlank()) {
            return RootManagerType.MAGISK to magisk.outputText.trim()
        }

        val suVer = shell.exec("su -v 2>/dev/null").outputText.trim()
        return RootManagerType.UNKNOWN_SU to suVer.ifBlank { "su" }
    }
}
