package com.nlsound.app.service

import android.service.quicksettings.Tile
import com.nlsound.app.AppContainer
import com.nlsound.app.R
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.root.RootBackend
import com.nlsound.core.root.RootPaths

/**
 * Quick Settings Tile for toggling USB DAC microphone routing
 * (Phone built-in mic vs USB headset mic), logged in the unified NLSound 2.0 audit journal.
 */
class UsbMicQuickTileService : NlSoundQuickTileService() {

    override val tileLabelRes = R.string.tile_usb_mic_label

    override suspend fun onTileClicked(backend: RootBackend, container: AppContainer) {
        val hw = backend.scanHardwareProfile()
        val mountEnv = backend.detectMountEnvironment()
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
            mountEnv = mountEnv,
        )
        container.transactionExecutor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.USB_MIC_TILE,
            summary = getString(if (nextEnabled) R.string.tile_usb_mic_phone else R.string.tile_usb_mic_headset),
            hotRestartAudio = mountEnv.supportsHotApplyXml || mountEnv.allowsLiveBindMount,
        )
    }

    override suspend fun refreshTileState(backend: RootBackend): QuickTileState {
        val active = backend.exists(RootPaths.USB_MIC_STATE_FILE)
        val state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val subtitle = getString(if (active) R.string.tile_usb_mic_phone else R.string.tile_usb_mic_headset)
        return QuickTileState(state, subtitle)
    }
}
