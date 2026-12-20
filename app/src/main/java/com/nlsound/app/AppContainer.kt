package com.nlsound.app

import android.content.Context
import com.nlsound.app.core.rollback.AuditDatabase
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.root.AcdbRemoteConfig
import com.nlsound.core.root.AuditTransactionRecorder
import com.nlsound.core.root.BaselineStore
import com.nlsound.core.root.GitHubAcdbFetcher
import com.nlsound.core.root.IntegrityGuardEngine
import com.nlsound.core.root.PublicBackupManager
import com.nlsound.core.root.RealRootBackend
import com.nlsound.core.root.RollbackCoordinator
import com.nlsound.core.root.RootBackend
import com.nlsound.core.root.SupportPackBuilder
import com.nlsound.core.root.TransactionExecutor
import com.nlsound.core.root.UnifiedCompanionModuleManager

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val auditDb: AuditDatabase = AuditDatabase.create(appContext)
    val auditDao = auditDb.auditDao()

    val auditRecorder = AuditTransactionRecorder { detail ->
        auditDao.insert(AuditMapper.toEntity(detail))
    }

    val companionManager = UnifiedCompanionModuleManager(
        appVersionName = BuildConfig.VERSION_NAME,
        appVersionCode = BuildConfig.VERSION_CODE,
        appPackageId = BuildConfig.APPLICATION_ID,
    )
    val baselineStore = BaselineStore()
    val integrityGuard = IntegrityGuardEngine()
    val publicBackupManager = PublicBackupManager(baselineStore)
    val patchPlanner = PatchPlanner()
    val transactionExecutor = TransactionExecutor(
        auditRecorder = auditRecorder,
        baselineStore = baselineStore,
        companionManager = companionManager,
        integrityGuard = integrityGuard,
    )
    val rollbackCoordinator = RollbackCoordinator(
        auditRecorder = auditRecorder,
        planner = patchPlanner,
        executor = transactionExecutor,
        baselineStore = baselineStore,
        companionManager = companionManager,
    )
    val acdbFetcher = GitHubAcdbFetcher(
        remoteConfig = AcdbRemoteConfig(
            userAgent = "NLSound-Android/${BuildConfig.VERSION_NAME}",
        ),
    )
    val supportPackBuilder = SupportPackBuilder(appContext)

    fun createRealBackend(): RootBackend = RealRootBackend(appContext)
}
