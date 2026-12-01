package app.nocturne.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import app.nocturne.MainActivity
import app.nocturne.NocturneApp
import app.nocturne.R

/** The home-screen widget: the cover and name of the song that is playing, and three buttons. */
class PlayerWidget : AppWidgetProvider() {
    /** What the widget shows. */
    data class Now(val id: String, val title: String, val artist: String, val playing: Boolean, val cover: Bitmap? = null)

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // After a restart of the phone nothing is playing yet: show the song the queue was left on.
        if (now == null) now = PlaybackService.lastPlayed(context)?.let { Now(it.id, it.title, it.artist, false) }
        manager.updateAppWidget(ids, views(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val player = (context.applicationContext as? NocturneApp)?.player ?: return
        when (intent.action) {
            TOGGLE -> player.toggle()
            NEXT -> player.next()
            PREVIOUS -> player.previous()
        }
    }

    companion object {
        private const val TOGGLE = "app.nocturne.widget.TOGGLE"
        private const val NEXT = "app.nocturne.widget.NEXT"
        private const val PREVIOUS = "app.nocturne.widget.PREVIOUS"

        @Volatile var now: Now? = null
            private set

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))

        /** True when the user has put the widget on a home screen. */
        fun placed(context: Context): Boolean = runCatching { ids(context).isNotEmpty() }.getOrDefault(false)

        /** Redraws every copy of the widget with [state]. */
        fun show(context: Context, state: Now?) {
            now = state
            runCatching {
                val ids = ids(context)
                if (ids.isNotEmpty()) AppWidgetManager.getInstance(context).updateAppWidget(ids, views(context))
            }
        }

        private fun press(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, PlayerWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun views(context: Context): RemoteViews {
            val state = now
            val open = PendingIntent.getActivity(
                context, 1,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_PLAYER, state != null)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.widget_title, state?.title ?: context.getString(R.string.app_name))
                setTextViewText(R.id.widget_artist, state?.artist ?: context.getString(R.string.widget_idle))
                setImageViewResource(R.id.widget_play, if (state?.playing == true) R.drawable.ic_w_pause else R.drawable.ic_w_play)
                val cover = state?.cover
                if (cover != null) setImageViewBitmap(R.id.widget_cover, cover) else setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher)
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_play, press(context, TOGGLE))
                setOnClickPendingIntent(R.id.widget_next, press(context, NEXT))
                setOnClickPendingIntent(R.id.widget_prev, press(context, PREVIOUS))
            }
        }

        /** A small square copy of [source] with rounded corners, light enough to hand to the launcher. */
        fun tile(source: Bitmap, side: Int = 168): Bitmap {
            val edge = minOf(source.width, source.height)
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = side.toFloat() / edge
            shader.setLocalMatrix(android.graphics.Matrix().apply {
                setTranslate(-(source.width - edge) / 2f, -(source.height - edge) / 2f)
                postScale(scale, scale)
            })
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
            Canvas(out).drawRoundRect(RectF(0f, 0f, side.toFloat(), side.toFloat()), side * 0.22f, side * 0.22f, paint)
            return out
        }
    }
}
