package com.nlsound.app.service

import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nlsound.app.AppContainer
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.R
import com.nlsound.app.withIsolatedAppLocale
import com.nlsound.core.root.RootBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

data class QuickTileState(
    val state: Int,
    val subtitle: String,
)

/**
 * Shared Quick Settings tile lifecycle: background scope, root-gate handling,
 * backend creation/release, refresh and tile update. Subclasses only supply the
 * tile label, click mutation and state snapshot.
 */
abstract class NlSoundQuickTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    protected abstract val tileLabelRes: Int

    protected abstract suspend fun onTileClicked(backend: RootBackend, container: AppContainer)

    protected abstract suspend fun refreshTileState(backend: RootBackend): QuickTileState

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withIsolatedAppLocale())
    }

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refreshFromApplication() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val container = (application as? NLSoundApplication)?.container ?: return@launch
            val backend = container.createRealBackend()
            try {
                if (!ensureRootAccess(backend)) return@launch
                onTileClicked(backend, container)
                refreshTile(backend)
            } finally {
                backend.release()
            }
        }
    }

    private suspend fun refreshFromApplication() {
        val container = (application as? NLSoundApplication)?.container ?: return
        val backend = container.createRealBackend()
        try {
            if (!ensureRootAccess(backend)) return
            refreshTile(backend)
        } finally {
            backend.release()
        }
    }

    private suspend fun ensureRootAccess(backend: RootBackend): Boolean {
        val status = backend.detectRootStatus()
        if (status.isRootGranted) return true
        updateTile(Tile.STATE_UNAVAILABLE, getString(R.string.root_gate_title))
        return false
    }

    private suspend fun refreshTile(backend: RootBackend) {
        val snapshot = refreshTileState(backend)
        updateTile(snapshot.state, snapshot.subtitle)
    }

    private fun updateTile(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = getString(tileLabelRes)
        tile.subtitle = subtitle
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
