package app.nocturne

import app.nocturne.data.LibraryData
import app.nocturne.data.Track
import app.nocturne.data.stamp
import app.nocturne.data.withStarterMixes
import app.nocturne.net.Innertube
import app.nocturne.net.Item
import app.nocturne.net.Lyrics
import app.nocturne.net.Links
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {
    private fun parse(text: String) = Json.parseToJsonElement(text)

    @Test
    fun readsPlaylistRows() {
        val json = parse(
            """{"contents":{"musicPlaylistShelfRenderer":{"contents":[
            {"musicResponsiveListItemRenderer":{
              "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"One More Time","navigationEndpoint":{"watchEndpoint":{"videoId":"FGBhQbmPwH8"}}}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Daft Punk"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Discovery","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_abc123"}}}]}}}],
              "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"5:21"}]}}}],
              "playlistItemData":{"videoId":"FGBhQbmPwH8","playlistSetVideoId":"SET1"}}},
            {"musicResponsiveListItemRenderer":{"flexColumns":[]}}
            ]}}}"""
        )
        val sections = Innertube.sections(json, null)
        assertEquals(1, sections.size)
        val track = sections[0].tracks.single()
        assertEquals("FGBhQbmPwH8", track.id)
        assertEquals("One More Time", track.title)
        assertEquals("Daft Punk", track.artist)
        assertEquals("Discovery", track.album)
        assertEquals(321.0, track.duration, 0.0)
        assertEquals("SET1", track.setId)
    }

    @Test
    fun readsVideoSearchSubtitle() {
        val track = Innertube.track("gAjR4_CbPpQ", "Song", "Video • Tarkan • 170M views • 4:02", null, null)
        assertEquals("Tarkan", track.artist)
        assertEquals(242.0, track.duration, 0.0)
        assertEquals("YouTube Music", Innertube.track("gAjR4_CbPpQ", "Song", "", null, null).artist)
    }

    @Test
    fun readsCarouselLinksAndRejectsBadIds() {
        val json = parse(
            """{"musicCarouselShelfRenderer":{"header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"New albums"}]}}},
            "contents":[
              {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Album"}]},"subtitle":{"runs":[{"text":"Artist"}]},
                "thumbnailRenderer":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/x=w226-h226-l90-rj"}]}}},
                "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_1"}}}},
              {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Bad"}]},
                "navigationEndpoint":{"browseEndpoint":{"browseId":"no spaces allowed"}}}}
            ]}}"""
        )
        val section = Innertube.sections(json, null).single()
        assertEquals("New albums", section.title)
        val link = (section.items.single() as Item.Page).link
        assertEquals("MPREb_1", link.id)
        assertEquals("https://lh3.googleusercontent.com/x=w544-h544-l90-rj", link.cover)
    }

    @Test
    fun signsAccountRequests() {
        // sha1("1700000000 abc https://music.youtube.com")
        val value = Innertube.authorization("abc", 1700000000)
        assertTrue(value.startsWith("SAPISIDHASH 1700000000_"))
        assertEquals("SAPISIDHASH 1700000000_".length + 40, value.length)
    }

    @Test
    fun parsesSyncedLyrics() {
        val lines = Lyrics.parse("[00:12.50] first\n[01:02.00][00:05.00] chorus\n[bad] skipped?\n\n[00:20.00]   ")
        assertEquals(listOf(5.0, 12.5, 62.0), lines.map { it.time })
        assertEquals("chorus", lines[0].text)
        assertEquals(1, Lyrics.current(lines, 13.0))
        assertNull(Lyrics.current(lines, 1.0))
    }

    @Test
    fun choosesLyricsClosestInLength() {
        val rows = listOf(
            Triple(300.0, "[00:01.00] long", null as String?),
            Triple(200.0, "[00:01.00] right", null),
        )
        assertEquals("right", Lyrics.choose(rows, 201.0).single().text)
        assertEquals("plain", Lyrics.choose(listOf(Triple(1.0, null, "plain")), 0.0).single().text)
    }

    @Test
    fun cleansLyricsQuery() {
        assertEquals("Daft Punk One More Time", Lyrics.query(Track("a", "One More Time (Official Video)", "Daft Punk")))
        assertEquals("Daft Punk - One More Time", Lyrics.query(Track("a", "Daft Punk - One More Time [HD]", "SomeChannel")))
    }

    @Test
    fun readsLinks() {
        assertEquals("gAjR4_CbPpQ", Links.videoId("https://youtu.be/gAjR4_CbPpQ?si=x"))
        assertEquals("gAjR4_CbPpQ", Links.videoId("https://music.youtube.com/watch?v=gAjR4_CbPpQ&list=RDAMVM"))
        assertNull(Links.videoId("https://example.com/watch?v=gAjR4_CbPpQ"))
        assertEquals("VLPL123", Links.browseId("https://www.youtube.com/playlist?list=PL123"))
        assertEquals("MPREb_1", Links.browseId("https://music.youtube.com/browse/MPREb_1"))
        assertEquals("UCabc", Links.browseId("https://music.youtube.com/channel/UCabc"))
        assertNull(Links.browseId("tarkan"))
    }

    @Test
    fun libraryInstallsStarterMixesOnce() {
        var n = 0
        val data = LibraryData().withStarterMixes { "id" + n++ }
        assertEquals(5, data.lists.size)
        assertEquals(10, data.tracks.size)
        assertTrue(data.installedStarterMixes)
        assertEquals("3:07", stamp(187.4))
        assertEquals("1:02:05", stamp(3725.0))
    }

    @Test
    fun libraryKeepsDetailWhenTrackIsAddedAgain() {
        val full = Track("a", "T", "A", album = "Al", duration = 100.0, cover = "c")
        val data = LibraryData().add(full).add(Track("a", "T2", "A"))
        assertEquals("T2", data.tracks["a"]!!.title)
        assertEquals(100.0, data.tracks["a"]!!.duration, 0.0)
        assertEquals("c", data.tracks["a"]!!.cover)
    }
}
