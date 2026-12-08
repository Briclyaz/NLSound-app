package com.nlsound.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import com.nlsound.app.core.engine.PatchPlanner
import com.nlsound.app.core.rollback.TransactionTrigger
import com.nlsound.app.core.root.RootPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android 13+ Quick Settings Tile for toggling USB DAC microphone routing
 * (Phone built-in mic vs USB headset mic), fully logged in the NLSound audit journal.
 */
class UsbMicQuickTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            refreshTile()
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val container = (application as? NLSoundApplication)?.container ?: return@launch
            if (!container.rootDetector.checkRootGranted()) {
                updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.root_required_title))
                return@launch
            }
            val shell = container.liveShell
            val hw = container.hardwareScanner.scan(shell)
            val catalog = container.profileRepository.loadProfiles()
            val currentConfig = container.transactionExecutor.loadActiveConfig(shell)
            val nextEnabled = !currentConfig.usbDacMicFix
            val targetConfig = currentConfig.copy(usbDacMicFix = nextEnabled)

            val plan = PatchPlanner().buildPlan(shell, hw, catalog, currentConfig, targetConfig)
            container.transactionExecutor.execute(
                shell = shell,
                plan = plan,
                trigger = TransactionTrigger.USB_MIC_TILE,
                summary = if (nextEnabled) "USB DAC mic fix: ON (phone mic)" else "USB DAC mic fix: OFF (USB mic)",
                hotRestartAudio = true,
            )
            refreshTile()
        }
    }

    private suspend fun refreshTile() {
        val container = (application as? NLSoundApplication)?.container ?: return
        val granted = container.rootDetector.checkRootGranted()
        if (!granted) {
            updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.root_required_title))
            return
        }
        val active = container.liveShell.exists(RootPaths.USB_MIC_STATE_FILE)
        val state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val subtitle = getString(if (active) R.string.tile_usb_mic_phone else R.string.tile_usb_mic_headset)
        updateTile(state, subtitle)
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
