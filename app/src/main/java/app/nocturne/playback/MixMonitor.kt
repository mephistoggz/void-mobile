package app.nocturne.playback

import app.nocturne.audio.MixNote
import kotlinx.coroutines.flow.MutableStateFlow

/** One smart transition as it happened: what was done, between which songs, and when. */
class MixEvent(val note: MixNote, val from: String, val to: String, val at: Long)

/** What the transition engine is doing right now and what it did lately, for the screen to show. */
object MixMonitor {
    /** The transition that is being heard at this moment, if any. */
    val now = MutableStateFlow<MixEvent?>(null)
    /** The latest transitions, newest first. */
    val log = MutableStateFlow<List<MixEvent>>(emptyList())

    fun started(event: MixEvent) {
        now.value = event
        log.value = (listOf(event) + log.value).take(30)
    }

    fun over(event: MixEvent) {
        if (now.value === event) now.value = null
    }
}
