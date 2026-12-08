package com.nlsound.app

import android.content.Context
import android.content.SharedPreferences
import com.nlsound.app.core.diagnostics.DiagnosticsCollector
import com.nlsound.app.core.diagnostics.SupportPackBuilder
import com.nlsound.app.core.engine.CompanionModuleManager
import com.nlsound.app.core.engine.PatchPlanner
import com.nlsound.app.core.hardware.DeviceProfileRepository
import com.nlsound.app.core.hardware.HardwareScanner
import com.nlsound.app.core.network.GitHubAssetFetcher
import com.nlsound.app.core.rollback.AuditDatabase
import com.nlsound.app.core.rollback.BaselineStore
import com.nlsound.app.core.rollback.PublicBackupManager
import com.nlsound.app.core.rollback.RollbackCoordinator
import com.nlsound.app.core.rollback.TransactionExecutor
import com.nlsound.app.core.root.DemoRootShell
import com.nlsound.app.core.root.LibSuRootShell
import com.nlsound.app.core.root.RootEnvironmentDetector

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val prefs: SharedPreferences = appContext.getSharedPreferences("nlsound_prefs", Context.MODE_PRIVATE)
    val auditDb: AuditDatabase = AuditDatabase.create(appContext)
    val auditDao = auditDb.auditDao()

    val rootDetector = RootEnvironmentDetector()
    val liveShell = LibSuRootShell(appContext)
    val demoShell = DemoRootShell()

    val profileRepository = DeviceProfileRepository(appContext)
    val hardwareScanner = HardwareScanner(profileRepository)
    val baselineStore = BaselineStore()
    val publicBackupManager = PublicBackupManager(baselineStore = baselineStore)
    val companionManager = CompanionModuleManager()
    val patchPlanner = PatchPlanner(baselineStore = baselineStore)
    val transactionExecutor = TransactionExecutor(
        auditDao = auditDao,
        baselineStore = baselineStore,
        companionManager = companionManager,
    )
    val rollbackCoordinator = RollbackCoordinator(
        auditDao = auditDao,
        planner = patchPlanner,
        executor = transactionExecutor,
        baselineStore = baselineStore,
        companionManager = companionManager,
    )
    val diagnosticsCollector = DiagnosticsCollector()
    val supportPackBuilder = SupportPackBuilder(appContext)
    val gitHubFetcher = GitHubAssetFetcher()
}
