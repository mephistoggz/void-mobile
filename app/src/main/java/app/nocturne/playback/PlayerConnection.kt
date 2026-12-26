package app.nocturne.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.nocturne.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerState(
    val current: Track? = null,
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    /** Waiting for audio: resolving the address or buffering. */
    val loading: Boolean = false,
    val shuffle: Boolean = false,
    /** 0 off, 1 all, 2 one. */
    val repeat: Int = 0,
    val duration: Long = 0,
)

/** The screens' handle on the playback service. Everything here runs on the main thread. */
class PlayerConnection(private val context: Context, private val scope: CoroutineScope) {
    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = ArrayList<(MediaController) -> Unit>()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> get() = _state
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> get() = _position
    private val _errors = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** One event per playback failure the service could not recover from on its own. */
    val errors: SharedFlow<Unit> get() = _errors

    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val made = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = made
            made.addListener(listener)
            refresh(made, queueChanged = true)
            waiting.forEach { it(made) }
            waiting.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    init {
        scope.launch {
            while (isActive) {
                controller?.let { c ->
                    if (c.isPlaying || _position.value != c.currentPosition) _position.value = c.currentPosition.coerceAtLeast(0)
                }
                delay(if (_state.value.playing) 250 else 600)
            }
        }
    }

    private fun run(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else {
            waiting += action
            connect()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh(
                player,
                queueChanged = events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED),
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            _errors.tryEmit(Unit)
        }
    }

    private fun refresh(player: Player, queueChanged: Boolean) {
        val old = _state.value
        val queue = if (queueChanged || old.queue.size != player.mediaItemCount) {
            (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
        } else old.queue
        val index = player.currentMediaItemIndex
        val length = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val current = queue.getOrNull(index) ?: player.currentMediaItem?.toTrack()
        _state.value = PlayerState(
            current = current,
            queue = queue,
            index = index,
            playing = player.isPlaying,
            loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            duration = length ?: ((current?.duration ?: 0.0) * 1000).toLong(),
        )
        _position.value = player.currentPosition.coerceAtLeast(0)
    }

    /** Replaces the queue with [tracks] and starts at [start]. */
    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean? = null) {
        if (tracks.isEmpty()) return
        run { c ->
            if (shuffle != null) c.shuffleModeEnabled = shuffle
            c.setMediaItems(tracks.map { it.toMediaItem() }, start.coerceIn(0, tracks.lastIndex), 0)
            c.prepare()
            c.play()
        }
    }

    fun play(track: Track) = play(listOf(track))

    fun playNext(track: Track) = run { c ->
        if (c.mediaItemCount == 0) play(track)
        else c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
    }

    fun enqueue(tracks: List<Track>) = run { c ->
        if (c.mediaItemCount == 0) play(tracks) else c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun pause() = run { c -> c.pause() }

    /** Carries on where the music stopped, if it is not playing already. */
    fun resume() = run { c ->
        if (!c.isPlaying) {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun toggle() = run { c ->
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            c.play()
        }
    }

    fun next() = run { c ->
        if (c.hasNextMediaItem()) {
            c.seekToNextMediaItem()
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        }
    }

    fun previousTrack() = run { c ->
        if (c.hasPreviousMediaItem()) {
            c.seekToPreviousMediaItem()
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        }
    }

    fun previous() = run { c ->
        c.seekToPrevious()
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
    }

    fun seek(positionMs: Long) = run { c ->
        c.seekTo(positionMs)
        _position.value = positionMs
    }

    fun removeUpcoming(id: String) = run { c ->
        val index = (0 until c.mediaItemCount).firstOrNull { it != c.currentMediaItemIndex && c.getMediaItemAt(it).mediaId == id }
        if (index != null) c.removeMediaItem(index)
    }

    fun jumpId(id: String) = run { c ->
        val index = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == id } ?: return@run
        c.seekToDefaultPosition(index)
        c.prepare()
        c.play()
    }

    fun jump(index: Int) = run { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun remove(index: Int) = run { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }

    fun move(from: Int, to: Int) = run { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun toggleShuffle() = run { c -> c.shuffleModeEnabled = !c.shuffleModeEnabled }

    fun cycleRepeat() = run { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Removes a track from the queue wherever it sits, e.g. after it was deleted from the library. */
    fun forget(id: String) = run { c ->
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId == id) c.removeMediaItem(i)
    }

    /** Shows a player state without a running service, for screenshots and previews only. */
    @androidx.annotation.VisibleForTesting
    fun preview(state: PlayerState, positionMs: Long) {
        _state.value = state
        _position.value = positionMs
    }

    /** True while the player is stopped on an error it could not get past. */
    fun failed(): Boolean = controller?.playerError != null
}
