package app.nocturne

import app.nocturne.data.LibraryData
import app.nocturne.data.Track
import org.junit.Assert.*
import org.junit.Test

class ListeningHistoryTest {
    @Test fun freshInstallDefaultsAndExplicitPreferences() {
        val prefs = app.nocturne.data.Prefs()
        assertEquals(app.nocturne.data.ThemeMode.Adaptive, prefs.theme)
        assertFalse(prefs.canvas)
        assertTrue(prefs.readHistory && prefs.sendHistory)
        val selected = prefs.copy(theme = app.nocturne.data.ThemeMode.Normal, canvas = true).copy(onboarded = true)
        assertTrue(selected.canvas)
        assertEquals(app.nocturne.data.ThemeMode.Normal, selected.theme)
    }

    private fun song(id: Int) = Track("id$id", "Song $id", "Artist")
    private val remote = (1..20).map(::song)

    @Test fun reinstallThenSignInShowsAccountSongsWithoutImportingPlays() {
        val library = LibraryData()
        assertTrue(library.listeningHistory(emptyList()).isEmpty())
        assertEquals(remote.take(12), library.listeningHistory(remote, limit = 12))
        assertTrue(library.history.isEmpty())
        assertTrue(library.tracks.isEmpty())
    }

    @Test fun localPlaysComeFirstAndGapsOrDuplicatesDoNotUseSlots() {
        val local = song(3).copy(title = "Local title")
        val library = LibraryData(history = listOf("missing", local.id, local.id)).add(local)
        assertEquals(listOf(local, song(1), song(2), song(4)), library.listeningHistory(remote, limit = 4))
    }

    @Test fun archiveIncludesOlderPagesOnlyOnce() {
        assertEquals(remote, LibraryData().listeningHistory(remote.take(3), remote + remote))
    }

    @Test fun disconnectOrAccountChangeRemovesRemoteRows() {
        val library = LibraryData(history = listOf(song(1).id)).add(song(1))
        assertEquals(20, library.listeningHistory(remote).size)
        assertEquals(listOf(song(1)), library.listeningHistory(emptyList()))
        assertEquals(listOf(song(1), song(22)), library.listeningHistory(listOf(song(22))))
    }
}
