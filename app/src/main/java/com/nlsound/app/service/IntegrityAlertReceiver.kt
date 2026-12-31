package com.nlsound.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nlsound.app.NLSoundApplication
import com.nlsound.core.root.IntegrityStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives post-boot Integrity Guard alerts:
 * 1. Direct broadcast from `service.sh` (`ACTION_INTEGRITY_BOOT_ALERT`) — works even on OEM ROMs
 *    that restrict standard `BOOT_COMPLETED` auto-start (HyperOS / ColorOS).
 * 2. Standard `BOOT_COMPLETED` fallback — catches cases where `nlsound_engine` itself was externally
 *    disabled or deleted before boot (so `service.sh` could not execute).
 */
class IntegrityAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (!IntegrityNotificationHelper.isEnabled(context)) return

        when (action) {
            IntegrityNotificationHelper.ACTION_INTEGRITY_BOOT_ALERT -> {
                val count = intent.getIntExtra("mismatch_count", 0)
                val pendingResult: PendingResult? = goAsync()
                verifyAndNotifyAsync(context.applicationContext, fallbackCount = count, pendingResult = pendingResult)
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                val pendingResult: PendingResult? = goAsync()
                verifyAndNotifyAsync(context.applicationContext, fallbackCount = 0, pendingResult = pendingResult)
            }
        }
    }

    companion object {
        private const val BROADCAST_TIMEOUT_MS = 8_500L

        internal fun verifyAndNotifyAsync(
            appContext: Context,
            fallbackCount: Int,
            pendingResult: PendingResult?,
        ) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope.launch {
                val app = appContext as? NLSoundApplication
                val backend = app?.container?.createRealBackend()
                try {
                    if (app == null || backend == null) {
                        if (fallbackCount > 0) IntegrityNotificationHelper.postTamperAlert(appContext, fallbackCount)
                        return@launch
                    }
                    val _ = withTimeoutOrNull(BROADCAST_TIMEOUT_MS) {
                        val rootStatus = backend.detectRootStatus()
                        if (!rootStatus.isRootGranted) return@withTimeoutOrNull

                        val guard = app.container.integrityGuard
                        val activeCfg = app.container.transactionExecutor.loadActiveConfig(backend)
                        val manifest = guard.loadManifest(backend)
                        val probe = backend.collectIntegrityProbe(
                            targetPaths = manifest.managedTargets.map { it.targetPath },
                            managedPropKeys = manifest.managedProps.keys.toList(),
                            checkOemStock = false,
                        )
                        val cachedTruth = try {
                            backend.scanAudioPropTruth(forceRescan = false, cacheOnly = true)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            null
                        }
                        val report = guard.verify(
                            backend = backend,
                            activeConfig = activeCfg,
                            probe = probe,
                            propTruth = cachedTruth,
                        )
                        if (report.hasAlert) {
                            IntegrityNotificationHelper.postTamperAlert(
                                context = appContext,
                                mismatchCount = report.totalActiveIssueCount.coerceAtLeast(fallbackCount),
                            )
                        } else if (report.status == IntegrityStatus.HEALTHY || report.status == IntegrityStatus.IDLE) {
                            IntegrityNotificationHelper.cancelAlert(appContext)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (fallbackCount > 0) {
                        IntegrityNotificationHelper.postTamperAlert(appContext, fallbackCount)
                    }
                } finally {
                    backend?.release()
                    val _ = runCatching { pendingResult?.finish() }
                    scope.cancel()
                }
            }
        }
    }
}
