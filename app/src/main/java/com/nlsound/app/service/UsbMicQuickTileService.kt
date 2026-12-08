package com.nlsound.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.root.RootPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile for toggling USB DAC microphone routing
 * (Phone built-in mic vs USB headset mic), logged in the unified NLSound 2.0 audit journal.
 */
class UsbMicQuickTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refreshTile() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val container = (application as? NLSoundApplication)?.container ?: return@launch
            val backend = container.createRealBackend()
            try {
                val status = backend.detectRootStatus()
                if (!status.isRootGranted) {
                    updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.root_gate_title))
                    return@launch
                }
                val hw = backend.scanHardwareProfile()
                val currentConfig = container.transactionExecutor.loadActiveConfig(backend)
                val nextEnabled = !currentConfig.usbDacMicFix
                val targetConfig = currentConfig.copy(usbDacMicFix = nextEnabled)
                val meta = container.baselineStore.loadMeta(backend)

                val plan = container.patchPlanner.buildPlan(
                    hw = hw,
                    previousConfig = currentConfig,
                    targetConfig = targetConfig,
                    baselineMeta = meta,
                    expertMode = false,
                    stockReader = { path ->
                        container.baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false)
                    },
                )
                container.transactionExecutor.execute(
                    backend = backend,
                    plan = plan,
                    trigger = TransactionTrigger.USB_MIC_TILE,
                    summary = getString(if (nextEnabled) R.string.tile_usb_mic_phone else R.string.tile_usb_mic_headset),
                    hotRestartAudio = true,
                )
                refreshTile()
            } finally {
                backend.release()
            }
        }
    }

    private suspend fun refreshTile() {
        val container = (application as? NLSoundApplication)?.container ?: return
        val backend = container.createRealBackend()
        try {
            val status = backend.detectRootStatus()
            if (!status.isRootGranted) {
                updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.root_gate_title))
                return
            }
            val active = backend.exists(RootPaths.USB_MIC_STATE_FILE)
            val state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            val subtitle = getString(if (active) R.string.tile_usb_mic_phone else R.string.tile_usb_mic_headset)
            updateTile(state, subtitle)
        } finally {
            backend.release()
        }
    }

    private fun updateTile(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = getString(R.string.tile_usb_mic_label)
        tile.subtitle = subtitle
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
