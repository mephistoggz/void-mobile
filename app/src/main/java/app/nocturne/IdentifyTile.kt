package app.nocturne

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

class IdentifyTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            val title = getString(R.string.tile_title)
            if (label?.toString() != title) {
                label = title
                updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { open() } else open()
    }

    @Suppress("DEPRECATION")
    private fun open() {
        val key = UUID.randomUUID().toString()
        pending.set(key)
        val intent = Intent(this, MainActivity::class.java).putExtra(EXTRA, key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(
            this, 947, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else startActivityAndCollapse(intent)
    }

    companion object {
        private const val EXTRA = "app.nocturne.TILE_IDENTIFY"
        private val pending = AtomicReference<String?>()
        fun consume(intent: Intent): Boolean {
            val token = pending.get() ?: return false
            return token == intent.getStringExtra(EXTRA) && pending.compareAndSet(token, null)
        }
    }
}
