package com.nlsound.app.core.root

import kotlinx.serialization.Serializable

data class ShellResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String> = emptyList(),
) {
    val isSuccess: Boolean get() = exitCode == 0
    val outputText: String get() = stdout.joinToString("\n")
    val errorText: String get() = stderr.joinToString("\n")
}

@Serializable
enum class RootManagerType {
    MAGISK,
    KERNELSU,
    KERNELSU_NEXT,
    APATCH,
    UNKNOWN_SU,
    NONE,
}

@Serializable
enum class CompanionModuleStatus {
    NOT_INSTALLED,
    ACTIVE,
    DISABLED,
    WATCHDOG_DISABLED,
}

@Serializable
data class RootEnvironment(
    val isRootGranted: Boolean,
    val isDemoMode: Boolean = false,
    val managerType: RootManagerType = RootManagerType.NONE,
    val managerVersion: String = "",
    val resetpropBin: String = "resetprop",
    val tinymixBin: String = "",
    val companionStatus: CompanionModuleStatus = CompanionModuleStatus.NOT_INSTALLED,
    val legacyModulePresent: Boolean = false,
    val legacyModuleEnabled: Boolean = false,
    val legacySettingsPath: String? = null,
    val watchdogReport: String? = null,
)
