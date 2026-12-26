package app.nocturne.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioTrack
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import app.nocturne.MainActivity
import app.nocturne.NocturneApp
import app.nocturne.R
import app.nocturne.audio.Blend
import app.nocturne.audio.BlendProcessor
import app.nocturne.audio.Equalizer
import app.nocturne.audio.Leveler
import app.nocturne.audio.MixNote
import app.nocturne.audio.MixSink
import app.nocturne.audio.ToneProcessor
import app.nocturne.audio.VoiceHint
import app.nocturne.net.Lyrics
import app.nocturne.data.Prefs
import app.nocturne.data.Track
import app.nocturne.net.Streams
import coil.imageLoader
import coil.request.ImageRequest
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

const val SCHEME = "nocturne"

/**
 * Where the sound of a song comes from: its own address stands for "whatever plays this song now",
 * which is the downloaded copy when there is one and a fresh address from YouTube otherwise.
 */
@OptIn(UnstableApi::class)
fun streamSource(app: NocturneApp): DataSource.Factory {
    val upstream = DefaultDataSource.Factory(app, OkHttpDataSource.Factory(app.streamClient))
    return DataSource.Factory {
        // All range requests from this source must keep the same audio format, even after a network switch.
        var pinned: app.nocturne.data.AudioQuality? = null
        ResolvingDataSource.Factory(upstream) resolve@ { spec ->
        val uri = spec.uri
        if (uri.scheme != SCHEME) return@resolve spec
        val id = uri.lastPathSegment ?: throw IOException("missing track id")
        if (uri.host == "hls") {
            spec.withUri(Uri.parse(Streams.hls(id) ?: throw IOException("no segmented stream")))
        } else {
            // A downloaded copy always wins, so saved songs play without a connection.
            val file = app.downloads.fileFor(id)
            if (file != null) spec.withUri(Uri.fromFile(file)) else spec.withUri(Uri.parse(Streams.resolve(id,
                quality = pinned ?: app.audioQuality().also { pinned = it }).url))
        }
        }.createDataSource()
    }
}

fun playUri(id: String, file: String?): Uri = file?.let(Uri::parse) ?: Uri.parse("$SCHEME://track/$id")

fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putString("file", file)
        putDouble("duration", duration)
        putString("cover", cover)
        putString("setId", setId)
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album.ifEmpty { null })
        .setArtworkUri(coverUrl?.let(Uri::parse))
        .setExtras(extras)
        .build()
    return MediaItem.Builder().setMediaId(id).setUri(playUri(id, file)).setMediaMetadata(metadata).build()
}

fun MediaItem.toTrack(): Track {
    val extras = mediaMetadata.extras
    return Track(
        id = mediaId,
        title = mediaMetadata.title?.toString() ?: mediaId,
        artist = mediaMetadata.artist?.toString() ?: "",
        album = mediaMetadata.albumTitle?.toString() ?: "",
        duration = extras?.getDouble("duration") ?: 0.0,
        file = extras?.getString("file"),
        cover = extras?.getString("cover"),
        setId = extras?.getString("setId"),
    )
}

@Serializable
private data class SavedQueue(val tracks: List<Track> = emptyList(), val index: Int = 0, val position: Long = 0)

/**
 * Owns the player. Because it is a media session service, playback continues with the screen off
 * and the system draws the notification, lock screen and headset controls. It is also a media
 * library, which is what lets a car (Android Auto) browse the playlists and start one.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private lateinit var catalog: Catalog
    private val equalizer = Equalizer()
    private val leveler = Leveler()
    private val blend = Blend()
    @Volatile private var loudness = 1f
    private var coverJob: Job? = null
    /** Songs a car or the assistant was last shown as search results, to play one by its id alone. */
    private val found = HashMap<String, Track>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val app get() = application as NocturneApp
    private val queueFile by lazy { File(filesDir, "queue.json") }

    private val attempts = HashMap<String, Int>()
    private var failuresInARow = 0
    private var recorded: String? = null
    private var radioSeed: String? = null
    private val saver = Runnable { saveQueue() }

    // Listening diary: how long the current song has really been heard.
    private var heard: Track? = null
    private var heardSince = 0L
    private var heardMs = 0L
    private var heardCounted = false

    // Smart transitions: where the singing is.
    private val voices = HashMap<String, Pair<Double, Double>?>()
    private var hintJob: Job? = null
    private var hintFor = ""

    /**
     * The player as the rest of the phone sees it. A jump to another song while one is playing is
     * announced to the blend first, so the song that is left gets a short way out instead of a cut.
     */
    private inner class Audible(player: Player) : ForwardingPlayer(player) {
        private fun leaving() {
            val prefs = app.settings.value
            if (prefs.crossfade > 0 && wrappedPlayer.isPlaying) blend.arm()
        }

        override fun seekToNext() { leaving(); super.seekToNext() }
        override fun seekToNextMediaItem() { leaving(); super.seekToNextMediaItem() }
        override fun seekToPrevious() { leaving(); super.seekToPrevious() }
        override fun seekToPreviousMediaItem() { leaving(); super.seekToPreviousMediaItem() }
        override fun seekToDefaultPosition(mediaItemIndex: Int) { leaving(); super.seekToDefaultPosition(mediaItemIndex) }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            if (mediaItemIndex != wrappedPlayer.currentMediaItemIndex) leaving()
            super.seekTo(mediaItemIndex, positionMs)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
            leaving()
            super.setMediaItems(mediaItems, startIndex, startPositionMs)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            leaving()
            super.setMediaItems(mediaItems, resetPosition)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
            leaving()
            super.setMediaItems(mediaItems)
        }
    }

    /** Plays the last breath of a song the listener jumped away from, beside the player. */
    private fun playAside(samples: ShortArray, rate: Int, channels: Int) {
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                        .setChannelMask(if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO).build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track.write(samples, 0, samples.size)
            track.setVolume(loudness)
            track.play()
            handler.postDelayed({ runCatching { track.release() } }, samples.size * 1000L / (rate * channels) + 500)
        }
    }

    /** A smart transition has started: say so to whoever shows it, and keep it in the list of recent ones. */
    private fun noteMix(note: MixNote) {
        handler.post {
            val from = player.currentMediaItem?.toTrack()?.title.orEmpty()
            val to = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { player.getMediaItemAt(it).toTrack().title }.orEmpty()
            val event = MixEvent(note, from, to, System.currentTimeMillis())
            MixMonitor.started(event)
            handler.postDelayed({ MixMonitor.over(event) }, ((note.overlap + 3) * 1000).toLong())
        }
    }

    override fun onCreate() {
        super.onCreate()
        val resolving = streamSource(app)
        // The sound passes through the equalizer, the leveler and the crossfade on its way out.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                BlendProcessor(blend).let { mixer ->
                    MixSink(
                        DefaultAudioSink.Builder(context)
                            .setEnableFloatOutput(false)
                            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                            .setAudioProcessors(arrayOf(ToneProcessor(equalizer, leveler), mixer))
                            .build(),
                        mixer, ::playAside,
                    )
                }
        }
        blend.onMix = ::noteMix
        applySound(app.settings.value)
        player = ExoPlayer.Builder(this, renderers)
            .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 750, 2200).build())
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(resolving))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // The segmented fallback also lists video renditions; only the audio is wanted.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        val prefs = app.settings.value
        player.shuffleModeEnabled = prefs.shuffle
        player.repeatMode = prefs.repeat.coerceIn(0, 2)
        restoreQueue()
        player.addListener(listener)

        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_nocturne) })
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PLAYER, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        catalog = Catalog({ app.library.data }, { app.account.signedIn }, { app.strings })
        session = MediaLibrarySession.Builder(this, Audible(player), callback).setSessionActivity(open).setCustomLayout(buttons()).build()

        scope.launch { app.settings.state.collect { applySound(it) } }
        scope.launch { app.sleep.state.collectLatest { sleep(it) } }
        // The heart in the notification follows the favourites, wherever they are changed.
        scope.launch { app.library.state.map { it.favorites }.distinctUntilChanged().collect { session?.setCustomLayout(buttons()); showOutside() } }
        scope.launch {
            while (true) {
                delay(2000)
                if (player.isPlaying && PlayerWidget.placed(app)) {
                    if (PlayerWidget.now?.cover == null && coverJob == null) showOutside()
                    PlayerWidget.tick(app, player.currentPosition)
                }
            }
        }
        showOutside()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    private fun applySound(prefs: Prefs) {
        equalizer.set(if (prefs.equalizer) prefs.eqGains.toFloatArray() else FloatArray(Equalizer.BANDS.size))
        leveler.enabled = prefs.normalize
        blend.seconds = prefs.crossfade
        blend.smart = prefs.smartMix
        if (!prefs.smartMix || prefs.crossfade == 0) blend.hint = null
    }

    /** Writes what has been heard of the current song into the listening diary. */
    private fun noteListening(final: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        val track = heard
        if (track != null && heardSince > 0) {
            val ms = (now - heardSince).coerceIn(0, 4 * 3600_000L)
            heardMs += ms
            val counts = !heardCounted && heardMs >= 30_000
            if (counts) {
                heardCounted = true
                app.account.onPlay(track)
            }
            app.stats.add(track, (ms / 1000).toInt(), counts)
        }
        heardSince = if (!final && player.isPlaying) now else 0
    }

    /** A new song is current: close the diary entry of the one before and open the next. */
    private fun turnListening() {
        noteListening(final = false)
        heard = player.currentMediaItem?.toTrack()
        heardMs = 0
        heardCounted = false
    }

    /** Looks up where the singing sits in the current song and the next, so a transition can avoid two voices at once. */
    private fun hintVoices() {
        val prefs = app.settings.value
        if (!prefs.smartMix || prefs.crossfade == 0) return
        val current = player.currentMediaItem?.toTrack() ?: return
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { player.getMediaItemAt(it).toTrack() } ?: return
        val key = current.id + ">" + next.id
        if (key == hintFor) return
        hintFor = key
        blend.hint = null
        hintJob?.cancel()
        hintJob = scope.launch {
            suspend fun voice(track: Track): Pair<Double, Double>? {
                if (voices.containsKey(track.id)) return voices[track.id]
                val found = runCatching { Lyrics.voice(Lyrics.fetch(track, app.http)) }.getOrNull()
                if (voices.size > 60) voices.clear()
                voices[track.id] = found
                return found
            }
            val length = player.duration.takeIf { it > 0 }?.div(1000.0) ?: current.duration
            val leaving = voice(if (length > 0) current.copy(duration = length) else current)
            val arriving = voice(next)
            if (hintFor != key) return@launch
            val quietEnd = if (leaving != null && length > 0) (length - leaving.second).coerceAtLeast(0.0) else -1.0
            blend.hint = VoiceHint(quietEnd, arriving?.first ?: -1.0)
        }
    }

    /** Carries out the sleep timer: a slow fade at the end of the time, or a stop when the song is over. */
    private suspend fun sleep(wanted: Sleep?) {
        player.volume = 1f
        loudness = 1f
        player.pauseAtEndOfMediaItems = wanted?.endOfSong == true
        // A song the music is to stop after ends whole, with nothing of the next one in it.
        blend.mixNext = wanted?.endOfSong != true
        if (wanted == null || wanted.endOfSong) return
        val timer = app.sleep
        delay((timer.remaining(wanted) - SleepTimer.FADE_MS).coerceAtLeast(0))
        while (true) {
            val left = timer.remaining(wanted)
            if (left <= 0) break
            player.volume = SleepTimer.volume(left)
            loudness = player.volume
            delay(100)
        }
        player.pause()
        player.volume = 1f
        loudness = 1f
        timer.cancel()
    }

    /** The extra button next to play and skip in the notification and on the lock screen. */
    private fun buttons(): List<CommandButton> {
        val id = player.currentMediaItem?.mediaId ?: return emptyList()
        val liked = app.library.data.isFavorite(id)
        val s = app.strings
        return listOf(
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (liked) s.unfavorite else s.favorite)
                .setSessionCommand(SessionCommand(FAVORITE, Bundle.EMPTY))
                .build()
        )
    }

    /** Tells the home-screen widget what is playing. The cover follows a moment later. */
    private fun showOutside() {
        val track = player.currentMediaItem?.toTrack()
        coverJob?.cancel()
        if (track == null) {
            PlayerWidget.show(this, null)
            return
        }
        val known = PlayerWidget.now?.takeIf { it.id == track.id }?.cover
        PlayerWidget.show(this, PlayerWidget.Now(track.id, track.title, track.artist, player.isPlaying, known,
            player.currentPosition.coerceAtLeast(0), player.duration.takeIf { it > 0 } ?: (track.duration * 1000).toLong(),
            track, buildList {
                var index = player.currentMediaItemIndex
                for (n in 0..2) {
                    if (index == C.INDEX_UNSET || player.currentTimeline.isEmpty) break
                    index = player.currentTimeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                    if (index == C.INDEX_UNSET) break
                    add(player.getMediaItemAt(index).toTrack())
                }
            }))
        if (known != null || !PlayerWidget.placed(this)) return
        coverJob = scope.launch {
            val source = app.downloads.coverFor(track.id) ?: track.coverUrl ?: return@launch
            val request = ImageRequest.Builder(this@PlaybackService).data(source).size(560).allowHardware(false).build()
            val bitmap = (runCatching { imageLoader.execute(request).drawable }.getOrNull() as? BitmapDrawable)?.bitmap ?: return@launch
            val now = PlayerWidget.now ?: return@launch
            if (now.id == track.id) PlayerWidget.show(this@PlaybackService, now.copy(cover = bitmap))
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away stops a paused player; music that is playing keeps going.
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_IDLE) {
            saveQueue(now = true)
            stopSelf()
        }
    }

    override fun onDestroy() {
        noteListening(final = true)
        handler.removeCallbacks(saver)
        saveQueue(now = true)
        // The widget keeps the song but must not go on saying it is playing.
        PlayerWidget.now?.let { PlayerWidget.show(this, it.copy(playing = false)) }
        scope.cancel()
        session?.release()
        session = null
        player.removeListener(listener)
        player.release()
        super.onDestroy()
    }

    private suspend fun find(query: String): List<Track> {
        val songs = runCatching { app.innertube.searchSongs(query) }.getOrDefault(emptyList()).take(30)
        songs.forEach { found[it.id] = it }
        return songs
    }

    /** Items arrive from a controller with little more than their id; give them back whole. */
    private fun whole(item: MediaItem): MediaItem {
        if (item.localConfiguration != null) return item
        catalog.queueFor(item.mediaId)?.let { (all, at) -> return all[at].toMediaItem() }
        if (item.mediaMetadata.title == null) {
            (app.library.data.tracks[item.mediaId] ?: found[item.mediaId])?.let { return it.toMediaItem() }
        }
        return item.buildUpon().setUri(playUri(item.mediaId, item.mediaMetadata.extras?.getString("file"))).build()
    }

    private val callback = object : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(FAVORITE, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands).setCustomLayout(buttons()).build()
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != FAVORITE) return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            player.currentMediaItem?.toTrack()?.let { track -> app.account.like(track, app.library.toggleFavorite(track)) }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            // "Play ... on Void", said to the car or the assistant, arrives as a search to play.
            val asked = mediaItems.singleOrNull()?.requestMetadata?.searchQuery
            if (!asked.isNullOrBlank()) return scope.future { find(asked).map { it.toMediaItem() }.toMutableList() }
            return Futures.immediateFuture(mediaItems.map(::whole).toMutableList())
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // A song picked from a list on the car's screen plays that list, starting with it.
            val queue = mediaItems.singleOrNull()?.let { catalog.queueFor(it.mediaId) }
                ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(queue.first.map { it.toMediaItem() }, queue.second, C.TIME_UNSET)
            )
        }

        /** A play button pressed while nothing is loaded brings back the queue of last time. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = readQueue(queueFile)?.takeIf { it.tracks.isNotEmpty() }
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.tracks.map { it.toMediaItem() }, saved.index.coerceIn(0, saved.tracks.lastIndex), saved.position,
                )
            )
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(catalog.root, params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val all = catalog.children(parentId) ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItemList(page(all, page, pageSize), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            catalog.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        )

        override fun onSearch(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch { session.notifySearchResultChanged(browser, query, find(query).size, params) }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            LibraryResult.ofItemList(page(find(query).map { it.toMediaItem() }, page, pageSize), params)
        }
    }

    private fun page(all: List<MediaItem>, page: Int, size: Int): ImmutableList<MediaItem> {
        val from = (page.toLong() * size).coerceIn(0, all.size.toLong()).toInt()
        val to = (from.toLong() + size).coerceIn(0, all.size.toLong()).toInt()
        return ImmutableList.copyOf(all.subList(from, to))
    }

    private var nextLookup: Job? = null
    private fun prepareNextAddress() {
        nextLookup?.cancel()
        if (!player.isPlaying || !player.hasNextMediaItem()) return
        val item = player.getMediaItemAt(player.nextMediaItemIndex)
        if (item.localConfiguration?.uri?.scheme != SCHEME || app.downloads.fileFor(item.mediaId) != null) return
        nextLookup = scope.launch {
            delay(1600)
            if (player.isPlaying) kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                try { Streams.resolve(item.mediaId, quality = app.audioQuality()) } catch (_: Exception) { }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_TIMELINE_CHANGED)) prepareNextAddress()
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                showOutside()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // "Stop when this song ends" has done its work.
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) app.sleep.cancel()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            turnListening()
            hintVoices()
            session?.setCustomLayout(buttons())
            recorded = null
            if (player.isPlaying) record()
            extendQueue()
            scheduleSave()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (heard == null) heard = player.currentMediaItem?.toTrack()
            noteListening(final = false)
            if (isPlaying) {
                hintVoices()
                failuresInARow = 0
                player.currentMediaItem?.let { attempts.remove(it.mediaId) }
                record()
                extendQueue()
            } else scheduleSave()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                scheduleSave()
                hintVoices()
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            app.settings.update { it.copy(shuffle = shuffleModeEnabled) }
            hintVoices()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            app.settings.update { it.copy(repeat = repeatMode) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem ?: return
            val index = player.currentMediaItemIndex
            val uri = item.localConfiguration?.uri
            val online = uri?.scheme == SCHEME && app.downloads.fileFor(item.mediaId) == null
            val attempt = (attempts[item.mediaId] ?: 0) + 1
            attempts[item.mediaId] = attempt
            when {
                // The address may simply have expired: ask YouTube for a new one.
                online && attempt == 1 -> {
                    Streams.invalidate(item.mediaId)
                    player.prepare()
                }
                // Still refused: try the segmented stream instead of the direct file.
                online && attempt == 2 && uri?.host != "hls" -> {
                    val position = player.currentPosition
                    val fallback = item.buildUpon()
                        .setUri(Uri.parse("$SCHEME://hls/${item.mediaId}"))
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .build()
                    player.replaceMediaItem(index, fallback)
                    player.seekTo(index, position)
                    player.prepare()
                }
                // Give up on this song. Without a connection every song fails, so don't run through the queue.
                else -> {
                    failuresInARow++
                    if (failuresInARow < 3 && player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                    }
                }
            }
        }
    }

    /** History is written when a song really starts, not when it is merely selected. */
    private fun record() {
        val item = player.currentMediaItem ?: return
        if (recorded == item.mediaId) return
        recorded = item.mediaId
        val track = item.toTrack()
        val length = player.duration
        app.library.recordPlayed(if (track.duration <= 0 && length > 0) track.copy(duration = length / 1000.0) else track)
    }

    /** At the end of the queue, continue with the radio YouTube Music would play next. */
    private fun extendQueue() {
        if (!app.settings.value.autoplay || player.repeatMode != Player.REPEAT_MODE_OFF) return
        if (player.mediaItemCount == 0 || player.hasNextMediaItem()) return
        val seed = player.currentMediaItem ?: return
        if (seed.localConfiguration?.uri?.scheme != SCHEME || radioSeed == seed.mediaId) return
        radioSeed = seed.mediaId
        scope.launch {
            val related = runCatching { app.innertube.related(seed.mediaId) }.getOrDefault(emptyList())
            if (player.currentMediaItem?.mediaId != seed.mediaId || player.hasNextMediaItem()) return@launch
            val queued = (0 until player.mediaItemCount).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
            val fresh = related.filter { it.id !in queued }.take(25)
            if (fresh.isEmpty()) radioSeed = null else player.addMediaItems(fresh.map { it.toMediaItem() })
        }
    }

    private fun scheduleSave() {
        handler.removeCallbacks(saver)
        handler.postDelayed(saver, 1500)
    }

    private fun saveQueue(now: Boolean = false) {
        runCatching {
            val count = player.mediaItemCount
            // Very long queues are trimmed around the current song to keep the file small.
            val from = (player.currentMediaItemIndex - 250).coerceAtLeast(0)
            val to = (from + 500).coerceAtMost(count)
            val saved = SavedQueue(
                tracks = (from until to).map { player.getMediaItemAt(it).toTrack() },
                index = (player.currentMediaItemIndex - from).coerceAtLeast(0),
                position = player.currentPosition.coerceAtLeast(0),
            )
            val text = json.encodeToString(SavedQueue.serializer(), saved)
            if (now) queueFile.writeText(text) else scope.launch(Dispatchers.IO) { runCatching { queueFile.writeText(text) } }
        }
    }

    /** Brings back what was playing last time, paused and without touching the network. */
    private fun restoreQueue() {
        val saved = readQueue(queueFile) ?: return
        if (saved.tracks.isEmpty()) return
        player.setMediaItems(saved.tracks.map { it.toMediaItem() }, saved.index.coerceIn(0, saved.tracks.lastIndex), saved.position)
    }

    companion object {
        private const val FAVORITE = "app.nocturne.FAVORITE"
        private val json = Json { ignoreUnknownKeys = true }

        private fun readQueue(file: File): SavedQueue? =
            runCatching { json.decodeFromString(SavedQueue.serializer(), file.readText()) }.getOrNull()

        /** The song the queue was left on, read from disk without starting the player. */
        fun lastPlayed(context: Context): Track? =
            readQueue(File(context.filesDir, "queue.json"))?.let { it.tracks.getOrNull(it.index) }
    }
}
