package app.nocturne.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A running sleep timer: stop at [endsAt] on the timer's clock, or when the song that is playing ends. */
data class Sleep(val endsAt: Long = 0, val endOfSong: Boolean = false)

/**
 * What the user asked for; the playback service carries it out. Near the end the music fades
 * away slowly instead of stopping in the middle of a note.
 */
class SleepTimer(val now: () -> Long = SystemClock::elapsedRealtime) {
    private val _state = MutableStateFlow<Sleep?>(null)
    val state: StateFlow<Sleep?> get() = _state

    fun start(minutes: Int) {
        _state.value = Sleep(endsAt = now() + minutes * 60_000L)
    }

    fun endOfSong() {
        _state.value = Sleep(endOfSong = true)
    }

    fun cancel() {
        _state.value = null
    }

    /** Milliseconds left on a timed sleep, never below zero. */
    fun remaining(sleep: Sleep): Long = (sleep.endsAt - now()).coerceAtLeast(0)

    companion object {
        /** How long the music takes to fade away at the end. */
        const val FADE_MS = 30_000L
        val MINUTES = listOf(15, 30, 45, 60, 90)

        /** Volume during the fade, for [left] milliseconds to go: gentle at first, then down to silence. */
        fun volume(left: Long): Float {
            val f = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
            return f * f
        }
    }
}
