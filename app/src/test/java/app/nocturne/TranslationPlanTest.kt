package app.nocturne

import app.nocturne.net.Lyrics
import app.nocturne.net.TranslationPlan
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class TranslationPlanTest {
    private val cues = Lyrics.parse("[00:01]I can't get\n[00:03]over you\n[00:07]Not tonight.")

    @Test fun joinIncompleteEnglishWithoutChangingSeekIds() {
        val plan = TranslationPlan.phrases(cues, "en")
        assertEquals(listOf("I can't get over you", "Not tonight."), plan.map { it.text })
        assertEquals(listOf(0, 1, 2), plan.flatMap { (it.first..it.last).toList() })
        assertEquals(1, Lyrics.current(cues, 3.0))
    }

    @Test fun preserveBreaksAndRepeatedChoruses() {
        val lines = Lyrics.parse("[00:01][00:15]I hope\n[00:03][00:17]we meet.\n[00:05]I hope")
        assertEquals(listOf("I hope we meet.", "I hope", "I hope we meet."),
            TranslationPlan.phrases(lines, "en").map { it.text })
    }

    @Test fun timedMatchingToleratesSmallOffsets() {
        assertEquals(listOf("Bir", "İki", "Üç"),
            TranslationPlan.align(cues, "\uFEFF[00:01.25]Bir\n[00:03.25]İki\n[00:07.10]Üç"))
    }

    @Test fun rejectWrongRecordingAndMissingCue() {
        assertNull(TranslationPlan.align(cues, "[00:01]Bir\n[00:07]Üç"))
        assertNull(TranslationPlan.align(cues, "[00:01]Bir\n[00:04]İki\n[00:07]Üç"))
        assertNull(TranslationPlan.align(cues, "Bir\nÜç"))
    }

    @Test fun rejectAmbiguousAndMalformedTimes() {
        val close = Lyrics.parse("[00:01]One\n[00:02]Two")
        assertNull(TranslationPlan.align(close, "[00:01.5]Bir\n[00:02]İki"))
        assertNull(TranslationPlan.align(close, "[00:xx]Bir\n[00:yy]İki"))
    }

    @Test fun untimedLyricsAllowOnlyPlainMatchingRows() {
        val plain = cues.map { it.copy(time = null) }
        assertEquals(listOf("Bir", "İki", "Üç"), TranslationPlan.align(plain, "Bir\r\n\nİki\nÜç"))
        assertNull(TranslationPlan.align(plain, "[00:01]Bir\n[00:03]İki\n[00:07]Üç"))
    }

    @Test fun neverMergeAcrossMusicOrSentenceBoundaries() {
        val lines = Lyrics.parse("[00:01]Hello.\n[00:03]when it rains,\n[00:05]♪\n[00:09]I wish\n[00:17]for snow")
        assertEquals(lines.size, TranslationPlan.phrases(lines, "en").size)
    }

    @Test fun oneTranslationPerUniquePhraseWithOriginalRowCount() = runBlocking {
        val lines = Lyrics.parse("[00:01][00:15]I hope\n[00:03][00:17]we meet.")
        var calls = 0
        val result = TranslationPlan.translate(lines, "en") { phrase ->
            calls++
            assertEquals("I hope we meet.", phrase)
            "Umarım karşılaşırız."
        }
        assertEquals(1, calls)
        assertEquals(listOf("Umarım karşılaşırız.", "", "Umarım karşılaşırız.", ""), result)
    }

    @Test fun targetUsesSavedPreferenceThenDeviceThenEnglish() {
        val supported = listOf("tr", "ja", "en", "de")
        assertEquals("de", TranslationPlan.targetLanguage("de", "tr", supported))
        assertEquals("ja", TranslationPlan.targetLanguage(null, "ja", supported))
        assertEquals("tr", TranslationPlan.targetLanguage("xx", "tr", supported))
        assertEquals("en", TranslationPlan.targetLanguage(null, "xx", supported))
    }

    @Test fun differentLanguagesNeverShareCacheAndOldTurkishStillWorks() {
        val old = cues.joinToString("\n", "id\ntr-v1\n") { "${it.time}:${it.text}" }
        assertEquals(old, TranslationPlan.cacheSource("id", cues, "tr"))
        assertNotEquals(old, TranslationPlan.cacheSource("id", cues, "de"))
    }

    @Test fun onlyLookForFilesInTheChosenLanguage() {
        val names = TranslationPlan.fileNames("abc", "A", "B", "fr")
        assertEquals("abc.fr.lrc", names.first())
        assertTrue("A - B.fr.txt" in names)
        assertTrue("B.fr.lrc" in names)
        assertFalse("B.tr.lrc" in names)
    }
}
