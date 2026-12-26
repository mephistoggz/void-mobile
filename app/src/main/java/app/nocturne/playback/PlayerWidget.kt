package app.nocturne.playback

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import app.nocturne.MainActivity
import app.nocturne.NocturneApp
import app.nocturne.R
import app.nocturne.data.Track
import app.nocturne.data.stamp
import app.nocturne.net.Lyrics
import kotlinx.coroutines.*

class MiniWidget : PlayerWidget()
class CoverWidget : PlayerWidget()
class DotWidget : PlayerWidget()
class WideWidget : PlayerWidget()
class SquareWidget : PlayerWidget()
class PortraitWidget : PlayerWidget()

class AuraWidget : PlayerWidget()
class TowerWidget : PlayerWidget()
class PanoramaWidget : PlayerWidget()
class VinylWidget : PlayerWidget()

open class PlayerWidget : AppWidgetProvider() {
    data class Now(val id: String, val title: String, val artist: String, val playing: Boolean,
        val cover: Bitmap? = null, val position: Long = 0, val duration: Long = 0, val track: Track? = null,
        val next: List<Track> = emptyList())

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (now == null) now = PlaybackService.lastPlayed(context)?.let {
            Now(it.id, it.title, it.artist, false, duration = (it.duration * 1000).toLong(), track = it)
        }
        ids.forEach { update(context, manager, it) }
    }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, options: Bundle) =
        update(c, m, id)
    override fun onDeleted(c: Context, ids: IntArray) {
        ids.forEach { modes.remove(it); mixes.remove(it)?.task?.cancel() }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? NocturneApp ?: return
        val id = intent.getIntExtra("widget", -1)
        if (id < 0) return
        val manager = AppWidgetManager.getInstance(context)
        val state = now
        val action = intent.action?.removePrefix(PREFIX) ?: return
        when (action) {
            "toggle" -> app.player.toggle()
            "next" -> app.player.next()
            "prev" -> app.player.previous()
            "heart" -> state?.track?.let { app.account.like(it, app.library.toggleFavorite(it)); show(app, state) }
            "mode","queue","close" -> {
                modes[id] = when (action) {
                    "queue" -> 2
                    "close" -> 0
                    else -> ((modes[id] ?: 0) + 1) % 5
                }
                update(app, manager, id)
            }
            "row0","row1","row2","remove0","remove1","remove2" -> {
                val song = state?.next?.getOrNull(action.last().digitToInt()) ?: return
                if (state.id != intent.getStringExtra("track")) return
                if (action.startsWith("remove")) app.player.removeUpcoming(song.id) else app.player.jumpId(song.id)
            }
            "radio" -> {
                val m = mixes[id] ?: return
                if (m.results.isNotEmpty()) app.player.play(m.results)
                else if (m.task?.isActive != true) { m.task = null; update(app,manager,id) }
            }
            else -> if (action.startsWith("step") && action.length == 6) {
                val m = mixes.getOrPut(id) { Mix() }
                val k = action[4].digitToInt()
                m.values[k] = action[5].digitToInt()
                m.task?.cancel()
                m.task = null
                m.results = emptyList()
                update(app,manager,id)
            }
        }
    }

    companion object {
        private const val PREFIX = "app.nocturne.widget."
        internal val types = listOf(DotWidget::class.java, MiniWidget::class.java, PlayerWidget::class.java,
            CoverWidget::class.java, WideWidget::class.java, SquareWidget::class.java, PortraitWidget::class.java,
            AuraWidget::class.java, TowerWidget::class.java, PanoramaWidget::class.java, VinylWidget::class.java)
        internal val presets = listOf(R.layout.widget_dot, R.layout.widget_mini, R.layout.widget_player,
            R.layout.widget_cover,R.layout.widget_wide,R.layout.widget_square,R.layout.widget_portrait,
            R.layout.widget_aura,R.layout.widget_tower,R.layout.widget_panorama,R.layout.widget_vinyl)
        internal val measures = listOf(54 to 54,128 to 54,284 to 54,130 to 130,284 to 130,
            250 to 250,208 to 302,194 to 194,140 to 304,284 to 130,194 to 194)
        private val panels = listOf(0,R.layout.widget_lyrics,R.layout.widget_queue,R.layout.widget_share,R.layout.widget_mix)
        private val modes = mutableMapOf<Int, Int>()
        private var lines: List<Lyrics.Line>? = null
        private var lyricJob: Job? = null
        private class Mix {
            val values = intArrayOf(2,2,2)
            var results = emptyList<Track>()
            var task: Job? = null
            var pending = false
            fun query(artist: String) = listOf(artist,
                listOf("ambient","soft","groove","energetic","workout")[values[0]],
                listOf("slow","downtempo","midtempo","upbeat","fast")[values[1]],
                listOf("sad","mellow","chill","happy","euphoric")[values[2]]).joinToString(" ")
        }
        private val mixes = mutableMapOf<Int,Mix>()
        @Volatile var now: Now? = null
            private set
        fun placed(context: Context): Boolean = runCatching {
            val m = AppWidgetManager.getInstance(context)
            types.any { m.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
        }.getOrDefault(false)

        fun show(context: Context, state: Now?) {
            if (now?.id != state?.id) {
                lyricJob?.cancel()
                lyricJob = null; lines = null
                mixes.values.forEach { it.task?.cancel(); it.task = null; it.results = emptyList() }
            }
            now = state
            val manager = AppWidgetManager.getInstance(context)
            for (type in types) for (id in manager.getAppWidgetIds(ComponentName(context, type)))
                update(context, manager, id)
        }

        internal fun layoutFor(w: Int, h: Int): Int = when {
            w < 110 -> R.layout.widget_dot
            h < 101 -> if (w < 226) R.layout.widget_mini else R.layout.widget_player
            w > h * 1.28f && w >= 222 -> R.layout.widget_wide
            h >= 220 && w >= 168 -> if (w >= h * .92f) R.layout.widget_square else R.layout.widget_portrait
            else -> R.layout.widget_cover
        }

        private fun update(c: Context, manager: AppWidgetManager, id: Int, partial: Boolean = false) {
            val o = manager.getAppWidgetOptions(id)
            val landscape = c.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val type = manager.getAppWidgetInfo(id)?.provider?.className
            val index = types.indexOfFirst { it.name == type }.coerceAtLeast(0)
            val w = o.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, measures[index].first).coerceAtLeast(40)
            val h = o.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, measures[index].second).coerceAtLeast(40)
            val layout = when {
                index < 7 || minOf(w,h) < 100 -> layoutFor(w,h)
                index == 10 -> R.layout.widget_vinyl
                w > h*1.4f -> R.layout.widget_panorama
                h > w*1.35f -> R.layout.widget_tower
                else -> R.layout.widget_aura
            }
            val mode = if (layout in presets.slice(4..9)) modes[id] ?: 0 else 0
            val app = c.applicationContext as NocturneApp
            val track = now?.track
            if (track != null && mode in listOf(1,3) && lyricJob == null) lyricJob = app.scope.launch {
                yield()
                val result = try { Lyrics.fetch(track, app.http) } catch (_: Exception) { emptyList() }
                if (isActive && now?.id == track.id) { lines = result; show(app, now) }
            }
            if (mode == 4 && track != null) {
                val m = mixes.getOrPut(id) { Mix() }
                if (m.task == null) m.task = app.scope.launch {
                    m.pending = true
                    delay(500)
                    val result = try {
                        withTimeout(10000) { app.innertube.searchSongs(m.query(track.artist)) }
                    } catch (_: Exception) { emptyList() }
                    if (isActive && now?.id == track.id) {
                        m.pending = false
                        m.results = result.filter { it.id != track.id }.take(15)
                        update(app,manager,id)
                    }
                }
            }
            if (!partial) manager.updateAppWidget(id, views(c,layout,id,w,h,mode))
            else {
                if (layout in presets.take(3) || mode == 2 || mode == 4) return
                val rv = RemoteViews(c.packageName, if (mode == 0) layout else panels[mode])
                if (mode == 1 || mode == 3) verse(rv,app,mode)
                if (mode != 3) clock(rv,if (mode == 1) panels[1] else layout)
                manager.partiallyUpdateAppWidget(id,rv)
            }
        }
        fun tick(app: NocturneApp, pos: Long) {
            val state = now ?: return
            now = state.copy(position = pos.coerceAtLeast(0))
            val m = AppWidgetManager.getInstance(app)
            for (type in types) for (id in m.getAppWidgetIds(ComponentName(app, type))) update(app,m,id,true)
        }

        private fun press(c: Context, id: Int, action: String) = PendingIntent.getBroadcast(
            c, id, Intent(c, PlayerWidget::class.java).setAction(PREFIX + action)
                .putExtra("widget",id).putExtra("track", now?.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        internal fun meter(value: Float, arc: Boolean): Bitmap {
            val b = Bitmap.createBitmap(300, if (arc) 78 else 40, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(b)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = if (arc) 2f else 4f; strokeCap = Paint.Cap.ROUND }
            fun y(x: Float) = if (arc) 60f - 48f * (x-150f)*(x-150f)/19600f else 20f
            val at = 10f+280f*value.coerceIn(0f,1f)
            for (x in 10 until 290) {
                pen.color = if (x <= at) Color.WHITE else 0x58ffffff
                canvas.drawLine(x.toFloat(),y(x.toFloat()),x+1f,y(x+1f),pen)
            }
            pen.color = Color.WHITE
            if (arc) canvas.drawLine(at,y(at)-13f,at,y(at)+7f,pen) else canvas.drawCircle(at,20f,9f,pen)
            return b
        }
        private fun clock(v: RemoteViews, layout: Int) {
            val length = now?.duration ?: 0
            val pos = now?.position ?: 0
            val ratio = if (length > 0) (pos.toFloat()/length).coerceIn(0f,1f) else 0f
            if (layout == R.layout.widget_vinyl || layout == R.layout.widget_tower)
                v.setImageViewBitmap(R.id.widget_arc,meter(ratio,true))
            else v.setProgressBar(R.id.widget_progress,1000,(ratio*1000).toInt(),false)
            if (layout in presets.slice(4..6)) {
                v.setTextViewText(R.id.widget_elapsed,stamp(pos / 1000.0))
                v.setTextViewText(R.id.widget_duration,if (length > 0) stamp(length / 1000.0) else "–:–")
            }
        }
        private val rows = listOf(R.id.widget_line0,R.id.widget_line1,R.id.widget_line2)
        internal fun quote(): String {
            val text = lines.orEmpty()
            val i = Lyrics.current(text,(now?.position ?: 0) / 1000.0) ?: 0
            return text.drop(i).map { it.text }.filter { it.isNotBlank() }.take(2).joinToString(" ")
        }
        private fun verse(v: RemoteViews, app: NocturneApp, mode: Int) {
            val text = lines.orEmpty()
            val i = Lyrics.current(text,(now?.position ?: 0) / 1000.0) ?: 0
            val empty = if (lines == null && now?.track != null) "…" else app.strings.noLyrics
            if (mode == 3) v.setTextViewText(R.id.widget_quote,quote().takeIf { it.isNotBlank() }?.let { "“  $it" } ?: empty)
            else for ((n,row) in rows.withIndex()) v.setTextViewText(row,
                if (text.isEmpty() && n == 1) empty else text.getOrNull(i+n-1)?.text.orEmpty())
        }
        private val steps = listOf(
            listOf(R.id.widget_step00,R.id.widget_step01,R.id.widget_step02,R.id.widget_step03,R.id.widget_step04),
            listOf(R.id.widget_step10,R.id.widget_step11,R.id.widget_step12,R.id.widget_step13,R.id.widget_step14),
            listOf(R.id.widget_step20,R.id.widget_step21,R.id.widget_step22,R.id.widget_step23,R.id.widget_step24))
        fun views(context: Context, layout: Int = R.layout.widget_player, id: Int = 0, w: Int = 260, h: Int = 120, mode: Int = 0): RemoteViews {
            val app = context.applicationContext as NocturneApp
            val s = app.strings
            val tr = s.turkish
            val state = now
            val playing = state?.playing == true
            fun open(share: Boolean) = PendingIntent.getActivity(context, if (share) 12 else 11,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.OPEN_PLAYER, state != null)
                    .putExtra("widgetShare",share).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val index = presets.indexOf(layout)
            val aura = index >= 7
            val vinyl = index == 10
            val label = if (playing) s.pause else s.play
            return RemoteViews(context.packageName,if (mode == 0) layout else panels[mode]).apply {
                fun bind(view: Int, action: String) = setOnClickPendingIntent(view,press(context,id,action))
                setImageViewBitmap(R.id.widget_panel,art(context,state?.cover,w,h,mode != 0,aura,vinyl))
                setInt(R.id.widget_panel,"setImageAlpha",app.settings.value.widgetOpacity*255/100)
                setOnClickPendingIntent(R.id.widget_root,open(false))
                if (index >= 2) {
                    setTextViewText(R.id.widget_title, when(mode) {
                        2 -> s.queue
                        4 -> "Mood Mix"
                        else -> state?.title ?: "Void Music"
                    })
                    setTextViewText(R.id.widget_artist,if (mode in listOf(2,4)) state?.title ?: "Void Music" else state?.artist ?: context.getString(R.string.widget_idle))
                }
                if (index in 4..9) bind(R.id.widget_wave,"mode")
                if (mode != 0) bind(R.id.widget_close,"close")
                if (mode == 0 || mode == 1) {
                    val icon = when {
                        aura && mode == 0 -> if (playing) R.drawable.ic_w_darkpause else R.drawable.ic_w_darkplay
                        playing -> R.drawable.ic_w_pause
                        else -> R.drawable.ic_w_play
                    }
                    setImageViewResource(R.id.widget_play,icon)
                    setContentDescription(R.id.widget_play,label)
                    val toggle = if (state == null) open(false) else press(context,id,"toggle")
                    setOnClickPendingIntent(R.id.widget_play,toggle)
                    if (index > 0) { bind(R.id.widget_prev,"prev"); bind(R.id.widget_next,"next") }
                    if (index >= 3) clock(this,if (mode == 1) panels[1] else layout)
                    if (mode == 0 && index in 4..6) {
                        setTextViewText(R.id.widget_verb,label)
                        setOnClickPendingIntent(R.id.widget_action,toggle)
                    }
                    if (mode == 0 && (index in 3..6 || index == 9)) {
                        val liked = state != null && app.library.data.isFavorite(state.id)
                        setImageViewResource(R.id.widget_heart,if (liked) R.drawable.ic_w_liked else R.drawable.ic_w_heart)
                        setContentDescription(R.id.widget_heart,if (liked) s.unfavorite else s.favorite)
                        bind(R.id.widget_heart,"heart")
                    }
                    if (mode == 0 && (index == 4 || index == 9)) bind(R.id.widget_queue,"queue")
                    if (vinyl && android.os.Build.VERSION.SDK_INT >= 31) {
                        val side = minOf(w,h).toFloat()
                        setViewLayoutWidth(R.id.widget_circle,side*.78f,android.util.TypedValue.COMPLEX_UNIT_DIP)
                        setViewLayoutHeight(R.id.widget_circle,side*.88f,android.util.TypedValue.COMPLEX_UNIT_DIP)
                    }
                }
                if (mode == 1 || mode == 3) verse(this,app,mode)
                when (mode) {
                    1 -> rows.forEach { setOnClickPendingIntent(it,open(true)) }
                    2 -> {
                        val remove = listOf(R.id.widget_remove0,R.id.widget_remove1,R.id.widget_remove2)
                        rows.forEachIndexed { n,row ->
                            val t = state?.next?.getOrNull(n)
                            setTextViewText(row,if (t != null) "0${n+1}     ${t.title}   ·   ${t.artist}" else if (n==0) s.queueEmpty else "")
                            setViewVisibility(remove[n],if (t != null) View.VISIBLE else View.GONE)
                            bind(row,"row$n"); bind(remove[n],"remove$n")
                            setContentDescription(remove[n],if (tr) "Sıradan çıkar" else "Remove from queue")
                        }
                    }
                    3 -> {
                        val labels = if (tr) listOf("Hikâye","Bağlantı","Kaydet","Diğer") else listOf("Stories","Copy link","Save","More")
                        setOnClickPendingIntent(R.id.widget_quote,open(true))
                        listOf(R.id.widget_story,R.id.widget_copy,R.id.widget_save,R.id.widget_more).forEachIndexed { n,view ->
                            setTextViewText(view,labels[n])
                            setOnClickPendingIntent(view,PendingIntent.getActivity(context,id,
                                Intent(context,WidgetShareActivity::class.java).setAction("share$n").putExtra("track",state?.id),
                                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                        }
                    }
                    4 -> {
                        val m = mixes[id] ?: Mix()
                        val labels = if (tr) listOf("Enerji","Tempo","Mod") else listOf("Energy","Tempo","Mood")
                        val values = if (tr) listOf(listOf("Dingin","Hafif","Orta","Yüksek","Yoğun"),listOf("Yavaş","Rahat","Orta","Hızlı","Çok hızlı"),listOf("Hüzünlü","Sakin","Rahat","Neşeli","Coşkulu"))
                            else listOf(listOf("Soft","Low","Medium","High","Intense"),listOf("Slow","Easy","Medium","Fast","Rapid"),listOf("Sad","Mellow","Chill","Happy","Euphoric"))
                        for (k in 0..2) {
                            val value = m.values[k]
                            setTextViewText(listOf(R.id.widget_label0,R.id.widget_label1,R.id.widget_label2)[k],labels[k])
                            setTextViewText(listOf(R.id.widget_value0,R.id.widget_value1,R.id.widget_value2)[k],values[k][value])
                            setImageViewBitmap(listOf(R.id.widget_bar0,R.id.widget_bar1,R.id.widget_bar2)[k],meter(value/4f,false))
                            steps[k].forEachIndexed { i,view ->
                                bind(view,"step$k$i")
                                setContentDescription(view,labels[k]+" "+values[k][i])
                            }
                        }
                        setTextViewText(R.id.widget_mixResult,m.results.firstOrNull()?.let { it.title+" · "+it.artist }
                            ?: if (m.pending) "…" else s.retry)
                        bind(R.id.widget_play,"radio"); bind(R.id.widget_mixResult,"radio")
                    }
                }
            }
        }
        private fun art(c: Context, source: Bitmap?, w: Int, h: Int, dark: Boolean, aura: Boolean, vinyl: Boolean): Bitmap {
            val scale = minOf(c.resources.displayMetrics.density, 620f/maxOf(w,h))
            val width = (w*scale).toInt().coerceAtLeast(1)
            val height = (h*scale).toInt().coerceAtLeast(1)
            val image = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            val bounds = RectF(0f,0f,width.toFloat(),height.toFloat())
            val radius = minOf((if (aura) 24 else 32)*scale, minOf(width,height)*.25f)
            canvas.clipPath(Path().apply {
                if (vinyl) addCircle(width*.5f,height*.5f,minOf(width,height)*.5f,Path.Direction.CW)
                else addRoundRect(bounds,radius,radius,Path.Direction.CW)
            })
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (source != null) {
                val factor = maxOf(width.toFloat()/source.width,height.toFloat()/source.height)
                val dx = (width - source.width*factor)/2
                val dy = (height - source.height*factor)/2
                canvas.drawBitmap(source,null,RectF(dx,dy,width-dx,height-dy),paint)
            } else {
                val warm = aura && (vinyl || w > h)
                canvas.drawColor(if (warm) 0xff250d14.toInt() else if (aura) 0xff142920.toInt() else 0xff0b1019.toInt())
                fun light(x:Float,y:Float,sx:Float,sy:Float,color:Int,angle:Float) {
                    canvas.save()
                    canvas.translate(width*x,height*y)
                    canvas.rotate(angle)
                    canvas.scale(width*sx,height*sy)
                    paint.shader = RadialGradient(0f,0f,1f,color,color and 0xffffff,Shader.TileMode.CLAMP)
                    canvas.drawCircle(0f,0f,1f,paint)
                    canvas.restore()
                }
                if (aura) {
                    val main = if (warm) 0xfffa4721.toInt() else 0xff9dbf52.toInt()
                    val high = if (warm) 0xffffc150.toInt() else 0xffe4ff94.toInt()
                    light(.28f,.2f,.94f,.72f,main,-23f)
                    light(.62f,.76f,.7f,.29f,main,-42f)
                    light(.68f,.72f,.35f,.09f,high,-42f)
                    light(.2f,.15f,.6f,.09f,high,-42f)
                    light(.46f,.5f,.52f,.47f,0xf5101110.toInt(),-20f)
                } else {
                    light(.75f,.25f,.62f,.75f,0xff438b8a.toInt(),-24f)
                    light(.54f,.5f,.68f,.32f,0xff84749c.toInt(),-36f)
                    light(.72f,.32f,.61f,.09f,0xffcaafa3.toInt(),-36f)
                    light(.66f,.53f,.53f,.46f,0xff0e1019.toInt(),-36f)
                }
            }
            val top = if (dark) 0xa4000000.toInt() else if (h < 101) 0x77000000 else if (aura) 0x12000000 else 0x33000000
            val mid = if (dark) 0xd9030405.toInt() else if (aura) 0x40000000 else if (h < 200) 0x73000000 else 0x26000000
            val bottom = if (dark) 0xf7060607.toInt() else if (aura) 0x65000000 else 0xec050607.toInt()
            paint.shader = LinearGradient(0f,0f,0f,height.toFloat(),intArrayOf(top,mid,bottom),floatArrayOf(0f,.42f,1f),Shader.TileMode.CLAMP)
            canvas.drawRect(bounds,paint)
            return image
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
