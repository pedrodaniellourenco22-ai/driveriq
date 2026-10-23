package pt.driveriq.advisor

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick settings button (the panel pulled down from the top) to switch DriverIQ on and off. */
class SwitchTile : TileService() {
    override fun onStartListening() = paint()

    override fun onClick() {
        val prefs = Prefs(this)
        prefs.enabled = !prefs.enabled
        if (!prefs.enabled) OfferReaderService.instance?.hideCard()
        paint()
    }

    private fun paint() {
        val tile = qsTile ?: return
        val on = Prefs(this).enabled
        tile.label = "DriverIQ"
        if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = if (on) "Ligado" else "Desligado"
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
