package com.nlsound.app

import android.content.Context
import android.os.Build
import com.nlsound.app.core.rollback.AuditDatabase
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.app.core.telemetry.AptabaseConfig
import com.nlsound.app.core.telemetry.AptabaseEnvironment
import com.nlsound.app.core.telemetry.AptabaseTelemetryClient
import com.nlsound.app.core.telemetry.HttpUrlConnectionAptabaseTransport
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.root.AcdbRecipeStore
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
import java.util.Locale

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
    val telemetry: AptabaseTelemetryClient = run {
        val prefs = appContext.getSharedPreferences(AppPreferences.MAIN_PREFS, Context.MODE_PRIVATE)
        val onboardingCompleted = prefs.getBoolean("onboarding_completed", false)
        val telemetryDecided = prefs.getBoolean(AppPreferences.KEY_TELEMETRY_DECIDED, onboardingCompleted)
        // Strictly opt-in (OFF by default) per community policy.
        val telemetryOptIn = prefs.getBoolean(AppPreferences.KEY_TELEMETRY_ENABLED, false)
        AptabaseTelemetryClient(
            config = AptabaseConfig(
                appKey = BuildConfig.APTABASE_APP_KEY,
                customHost = BuildConfig.APTABASE_HOST,
            ),
            environment = AptabaseEnvironment(
                isDebug = BuildConfig.DEBUG,
                osVersion = Build.VERSION.RELEASE.orEmpty(),
                localeProvider = { Locale.getDefault().toLanguageTag() },
                appVersion = BuildConfig.VERSION_NAME,
                appBuildNumber = BuildConfig.VERSION_CODE.toString(),
                deviceModel = Build.MODEL.orEmpty(),
            ),
            transport = HttpUrlConnectionAptabaseTransport(
                userAgent = "NLSound-Android/${BuildConfig.VERSION_NAME}",
                isDebug = BuildConfig.DEBUG,
            ),
            // On a clean cold start, defer sending until the user reviews the telemetry notice step.
            initialEnabled = telemetryDecided && telemetryOptIn,
        )
    }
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
    val acdbRecipeStore = AcdbRecipeStore()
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
