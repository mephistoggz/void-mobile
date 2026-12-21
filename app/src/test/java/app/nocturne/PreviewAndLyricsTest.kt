package app.nocturne

import app.nocturne.net.LyricTranslation
import app.nocturne.net.Lyrics
import app.nocturne.playback.PreviewStage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PreviewAndLyricsTest {
    @Test fun recoveryIsBounded() {
        var stage = PreviewStage.Audio
        for (expected in listOf(PreviewStage.Refresh, PreviewStage.Segmented, PreviewStage.Failed)) {
            assertTrue(stage.timeoutMs in 1..6000)
            stage = stage.next()
            assertEquals(expected, stage)
        }
        assertEquals(PreviewStage.Failed, stage.next())
    }

    @Test fun preservesTimeCodesAndConsistentRefrain() = runBlocking {
        val verse = Lyrics.parse("[00:01]A\n[00:04]B\n[00:07]A\n[00:18]A")
        val requests = mutableListOf<String>()
        val aligned = LyricTranslation.align(verse) { requests.add(it); "Bir\nİki\nÜç\nDört" }
        assertEquals(listOf("A\nB\nA\nA"), requests)
        assertEquals(mapOf(0 to "Bir", 1 to "İki", 2 to "Bir", 3 to "Bir"), aligned)
    }

    @Test fun recombinesOnlyWhenEachLineHasAnAnswer() = runBlocking {
        val lines = listOf(Lyrics.Line(4, null, "a"), Lyrics.Line(5, null, "♪"), Lyrics.Line(6, null, "b"))
        val calls = mutableListOf<String>()
        val result = LyricTranslation.align(lines) { calls.add(it); it.replace("\n", " ").uppercase() }
        assertEquals(listOf("a\nb", "a", "b"), calls)
        assertEquals(mapOf(4 to "A", 6 to "B"), result)
    }

    @Test fun wholeSongWhenItFitsAndOverlapWhenLonger() = runBlocking {
        val lines = List(94) { Lyrics.Line(it, it.toDouble(), "line $it") }
        var calls = 0
        val result = LyricTranslation.align(lines) { calls++; it.uppercase() }
        assertEquals(1, calls)
        assertEquals(94, result.size)
        val long = lines.map { it.copy(text = it.text + " abc".repeat(18)) }
        val chunks = mutableListOf<List<String>>()
        val output = LyricTranslation.align(long) { chunks.add(it.lines()); it }
        assertEquals(2, chunks.size)
        assertEquals(chunks.first().takeLast(2), chunks.last().take(2))
        assertEquals(94, output.size)
    }

    @Test fun responseCanContainMultipleSentencesAndMetadata() {
        val json = """[[["Merhaba. ","Hello. "],["Nasılsın?\n","How are you?\n"],["İyi.","Fine."]],null,"en"]"""
        assertEquals("Merhaba. Nasılsın?\nİyi." to "en", LyricTranslation.parse(json))
        assertTrue(runCatching { LyricTranslation.parse("[]") }.isFailure)
    }
}
