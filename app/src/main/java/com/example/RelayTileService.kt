package com.example

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings tile allowing one-tap pause/resume of the NavBridge relay
 * directly from the Honor MagicOS control center while driving.
 */
class RelayTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        BridgeStore.init(this)
        updateTileUi(BridgeStore.config.value.relayEnabled)
    }

    override fun onClick() {
        super.onClick()
        BridgeStore.init(this)
        val nextEnabled = !BridgeStore.config.value.relayEnabled
        BridgeStore.setRelayEnabled(nextEnabled)
        if (!nextEnabled) {
            NavNotifier.cancelActiveCue(this)
            BridgeStore.clearPreview()
        }
        updateTileUi(nextEnabled)
    }

    private fun updateTileUi(enabled: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_relay_label)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (enabled) R.string.tile_state_active else R.string.tile_state_paused
            )
        }
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, RelayTileService::class.java)
                )
            }
        }
    }
}
