package com.aakash.nrtoggle

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import rikka.shizuku.Shizuku

/** Quick Settings tile: on = NR only on the Jio SIM, off = 5G/4G/3G/2G auto. */
class NrTileService : TileService() {

    private val main = Handler(Looper.getMainLooper())
    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onBinderDead = Shizuku.OnBinderDeadListener { refresh() }

    override fun onStartListening() {
        super.onStartListening()
        refresh()
        // Shizuku hands its binder over shortly after our process starts; redraw when it lands.
        Shizuku.addBinderReceivedListenerSticky(onBinder, main)
        Shizuku.addBinderDeadListener(onBinderDead, main)
    }

    override fun onStopListening() {
        Shizuku.removeBinderReceivedListener(onBinder)
        Shizuku.removeBinderDeadListener(onBinderDead)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        NrMode.async({
            val before = NrMode.read(this)
            if (before.ready) {
                val error = NrMode.set(before.sim!!, before.nrOnly != true)
                NrMode.read(this) to error
            } else {
                before to null
            }
        }) { (state, error) ->
            when {
                error != null -> toast(error)
                state.ready -> Unit
                // After a reboot: jump straight to Shizuku so it can be started again.
                !state.shizukuRunning -> open(shizukuIntent(this) ?: appIntent())
                state.shizukuAllowed && state.phoneAllowed && state.sim == null -> toast("No Jio SIM found")
                else -> open(appIntent())
            }
            show(state)
        }
    }

    private fun refresh() {
        NrMode.async({ NrMode.read(this) }, ::show)
    }

    private fun show(state: NrState) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_label)
        val (tileState, subtitle) = when {
            !state.shizukuRunning -> Tile.STATE_INACTIVE to "Start Shizuku"
            !state.shizukuAllowed || !state.phoneAllowed -> Tile.STATE_INACTIVE to "Tap to set up"
            state.sim == null -> Tile.STATE_UNAVAILABLE to "No Jio SIM"
            state.nrOnly == null -> Tile.STATE_INACTIVE to "Error, tap for details"
            state.nrOnly == true -> Tile.STATE_ACTIVE to "On"
            else -> Tile.STATE_INACTIVE to "Off (auto)"
        }
        tile.state = tileState
        tile.subtitle = subtitle
        tile.updateTile()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun appIntent() = Intent(this, MainActivity::class.java)

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
