package app.nocturne

import app.nocturne.audio.AcousticPrint
import app.nocturne.data.*
import app.nocturne.net.Identify
import app.nocturne.net.Innertube
import app.nocturne.net.IdentifiedSong
import app.nocturne.net.Credentials
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

class DiscoveryTest {
    private val seed = Track("aaaaaaaaaaa", "Kayıp", "İzmir")
    private val remote = Track("bbbbbbbbbbb", "Overnight", "Parcels")
    private val old = Track("ccccccccccc", "Instant Crush", "Daft Punk")
    private val a = Track("ddddddddddd", "New", "Luna")
    private val b = Track("eeeeeeeeeee", "Light", "Sol")
    private val local = LibraryData(history = listOf(seed.id)).add(seed)
    private val stats = StatsData(
        days = mapOf("2026-06-05" to DayLog(plays = mapOf(old.id to 8))),
        songs = mapOf(old.id to Heard(old.title, old.artist))
    )

    @Test fun bothDirectionsDefaultOnAndExplicitOptOutSurvivesOtherEdits() {
        val initial = Prefs()
        assertTrue(initial.readHistory && initial.sendHistory)
        val off = initial.copy(readHistory = false, sendHistory = false)
        val signedIn = off.copy(signedIn = true, accountName = "Example")
        assertFalse(signedIn.readHistory || signedIn.sendHistory)
    }

    @Test fun combinesThreeSourcesAndDoesNotInventSeeds() {
        assertTrue(Discovery.seeds(LibraryData(), StatsData(), emptyList()).isEmpty())
        assertEquals(listOf(seed, remote, old), Discovery.seeds(local, stats, listOf(remote)))
    }

    @Test fun excludesHistoryAlternateUploadsAndDuplicates() {
        val same = seed.copy(id = "zzzzzzzzzzz", title = "İzmir - KAYIP (Official Music Video)", artist = "Izmir - Topic")
        val alternate = old.copy(id = "yyyyyyyyyyy", title = "Instant Crush [Official Audio]")
        val radios = listOf(seed to listOf(seed, old, remote, same, alternate, a, b, a))
        assertEquals(listOf(a, b), Discovery.mix(local, stats, listOf(remote), radios).map { it.track })
    }

    @Test fun queueFavoritesAndRecentPreviewsAreNotReoffered() {
        val radios = listOf(seed to listOf(a, b, old))
        val heard = local.copy(favorites = listOf(a.id), previewIds = listOf(b.id))
        assertTrue(Discovery.mix(heard, StatsData(), emptyList(), radios, listOf(old)).isEmpty())
        val key = Discovery.songKey(b.title, b.artist)
        assertTrue(Discovery.mix(local.copy(previewKeys = listOf(key)), StatsData(), emptyList(),
            listOf(seed to listOf(b.copy(id = "12345678901")))).isEmpty())
    }

    @Test fun interleavesRadiosAndKeepsTheReason() {
        val result = Discovery.mix(local, StatsData(), listOf(remote), listOf(seed to listOf(a, old), remote to listOf(b, a)))
        assertEquals(listOf(a, b, old), result.map { it.track })
        assertEquals(remote.artist, result[1].because)
    }

    @Test fun oldLibrariesStillLoadAndPreviewDoesNotCountAsPlay() {
        val folder = java.nio.file.Files.createTempDirectory("void-flow").toFile()
        try {
            val file = folder.resolve("library.json")
            file.writeText("""{"history":["aaaaaaaaaaa"],"installedStarterMixes":true}""")
            val lib = Library(file)
            lib.previewed(b)
            lib.previewed(b)
            assertEquals(listOf(seed.id), lib.data.history)
            assertEquals(listOf(b.id), lib.data.previewIds)
            lib.clearHistory()
            assertTrue(lib.data.previewIds.isEmpty())
        } finally { folder.deleteRecursively() }
    }

    @Test fun onlyYoutubePlaybackEndpointCanReceiveAccountData() {
        assertNotNull(Innertube.trackingUrl("https://music.youtube.com/api/stats/playback?docid=a"))
        listOf("http://music.youtube.com/api/stats/playback", "https://music.youtube.com.example.com/api/stats/playback",
            "https://www.youtube.com/redirect", "https://www.youtube.com:8080/api/stats/playback",
            "https://www.youtube.com@other.test/api/stats/playback").forEach { assertNull(Innertube.trackingUrl(it)) }
    }

    @Test fun readsRecentShelvesOnceAndIgnoresOtherCards() {
        val row = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"aaaaaaaaaaa"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"simpleText":"Kayıp"}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"simpleText":"İzmir"}}}]}}"""
        val data = Json.parseToJsonElement("""{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[$row,$row]}},{"unrelated":$row}]}}""")
        assertEquals(listOf(seed), Innertube.historyRows(data))
        assertTrue(runCatching { Innertube.historyRows(Json.parseToJsonElement("{}")) }.isFailure)
    }

    @Test fun recognitionDistinguishesNoMatchFromBadResponse() {
        assertEquals(IdentifiedSong("Kayıp", "İzmir"), Identify.parse("""{"track":{"title":"Kayıp","subtitle":"İzmir"}}"""))
        assertNull(Identify.parse("""{"matches":[]}"""))
        assertTrue(runCatching { Identify.parse("""{"error":"busy"}""") }.isFailure)
    }

    @Test fun disabledWritesAndChangedAccountsNeverSendPlayback() = runBlocking {
        val requests = mutableListOf<String>()
        lateinit var api: Innertube
        var switch = false
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request.url.encodedPath)
            val report = request.url.encodedPath == "/api/stats/playback"
            if (switch) api.page = "new-channel"
            val playback = """{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://music.youtube.com/api/stats/playback?docid=aaaaaaaaaaa"}}}"""
            Response.Builder().protocol(Protocol.HTTP_1_1).message("test").request(request)
                .code(if (report) 204 else 200).body((if (report) "" else playback).toResponseBody()).build()
        }.build()
        api = Innertube(http)
        api.credentials = Credentials("SAPISID=test", "test")
        api.reportPlay(seed.id) { false }
        assertTrue(requests.isEmpty())
        api.reportPlay(seed.id) { true }
        assertEquals(listOf("/youtubei/v1/player", "/api/stats/playback"), requests)
        switch = true
        api.reportPlay(seed.id) { true }
        assertEquals(3, requests.size)
        assertEquals("/youtubei/v1/player", requests.last())
    }

    @Test fun referenceSpectralLandmarks() {
        // Independent NumPy FFT on this deterministic signal, 250–520 Hz band.
        val x = ShortArray(128000) { i -> ((i * i.toLong() * 73 + i * 6271L) % 10007 - 5000).toShort() }
        val sig = ByteBuffer.wrap(checkNotNull(AcousticPrint.encode(x))).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x60030040, sig.getInt(56))
        assertEquals(21, sig.get(64).toInt())
        assertEquals(23831.0, sig.getShort(65).toDouble(), 1.0)
        assertEquals(3388.0, sig.getShort(67).toDouble(), 1.0)
    }

    @Test fun silenceIsNotSubmittedAndFingerprintHasCorrectHeaderAndChecksum() {
        assertNull(AcousticPrint.encode(ShortArray(16000 * 8)))
        val random = java.util.Random(17)
        val pcm = ShortArray(16000 * 8) { (random.nextInt(10000) - 5000).toShort() }
        val bytes = checkNotNull(AcousticPrint.encode(pcm))
        val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xcafe2580.toInt(), input.getInt(0))
        assertEquals(bytes.size - 48, input.getInt(8))
        assertEquals(3 shl 27, input.getInt(28))
        assertEquals(pcm.size + 3840, input.getInt(40))
        assertEquals(CRC32().apply { update(bytes, 8, bytes.size - 8) }.value.toInt(), input.getInt(4))
        assertTrue(bytes.size < pcm.size)
    }
}
