package app.nocturne

import app.nocturne.data.Track
import app.nocturne.net.Innertube
import app.nocturne.net.Lyrics
import app.nocturne.net.SearchKind
import app.nocturne.net.Streams
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Talks to the real services. Run with: ./gradlew testReleaseUnitTest -Plive */
class LiveTest {
    private val api = Innertube()

    @Before
    fun onlyWhenAsked() = assumeTrue(System.getProperty("nocturne.live") == "1")

    @Test
    fun searchFindsSongs() = runBlocking {
        val songs = api.searchSongs("tarkan kuzu kuzu")
        println("songs: " + songs.take(5).map { "${it.title} / ${it.artist} / ${it.duration} / ${it.cover}" })
        assertTrue(songs.isNotEmpty())
        assertTrue(songs.any { it.duration > 0 })
    }

    @Test
    fun searchFindsCollections() = runBlocking {
        for (kind in listOf(SearchKind.Playlists, SearchKind.Artists, SearchKind.Albums)) {
            val links = runCatching { api.searchCollections("daft punk", kind) }
            println("$kind: " + links.map { l -> l.take(3).map { "${it.title} / ${it.subtitle} / ${it.id}" } })
        }
        assertTrue(api.searchCollections("daft punk", SearchKind.Playlists).isNotEmpty())
    }

    @Test
    fun exploreAndChartsLoad() = runBlocking {
        for (id in listOf("FEmusic_explore", "FEmusic_charts", "FEmusic_moods_and_genres", "FEmusic_new_releases_albums")) {
            val page = runCatching { api.load(id) }
            println("$id: " + page.map { p -> p.sections.map { "${it.title} [${it.tracks.size} tracks, ${it.links.size} links]" } })
        }
        assertTrue(api.load("FEmusic_explore").sections.isNotEmpty())
    }

    @Test
    fun playlistLoadsWithContinuations() = runBlocking {
        val link = api.searchCollections("top 100 songs", SearchKind.Playlists).first()
        val page = api.load(link.id, link.params)
        println("playlist ${link.title}: title=${page.title} sub=${page.subtitle} cover=${page.cover} tracks=${page.tracks.size} shelf=${page.trackShelf}")
        println(page.tracks.take(3))
        assertTrue(page.tracks.isNotEmpty())
    }

    @Test
    fun artistPageLoads() = runBlocking {
        val link = api.searchCollections("daft punk", SearchKind.Artists).firstOrNull() ?: return@runBlocking
        val page = api.load(link.id, link.params)
        println("artist: title=${page.title} cover=${page.cover} " + page.sections.map { "${it.title} [${it.tracks.size} tracks, ${it.links.size} links]" })
        page.sections.flatMap { it.links }.firstOrNull { it.id.startsWith("MPRE") }?.let { album ->
            val a = api.load(album.id, album.params)
            println("album ${album.title}: title=${a.title} sub=${a.subtitle} tracks=${a.tracks.size} first=${a.tracks.firstOrNull()}")
        }
        assertTrue(page.sections.isNotEmpty())
    }

    @Test
    fun relatedTracksLoad() = runBlocking {
        val related = api.related("gAjR4_CbPpQ")
        println("related: " + related.take(5).map { "${it.title} / ${it.artist} / ${it.duration}" })
        assertTrue(related.isNotEmpty())
    }

    @Test
    fun lyricsLoad() = runBlocking {
        val lines = Lyrics.fetch(
            Track(id = "gAjR4_CbPpQ", title = "Harder, Better, Faster, Stronger", artist = "Daft Punk", duration = 224.0),
            Innertube.defaultClient(),
        )
        println("lyrics: ${lines.size} lines, synced=${lines.firstOrNull()?.time != null}")
        assertTrue(lines.isNotEmpty())
    }

    @Test
    fun streamResolves() {
        val client = Innertube.defaultClient()
        Streams.init(client)
        val source = Streams.resolve("gAjR4_CbPpQ", compatible = true)
        println("stream: ${source.mime} ${source.extension} ${source.bitrate} dur=${source.duration} ${source.url.take(90)}")
        assertTrue(source.extension == "m4a" && source.url.startsWith("https://"))
        assertTrue(Streams.hls("gAjR4_CbPpQ")?.startsWith("https://") == true)
        // The address is bound to the caller's IP, so fetching the bytes only works where every
        // request leaves from one address (a phone does; some build machines do not).
        val request = Request.Builder().url(source.url).header("User-Agent", Streams.userAgentFor(source.url)).header("Range", "bytes=0-65535").build()
        client.newCall(request).execute().use { response -> println("range: ${response.code} ${response.header("Content-Range")}") }
    }

    @Test
    fun aSpotifyPlaylistIsReadAndItsSongsAreFoundOnYouTubeMusic() = runBlocking {
        // Spotify's own "Today's Top Hits": public, always there, and changes every week.
        val list = app.nocturne.net.Spotify.load(Innertube.defaultClient(), "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=x")
        println("spotify: ${list.name} / ${list.owner} / ${list.songs.size} songs / cut=${list.cut} / ${list.cover}")
        assertTrue(list.songs.size >= 20 && list.songs.all { it.duration > 30 })
        var found = 0
        val tried = list.songs.take(12)
        for (song in tried) {
            val hit = runCatching { app.nocturne.net.Match.pick(song, api.searchSongs(app.nocturne.net.Match.query(song))) }.getOrNull()
            if (hit != null) found++
            println("  ${song.artists} - ${song.title} (${song.duration.toInt()}s) -> " + (hit?.let { "${it.artist} - ${it.title} (${it.duration.toInt()}s)" } ?: "NOT FOUND"))
        }
        assertTrue("only $found of ${tried.size} were found", found >= tried.size * 3 / 4)
    }
}
