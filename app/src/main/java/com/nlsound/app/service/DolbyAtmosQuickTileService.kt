package com.nlsound.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile for live Dolby Atmos processing toggle (bypass on/off)
 * via the unified UID-0 NLSound Root Service without launching the UI.
 */
class DolbyAtmosQuickTileService : TileService() {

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
                val live = backend.readDolbyLiveState().getOrNull()
                val nextEnabled = !(live?.dapEnabled ?: true)
                backend.setDolbyBypass(bypass = !nextEnabled)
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
            val live = backend.readDolbyLiveState().getOrNull()
            if (live == null) {
                updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.tile_dolby_unavailable))
                return
            }
            val state = if (live.dapEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            val subtitle = if (live.dapEnabled) {
                val profileName = when (live.profileId) {
                    0 -> getString(R.string.dax_profile_dynamic)
                    1 -> getString(R.string.dax_profile_movie)
                    2 -> getString(R.string.dax_profile_music)
                    3 -> getString(R.string.dax_profile_game)
                    4 -> getString(R.string.dax_profile_voice)
                    else -> getString(R.string.state_on)
                }
                profileName
            } else {
                getString(R.string.tile_dolby_bypassed)
            }
            updateTile(state, subtitle)
        } finally {
            backend.release()
        }
    }

    private fun updateTile(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = getString(R.string.tile_dolby_label)
        tile.subtitle = subtitle
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
