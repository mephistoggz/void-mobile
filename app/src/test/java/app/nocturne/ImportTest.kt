package app.nocturne

import app.nocturne.data.Recap
import app.nocturne.data.Span
import app.nocturne.data.Stats
import app.nocturne.data.Track
import app.nocturne.net.Credentials
import app.nocturne.net.ForeignSong
import app.nocturne.net.Innertube
import app.nocturne.net.Lists
import app.nocturne.net.Lyrics
import app.nocturne.net.Match
import app.nocturne.net.Spotify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Bringing lists over from Spotify, choosing between libraries of one sign-in, and the listening summary. */
class ImportTest {
    // region Spotify

    private val id = "37i9dQZF1DXcBWIGoYBM5M"

    /** The player page as Spotify serves it, cut down to the parts that are read. */
    private fun page(kind: String, rows: Int, cover: Boolean = true): String {
        val tracks = (1..rows).joinToString(",") {
            """{"uri":"spotify:track:x$it","title":"Song $it","subtitle":"Artist $it, Guest","duration":${200_000 + it},"isPlayable":true}"""
        }
        val art = if (cover) """"coverArt":{"sources":[{"url":"https://i.scdn.co/image/abc"}]},"""
        else """"visualIdentity":{"image":[{"url":"https://i.scdn.co/image/small","maxHeight":64},{"url":"https://i.scdn.co/image/large","maxHeight":640}]},"""
        return """<html><body><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":
            {"type":"$kind","name":"Yol şarkıları","subtitle":"Meyus",$art"trackList":[$tracks]}}}}}}</script></body></html>"""
    }

    @Test fun linksOfEveryShapeAreUnderstood() {
        assertEquals(Spotify.Ref("playlist", id), Spotify.parse("https://open.spotify.com/playlist/$id?si=abc123"))
        assertEquals(Spotify.Ref("playlist", id), Spotify.parse("Şuna bak: https://open.spotify.com/intl-tr/playlist/$id"))
        assertEquals(Spotify.Ref("album", id), Spotify.parse("spotify:album:$id"))
        assertEquals(Spotify.Ref("playlist", id), Spotify.parse("https://open.spotify.com/embed/playlist/$id"))
        // A single song or an artist page is not a list.
        assertNull(Spotify.parse("https://open.spotify.com/track/$id"))
        assertNull(Spotify.parse("https://music.youtube.com/playlist?list=PL123"))
        assertEquals("https://spotify.link/AbC123", Spotify.shortLink("dinle https://spotify.link/AbC123 !"))
        assertTrue(Spotify.mentions("https://spotify.link/AbC123"))
        assertFalse(Spotify.mentions("daft punk"))
    }

    @Test fun thePlayerPageGivesNameOwnerCoverAndSongs() {
        val list = Spotify.read(page("playlist", 3))!!
        assertEquals("Yol şarkıları", list.name)
        assertEquals("Meyus", list.owner)
        assertEquals("https://i.scdn.co/image/abc", list.cover)
        assertEquals(3, list.songs.size)
        assertEquals(ForeignSong("Song 2", "Artist 2, Guest", 200.002), list.songs[1])
        assertEquals("Artist 2", list.songs[1].firstArtist)
        assertFalse(list.cut)
        // An album keeps its picture somewhere else and is never cut short.
        val album = Spotify.read(page("album", 100, cover = false))!!
        assertEquals("https://i.scdn.co/image/large", album.cover)
        assertFalse(album.cut)
        // A playlist that fills the page is longer than what was shown.
        assertTrue(Spotify.read(page("playlist", 100))!!.cut)
        assertNull(Spotify.read("<html>Page not found</html>"))
        assertNull(Spotify.read(page("playlist", 0)))
    }

    @Test fun aLinkIsFetchedFromThePlayerPageAndAShortOneIsFollowed() {
        val asked = ArrayList<String>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                synchronized(asked) { asked += path }
                return when {
                    path == "/embed/playlist/$id" -> MockResponse().setBody(page("playlist", 2))
                    path.startsWith("/AbC") -> MockResponse().setBody("""<a href="https://open.spotify.com/playlist/$id">open</a>""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }.build()
        assertEquals(2, runBlocking { Spotify.load(http, "https://open.spotify.com/playlist/$id?si=1") }.songs.size)
        assertEquals(listOf("/embed/playlist/$id"), asked.toList())
        asked.clear()
        assertEquals("Yol şarkıları", runBlocking { Spotify.load(http, "https://spotify.link/AbC123") }.name)
        assertEquals(listOf("/AbC123", "/embed/playlist/$id"), asked.toList())
        // A private or deleted list has no page.
        val gone = runCatching { runBlocking { Spotify.load(http, "spotify:playlist:0000000000000000000000") } }
        assertTrue(gone.isFailure)
        server.shutdown()
    }

    @Test fun exportedFilesAreReadWhateverToolWroteThem() {
        val exportify = "﻿" + """
            "Track URI","Track Name","Album Name","Artist Name(s)","Release Date","Duration (ms)","Popularity"
            "spotify:track:1","Bohemian Rhapsody - Remastered 2011","A Night At The Opera","Queen","1975","354320","90"
            "spotify:track:2","She Said ''Yes''","Album, The","Someone,Other One","2020","181000","10"
            "spotify:track:3","","Empty","Nobody","2020","1","1"
        """.trimIndent().replace("''", "\"\"")
        val songs = Lists.read(exportify)
        assertEquals(2, songs.size)
        assertEquals(ForeignSong("Bohemian Rhapsody - Remastered 2011", "Queen", 354.32), songs[0])
        assertEquals(ForeignSong("She Said \"Yes\"", "Someone,Other One", 181.0), songs[1])
        // Semicolons, other column names, no duration.
        val other = Lists.read("Title;Artist\nNightcall;Kavinsky\nMidnight City;M83")
        assertEquals(listOf(ForeignSong("Nightcall", "Kavinsky"), ForeignSong("Midnight City", "M83")), other)
        // Plain lines, with comments and links left out.
        val plain = Lists.read("# yaz listesi\nTarkan - Kuzu Kuzu\nhttps://example.org\nSezen Aksu – Firuze\nSadece Başlık\n\n")
        assertEquals(listOf(ForeignSong("Kuzu Kuzu", "Tarkan"), ForeignSong("Firuze", "Sezen Aksu"), ForeignSong("Sadece Başlık", "")), plain)
        assertTrue(Lists.read("").isEmpty())
    }

    @Test fun theSameRecordingIsPickedAndOtherVersionsAreNot() {
        val wanted = ForeignSong("Bohemian Rhapsody - Remastered 2011", "Queen", 354.0)
        assertEquals("Queen Bohemian Rhapsody", Match.query(wanted))
        val found = listOf(
            Track("live0000001", "Bohemian Rhapsody (Live Aid 1985)", "Queen", duration = 362.0),
            Track("cover000001", "Bohemian Rhapsody", "Panic! At The Disco", duration = 358.0),
            Track("right000001", "Bohemian Rhapsody (Official Video Remastered)", "Queen Official", duration = 355.0),
            Track("other000001", "Don't Stop Me Now", "Queen", duration = 211.0),
        )
        assertEquals("right000001", Match.pick(wanted, found)?.id)
        // Nothing convincing is better left out than filled with something else.
        assertNull(Match.pick(wanted, found.filter { it.id != "right000001" }))
        assertEquals("vevo0000001", Match.pick(wanted, listOf(Track("vevo0000001", "Bohemian Rhapsody", "QueenVEVO", duration = 354.0)))?.id)
        assertNull(Match.pick(ForeignSong("Kuzu Kuzu", "Tarkan", 233.0), found))
        // Guest notes and Turkish letters do not get in the way, and a remix is only matched when asked for.
        val tarkan = ForeignSong("Şımarık (feat. Someone)", "Tarkan, Someone", 233.0)
        assertEquals("a", Match.pick(tarkan, listOf(Track("a", "SIMARIK", "TARKAN", duration = 234.0)))?.id)
        val remix = Track("r", "Şımarık (Remix)", "Tarkan", duration = 233.0)
        assertNull(Match.pick(ForeignSong("Şımarık", "Tarkan", 233.0), listOf(remix)))
        assertEquals("r", Match.pick(ForeignSong("Şımarık - Remix", "Tarkan", 233.0), listOf(remix))?.id)
        // A file without artists or lengths still finds an exact title.
        assertEquals("n", Match.pick(ForeignSong("Nightcall", ""), listOf(Track("n", "Nightcall", "Kavinsky", duration = 258.0)))?.id)
    }

    // endregion
    // region Libraries of one sign-in

    private val brand = "112233445566778899001"
    private val switcher = """{"actions":[{"getMultiPageMenuAction":{"menu":{"multiPageMenuRenderer":{"sections":[{"accountSectionListRenderer":{
        "header":{"googleAccountHeaderRenderer":{"name":{"simpleText":"Meyus"},"email":{"simpleText":"someone@example.org"}}},
        "contents":[{"accountItemSectionRenderer":{"contents":[
          {"accountItem":{"accountName":{"simpleText":"Meyus"},"accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/own=s108"}]},
            "isSelected":true,"isDisabled":false,"accountByline":{"simpleText":"@meyus"},
            "serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[
              {"accountSigninToken":{"signinUrl":"/signin?action_handle_signin=true&authuser=0&next=%2F"}}]}}}},
          {"accountItem":{"accountName":{"runs":[{"text":"Void "},{"text":"Müzik"}]},"accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/brand=s108"}]},
            "isSelected":false,"isDisabled":false,"accountByline":{"simpleText":"12 abone"},
            "serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[
              {"pageIdToken":{"pageId":"$brand"}},
              {"accountSigninToken":{"signinUrl":"/signin?action_handle_signin=true&authuser=0&pageid=$brand&next=%2F"}}]}}}},
          {"accountItem":{"accountName":{"simpleText":"Kapalı"},"isDisabled":true}},
          {"compactLinkRenderer":{"title":{"simpleText":"Hesap ekle"}}}
        ]}}]}}]}}}}]}"""

    @Test fun everyLibraryOfTheSignInIsListed() {
        val found = Innertube.identities(Json.parseToJsonElement(switcher))
        assertEquals(2, found.size)
        val (own, other) = found
        assertEquals("Meyus", own.name)
        assertEquals("@meyus", own.note)
        assertNull(own.page)
        assertTrue(own.selected)
        assertEquals("https://yt3.ggpht.com/own=s108", own.photo)
        assertEquals("Void Müzik", other.name)
        assertEquals(brand, other.page)
        assertEquals(0, other.user)
        assertFalse(other.selected)
        // A signed-out answer has only the invitation to sign in.
        assertTrue(Innertube.identities(Json.parseToJsonElement("""{"selectText":{"simpleText":"Sign in"}}""")).isEmpty())
    }

    @Test fun requestsAreMadeAsTheChosenLibrary() {
        class Seen(val path: String, val page: String?, val user: String?, val body: JsonObject)
        val seen = ArrayList<Seen>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.substringAfter("/youtubei/v1/")
                val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                synchronized(seen) { seen += Seen(path, request.getHeader("X-Goog-PageId"), request.getHeader("X-Goog-AuthUser"), body) }
                return MockResponse().setBody(if (path == "account/accounts_list") switcher else """{"playlistId":"PLabc"}""")
            }
        }
        server.start()
        val api = Innertube(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
        ).apply { credentials = Credentials("SAPISID=abc", "abc") }
        fun onBehalf(s: Seen) = s.body["context"]?.jsonObject?.get("user")?.jsonObject?.get("onBehalfOfUser")?.jsonPrimitive?.content

        runBlocking { api.createAccountList("Yol", listOf("gAjR4_CbPpQ")) }
        assertNull(seen.last().page)
        assertNull(onBehalf(seen.last()))
        assertEquals("0", seen.last().user)

        api.page = brand
        api.authUser = 1
        runBlocking { api.createAccountList("Yol", listOf("gAjR4_CbPpQ")) }
        assertEquals(brand, seen.last().page)
        assertEquals(brand, onBehalf(seen.last()))
        assertEquals("1", seen.last().user)

        // The list of libraries is always asked for as the owner, or a brand account would only see itself.
        assertEquals(2, runBlocking { api.identities() }.size)
        assertEquals("account/accounts_list", seen.last().path)
        assertNull(seen.last().page)
        assertNull(onBehalf(seen.last()))

        // Long lists are added a hundred songs at a time.
        seen.clear()
        runBlocking { api.addAllToAccountList("VLPLabc", (1..230).map { "v%010d".format(it) }) }
        assertEquals(3, seen.size)
        assertTrue(seen.all { it.path == "browse/edit_playlist" && it.page == brand })
        server.shutdown()
    }

    // endregion
    // region Listening summary

    private val istanbul = ZoneId.of("Europe/Istanbul")
    private fun at(day: String, hour: Int) = ZonedDateTime.of(LocalDate.parse(day), java.time.LocalTime.of(hour, 30), istanbul).toInstant().toEpochMilli()

    @Test fun theSummaryCountsWhatWasListenedTo() {
        val file = File.createTempFile("stats", ".json").apply { delete() }
        val stats = Stats(file) { istanbul }
        val one = Track("gAjR4_CbPpQ", "Harder, Better, Faster, Stronger", "Daft Punk", duration = 224.0)
        val two = Track("FGBhQbmPwH8", "One More Time", "Daft Punk", duration = 321.0)
        val three = Track("MV_3Dpw-BRY", "Nightcall", "Kavinsky", duration = 258.0)
        // December: three days in a row, then one more after a gap. November and last year lie outside.
        stats.add(one, 224, true, at("2026-12-01", 23))
        stats.add(two, 321, true, at("2026-12-01", 23))
        stats.add(one, 224, true, at("2026-12-02", 23))
        stats.add(three, 20, false, at("2026-12-02", 9))
        stats.add(one, 100, false, at("2026-12-03", 8))
        stats.add(three, 258, true, at("2026-12-07", 22))
        stats.add(three, 258, true, at("2026-11-11", 15))
        stats.add(two, 3000, true, at("2025-06-01", 15))

        val month = Recap.of(stats.data, Span.Month, LocalDate.parse("2026-12-09"))!!
        assertEquals(224 + 321 + 224 + 20 + 100 + 258L, month.seconds)
        assertEquals(19, month.minutes)
        assertEquals(4, month.plays)
        assertEquals(3, month.songCount)
        assertEquals(2, month.artistCount)
        assertEquals(listOf(one.id, two.id, three.id), month.topSongs.map { it.id })
        assertEquals(2, month.topSongs[0].plays)
        assertEquals(548, month.topSongs[0].seconds)
        assertEquals("Daft Punk", month.topArtists[0].name)
        assertEquals(869, month.topArtists[0].seconds)
        assertEquals(4, month.activeDays)
        assertEquals(3, month.longestStreak)
        assertEquals(LocalDate.parse("2026-12-01"), month.bestDay)
        assertEquals(545, month.bestDaySeconds)
        assertEquals(23, month.peakHour)
        assertEquals(0, month.dayPart)

        val year = Recap.of(stats.data, Span.Year, LocalDate.parse("2026-12-09"))!!
        assertEquals(month.seconds + 258, year.seconds)
        val all = Recap.of(stats.data, Span.All, LocalDate.parse("2026-12-09"))!!
        assertEquals(two.id, all.topSongs.maxByOrNull { it.seconds }!!.id)
        assertEquals(2, all.dayPart)
        // A month without music has no summary, and neither has a few stray seconds.
        assertNull(Recap.of(stats.data, Span.Month, LocalDate.parse("2026-10-09")))
        stats.add(one, 12, false, at("2027-01-01", 10))
        assertNull(Recap.of(stats.data, Span.Year, LocalDate.parse("2027-01-02")))

        // The diary is kept across restarts.
        var kept = Stats(file) { istanbul }
        val end = System.currentTimeMillis() + 5000
        while (kept.data.days.size != stats.data.days.size && System.currentTimeMillis() < end) {
            Thread.sleep(50)
            kept = Stats(file) { istanbul }
        }
        assertEquals(stats.data, kept.data)
        file.delete()
    }

    @Test fun lyricsSayWhereTheSingingStartsAndEnds() {
        val lines = Lyrics.parse("[00:14.20]Birinci satır\n[00:18.20]İkinci satır\n[00:22.40]Üçüncü satır\n[03:02.00]Son satır")
        val voice = Lyrics.voice(lines)
        assertNotNull(voice)
        assertEquals(14.2, voice!!.first, 0.01)
        assertTrue("the last line needs time to be sung: ${voice.second}", voice.second in 184.0..192.0)
        assertNull(Lyrics.voice(emptyList()))
    }

    // endregion
}
