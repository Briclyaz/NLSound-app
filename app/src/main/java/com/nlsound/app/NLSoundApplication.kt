package com.nlsound.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.nlsound.app.core.telemetry.TelemetryCrashReporter
import com.topjohnwu.superuser.Shell

class NLSoundApplication : Application(), ViewModelStoreOwner {

    private val appViewModelStore = ViewModelStore()

    override val viewModelStore: ViewModelStore
        get() = appViewModelStore

    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withIsolatedAppLocale())
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        TelemetryCrashReporter.install(
            filesDir = filesDir,
            appVersion = BuildConfig.VERSION_NAME,
            appBuildNumber = BuildConfig.VERSION_CODE.toString(),
        )
        TelemetryCrashReporter.dispatchPendingCrashIfAny(
            filesDir = filesDir,
            tracker = container.telemetry,
        )
    }

    companion object {
        init {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .setTimeout(15L),
            )
        }
    }
}
