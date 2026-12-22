package app.nocturne

import app.nocturne.net.Credentials
import app.nocturne.net.Innertube
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class HistoryPagesTest {
    private fun page(n: Int, next: String): String {
        val name = if (n == 0) "sectionListRenderer" else "sectionListContinuation"
        val id = n.toString().padStart(11, '0')
        val row = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"simpleText":"Song $n"}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"simpleText":"Singer"}}}]}}"""
        return """{"$name":{"contents":[{"musicShelfRenderer":{"contents":[$row,$row]}}],"continuations":[{"nextContinuationData":{"continuation":"$next"}}]}}"""
    }
    private fun api(response: () -> String): Innertube {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("test").body(response().toResponseBody()).build()
        }.build()
        return Innertube(client).apply { credentials = Credentials("fixture", "fixture") }
    }
    @Test fun repeatedTokenStopsAndEarlierResultsSurvive() = runBlocking {
        var count = 0
        val songs = api { page(count++, "same") }.extendedHistory()
        assertEquals(listOf("Song 0", "Song 1"), songs.map { it.title })
        assertEquals(2, count)
    }
    @Test fun oneInitialPagePlusThirtyOlderPages() = runBlocking {
        var count = 0
        val songs = api { page(count, "next" + count++) }.extendedHistory()
        assertEquals(31, songs.size)
        assertEquals(31, count)
    }
}
