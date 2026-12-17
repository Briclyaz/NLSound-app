package com.nlsound.app.service

import android.service.quicksettings.Tile
import com.nlsound.app.AppContainer
import com.nlsound.app.R
import com.nlsound.core.root.RootBackend

/**
 * Quick Settings Tile for live Dolby Atmos processing toggle (bypass on/off)
 * via the unified UID-0 NLSound Root Service without launching the UI.
 */
class DolbyAtmosQuickTileService : NlSoundQuickTileService() {

    override val tileLabelRes = R.string.tile_dolby_label

    override suspend fun onTileClicked(backend: RootBackend, container: AppContainer) {
        val live = backend.readDolbyLiveState().getOrNull()
        val nextEnabled = !(live?.dapEnabled ?: true)
        backend.setDolbyBypass(bypass = !nextEnabled)
    }

    override suspend fun refreshTileState(backend: RootBackend): QuickTileState {
        val live = backend.readDolbyLiveState().getOrNull()
            ?: return QuickTileState(Tile.STATE_UNAVAILABLE, getString(R.string.tile_dolby_unavailable))
        val state = if (live.dapEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val subtitle = if (live.dapEnabled) {
            when (live.profileId) {
                0 -> getString(R.string.dax_profile_dynamic)
                1 -> getString(R.string.dax_profile_movie)
                2 -> getString(R.string.dax_profile_music)
                3 -> getString(R.string.dax_profile_game)
                4 -> getString(R.string.dax_profile_voice)
                else -> getString(R.string.state_on)
            }
        } else {
            getString(R.string.tile_dolby_bypassed)
        }
        return QuickTileState(state, subtitle)
    }
}
