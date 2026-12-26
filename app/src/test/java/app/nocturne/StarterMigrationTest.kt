package app.nocturne

import app.nocturne.data.*
import org.junit.Assert.*
import org.junit.Test

class StarterMigrationTest {
    private fun starter(mix: StarterMix) =
        Playlist(mix.name, mix.title, mix.tracks.map { it.id }, starter = mix.name)

    @Test fun allOriginalListsRetireWithoutDeletingSongsOrAccountData() {
        val defaults = StarterMix.entries.map(::starter)
        val track = StarterMix.Chill.tracks.first()
        val old = LibraryData(
            lists = defaults, listOrder = defaults.map { it.id },
            accountLists = listOf(AccountList("keep", "Chill")),
            recentLists = listOf(RecentList("local", "Chill", "Chill"), RecentList("account", "keep", "Chill")),
            favorites = listOf(track.id), history = listOf(track.id), installedStarterMixes = true
        ).add(track)
        val next = old.retireStarterMixes()
        assertEquals(old.copy(lists = emptyList(), listOrder = emptyList(), recentLists = old.recentLists.drop(1)), next)
        assertSame(next, next.retireStarterMixes())
    }

    @Test fun usersOwnAndCustomizedListsSurvive() {
        val base = starter(StarterMix.Chill)
        val keep = listOf(base.copy(id = "own", starter = null), base.copy(id = "name", name = "New"),
            base.copy(id = "order", ids = base.ids.reversed()), base.copy(id = "added", ids = base.ids + "mine"),
            base.copy(id = "cover"), base.copy(id = "source", sourceId = "imported"))
        val old = LibraryData(lists = keep + base, listCovers = mapOf("cover" to "art.png"))
        val next = old.retireStarterMixes()
        assertEquals(keep.map { it.copy(starter = null) }, next.lists)
        assertEquals(old.listCovers, next.listCovers)
        assertSame(next, next.retireStarterMixes())
    }
}
