package app.nocturne

import app.nocturne.data.AccountList
import app.nocturne.data.Library
import app.nocturne.data.LibraryData
import app.nocturne.data.Playlist
import app.nocturne.data.RecentList
import app.nocturne.data.Track
import app.nocturne.net.Credentials
import app.nocturne.net.Innertube
import app.nocturne.net.Issue
import app.nocturne.net.Removal
import app.nocturne.ui.CoverTone
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks for playlist order, covers' colours and the changes sent to the YouTube Music account. */
class LogicTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun coverColourIsTheVividOneNotTheAverage() {
        // Mostly dark grey with a band of orange: the average would be brown, the cover is "orange".
        val pixels = IntArray(1000) { i -> if (i < 220) argb(240, 120, 20) else argb(40, 40, 44) }
        val tone = CoverTone.of(pixels)
        assertNotNull(tone)
        val r = tone!! shr 16 and 0xFF
        val g = tone shr 8 and 0xFF
        val b = tone and 0xFF
        assertTrue("red leads: $r $g $b", r > 200 && g in 90..150 && b < 60)
    }

    @Test
    fun greyCoversHaveNoColour() {
        assertNull(CoverTone.of(IntArray(500) { argb(30 + it % 200, 30 + it % 200, 30 + it % 200) }))
        assertNull(CoverTone.of(IntArray(0)))
    }

    @Test
    fun playlistsFromPhoneAndAccountShareOneOrder() {
        val data = LibraryData(
            lists = listOf(Playlist("a", "A"), Playlist("b", "B")),
            accountLists = listOf(AccountList("VLx", "X"), AccountList("VLy", "Y")),
            listOrder = listOf("VLy", "b", "a"),
        )
        // Lists the order does not know yet come last; account lists vanish when signed out.
        assertEquals(listOf("VLy", "b", "a", "VLx"), data.shelves(true).map { it.id })
        assertEquals(listOf("b", "a"), data.shelves(false).map { it.id })
        assertEquals(listOf("VLx", "VLy", "b", "a"), data.withListFirst("VLx").shelves(true).map { it.id })
    }

    @Test
    fun deletingAPlaylistForgetsItsCoverOrderAndRecents() {
        val data = LibraryData(
            listOrder = listOf("a", "b"), listCovers = mapOf("a" to "a.jpg", "b" to "b.jpg"),
            recentLists = listOf(RecentList("local", "a", "A"), RecentList("local", "b", "B")),
        ).withoutList("a")
        assertEquals(listOf("b"), data.listOrder)
        assertEquals(setOf("b"), data.listCovers.keys)
        assertEquals(listOf("b"), data.recentLists.map { it.id })
    }

    @Test
    fun draggingSongsKeepsEverySong() {
        val file = File.createTempFile("lib", ".json").apply { delete() }
        val library = Library(file)
        val songs = listOf("s1", "s2", "s3").map { Track(it.padEnd(11, 'x'), it, "Artist") }
        val id = library.createPlaylist("Mine", songs)
        val ids = songs.map { it.id }
        library.orderPlaylist(id, listOf(ids[2], ids[0], ids[1]))
        assertEquals(listOf(ids[2], ids[0], ids[1]), library.data.lists.first { it.id == id }.ids)
        // An order that names only some songs moves those and keeps the rest.
        library.orderPlaylist(id, listOf(ids[1], "unknown"))
        assertEquals(listOf(ids[1], ids[2], ids[0]), library.data.lists.first { it.id == id }.ids)
        // A new playlist goes to the top of the user's order.
        assertEquals(id, library.data.shelves(false).first().id)
        library.reorderLists(library.data.shelves(false).map { it.id }.reversed())
        assertEquals(id, library.data.shelves(false).last().id)
    }

    @Test
    fun recentListsAreNewestFirstWithoutRepeats() {
        val library = Library(File.createTempFile("lib", ".json").apply { delete() })
        library.recordList(RecentList("local", "a", "A"))
        library.recordList(RecentList("browse", "MPREb_1", "Album"))
        library.recordList(RecentList("local", "a", "A"))
        assertEquals(listOf("a", "MPREb_1"), library.data.recentLists.map { it.id })
    }

    // region YouTube Music account

    private class Fake(val answer: (path: String, body: JsonObject) -> String) {
        val seen = ArrayList<Pair<String, JsonObject>>()
        private val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl!!.encodedPath.substringAfter("/youtubei/v1/")
                    val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                    synchronized(seen) { seen += path to body }
                    return MockResponse().setBody(answer(path, body))
                }
            }
            start()
        }
        // Requests meant for music.youtube.com are answered by the stand-in server instead.
        val api = Innertube(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
        ).apply { credentials = Credentials("SAPISID=abc", "abc") }

        fun close() = server.shutdown()
    }

    private val listId = "PLrAXtmErZgOeiKm4sgNOknGvNjby9efdf"

    @Test
    fun newPlaylistIsCreatedPrivateWithItsSongs() {
        val fake = Fake { _, _ -> """{"playlistId":"$listId"}""" }
        val id = runBlocking { fake.api.createAccountList("Yol", listOf("gAjR4_CbPpQ", "FGBhQbmPwH8")) }
        fake.close()
        assertEquals("VL$listId", id)
        val (path, body) = fake.seen.single()
        assertEquals("playlist/create", path)
        assertEquals("Yol", body["title"]!!.jsonPrimitive.content)
        assertEquals("PRIVATE", body["privacyStatus"]!!.jsonPrimitive.content)
        assertEquals(listOf("gAjR4_CbPpQ", "FGBhQbmPwH8"), body["videoIds"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun ownPlaylistIsDeletedAndSavedOneOnlyUnsaved() {
        val own = Fake { path, _ ->
            if (path == "browse") """{"header":{"musicEditablePlaylistDetailHeaderRenderer":{"playlistId":"$listId"}}}""" else """{"status":"STATUS_SUCCEEDED"}"""
        }
        assertEquals(Removal.Delete, runBlocking { own.api.removeAccountList("VL$listId") })
        own.close()
        assertEquals(listOf("browse", "playlist/delete"), own.seen.map { it.first })
        assertEquals(listId, own.seen[1].second["playlistId"]!!.jsonPrimitive.content)

        val saved = Fake { path, _ ->
            if (path == "browse") """{"contents":{"musicResponsiveHeaderRenderer":{"buttons":[{"musicPlayButtonRenderer":{"playNavigationEndpoint":{"watchPlaylistEndpoint":{"playlistId":"$listId"}}}}]}}}"""
            else "{}"
        }
        assertEquals(Removal.Unsave, runBlocking { saved.api.removeAccountList("VL$listId") })
        saved.close()
        assertEquals(listOf("browse", "like/removelike"), saved.seen.map { it.first })
        assertEquals(listId, saved.seen[1].second["target"]!!.jsonObject["playlistId"]!!.jsonPrimitive.content)
    }

    @Test
    fun nothingIsDeletedOnAGuess() {
        // A page that does not say whose playlist it is: no delete may follow.
        val unclear = Fake { _, _ -> "{}" }
        val result = runCatching { runBlocking { unclear.api.removeAccountList("VL$listId") } }
        unclear.close()
        assertTrue(result.exceptionOrNull() is Issue)
        assertEquals(listOf("browse"), unclear.seen.map { it.first })
        // Liked Music and the other built-in lists can never be removed.
        assertNull(Innertube.removableId("VLLM"))
        assertNull(Innertube.removableId("LL"))
        assertEquals(listId, Innertube.removableId("VL$listId"))
    }

    @Test
    fun movingASongNamesTheSongItLandsBefore() {
        val fake = Fake { _, _ -> """{"status":"STATUS_SUCCEEDED"}""" }
        runBlocking { fake.api.moveInAccountList("VL$listId", "SET2", "SET1") }
        fake.close()
        val (path, body) = fake.seen.single()
        assertEquals("browse/edit_playlist", path)
        assertEquals(listId, body["playlistId"]!!.jsonPrimitive.content)
        val action = body["actions"]!!.jsonArray.single().jsonObject
        assertEquals("ACTION_MOVE_VIDEO_BEFORE", action["action"]!!.jsonPrimitive.content)
        assertEquals("SET2", action["setVideoId"]!!.jsonPrimitive.content)
        assertEquals("SET1", action["movedSetVideoIdSuccessor"]!!.jsonPrimitive.content)
    }

    // endregion
}
