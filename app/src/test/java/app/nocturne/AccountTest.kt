package app.nocturne

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.nocturne.data.Account
import app.nocturne.data.AccountList
import app.nocturne.data.Library
import app.nocturne.data.Settings
import app.nocturne.net.Innertube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Signing in to an address that holds more than one YouTube Music library, in a simulated phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AccountTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val brand = "112233445566778899001"

    private fun item(name: String, page: String?) = """{"accountItem":{"accountName":{"simpleText":"$name"},"isSelected":${page == null},
        "channelHandle":{"simpleText":"@${name.lowercase().filter { it in 'a'..'z' }}"},"accountByline":{"simpleText":"${if (page == null) "301 abone" else "Abone yok"}"},
        "serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[${if (page != null) """{"pageIdToken":{"pageId":"$page"}},""" else ""}
        {"accountSigninToken":{"signinUrl":"/signin?authuser=0${if (page != null) "&pageid=$page" else ""}"}}]}}}}"""

    /** What `assets/accounts.js` leaves behind: each try with how it asked, the status and the body. */
    private fun tries(vararg all: Triple<String, Int, String>): String = buildJsonObject {
        putJsonArray("tries") {
            for ((how, status, body) in all) addJsonObject {
                put("how", how)
                put("status", status)
                put("body", body)
            }
        }
    }.toString()

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            Thread.sleep(20)
        }
    }

    @Test
    fun nothingIsSyncedUntilTheLibraryIsChosenAndTheChoiceIsKept() {
        var libraries = listOf(item("Meyus", null), item("Void Müzik", brand))
        val seen = ArrayList<Pair<String, String?>>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.substringAfter("/youtubei/v1/")
                synchronized(seen) { seen += path to request.getHeader("X-Goog-PageId") }
                return MockResponse().setBody(if (path == "account/accounts_list") """{"actions":[{"getMultiPageMenuAction":{"menu":{"multiPageMenuRenderer":{"sections":[{"accountSectionListRenderer":{"contents":[
                    {"accountItemSectionRenderer":{"contents":[${libraries.joinToString(",")}],
                    "header":{"googleAccountHeaderRenderer":{"name":{"simpleText":"Meyus"},"email":{"simpleText":"meyus@example.com"}}}}}]}}]}}}}]}""" else "{}")
            }
        }
        server.start()
        fun api() = Innertube(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
        )
        fun requests() = synchronized(seen) { seen.toList() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = Settings(app)
        val library = Library(File(app.cacheDir, "account-test-library.json").apply { delete() })
        library.change { it.copy(accountLists = listOf(AccountList("VLold", "Eski hesabın listesi"))) }
        val first = api()
        val account = Account(first, library, settings, scope)

        // Two libraries: the question is put, and nothing is pulled before it is answered.
        assertTrue(account.adopt("SAPISID=abc; OTHER=1"))
        waitFor("the libraries") { account.state.value.choices != null }
        assertEquals(listOf("Meyus", "Void Müzik"), account.state.value.choices!!.map { it.name })
        // Each row carries what YouTube's own panel shows: the address on top, the @name and the subscriber line.
        with(account.state.value.choices!![1]) {
            assertEquals(listOf("Meyus", "meyus@example.com", "@voidmzik", "Abone yok"), listOf(owner, email, handle, note))
        }
        assertTrue("the tick is on the one YouTube has selected", account.marked(account.state.value.choices!![0]))
        Thread.sleep(300)
        assertEquals(listOf("account/accounts_list" to null), requests())
        assertTrue(account.isCurrent(account.state.value.choices!![0]))

        // Choosing the brand account: every request from here on is made as that library.
        account.choose(account.state.value.choices!![1])
        assertNull(account.state.value.choices)
        assertEquals(brand, settings.value.accountPage)
        assertEquals("Void Müzik", settings.value.accountName)
        assertNull("the other library's lists must go", library.data.accountLists)
        waitFor("the pull") { requests().any { it.first == "browse" } }
        assertTrue(requests().filter { it.first == "browse" }.all { it.second == brand })

        // After a restart the same library is used without asking again.
        val second = api()
        Account(second, library, Settings(app), scope).restore()
        assertEquals(brand, second.page)

        // Asking to switch with only one library says so instead of showing a list of one.
        libraries = listOf(item("Meyus", null))
        account.askIdentities()
        waitFor("the answer") { !account.state.value.asking }
        assertTrue(account.state.value.onlyOne && account.state.value.choices == null)

        // Signing out forgets the choice.
        account.signOut()
        assertEquals("", settings.value.accountPage)
        assertNull(first.page)
        scope.cancel()
        server.shutdown()
    }

    @Test
    fun aSignInWithOneLibrarySyncsAtOnce() {
        val seen = ArrayList<String>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.substringAfter("/youtubei/v1/")
                synchronized(seen) { seen += path }
                return MockResponse().setBody(if (path == "account/accounts_list") """{"contents":[${item("Meyus", null)}]}""" else "{}")
            }
        }
        server.start()
        val api = Innertube(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = Settings(app)
        val account = Account(api, Library(File(app.cacheDir, "account-test-one.json").apply { delete() }), settings, scope)
        assertTrue(account.adopt("SAPISID=abc"))
        waitFor("the pull") { synchronized(seen) { seen.contains("browse") } }
        assertNull(account.state.value.choices)
        assertEquals("Meyus", settings.value.accountName)
        account.signOut()
        scope.cancel()
        server.shutdown()
    }

    @Test
    fun theAccountsAreAskedFromInsideThePageWhenTheDirectWayFailsAndAFailureIsShown() {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.substringAfter("/youtubei/v1/")
                return if (path == "account/accounts_list") MockResponse().setResponseCode(403) else MockResponse().setBody("{}")
            }
        }
        server.start()
        val api = Innertube(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(url).build())
            }.build()
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var inside: String? = """{"contents":[${item("Meyus", null)},${item("Void Müzik", brand)}]}"""
        val account = Account(api, Library(File(app.cacheDir, "account-test-page.json").apply { delete() }), Settings(app), scope, page = { inside })

        // The direct request is refused; the page's own answer is used instead.
        assertTrue(account.adopt("SAPISID=abc"))
        assertTrue("the question is open from the moment of sign-in", account.state.value.questioning)
        waitFor("the libraries") { account.state.value.choices != null }
        assertEquals(listOf("Meyus", "Void Müzik"), account.state.value.choices!!.map { it.name })
        account.signOut()

        // The page tried several spellings of the question; the first answer that names anybody is taken.
        val list = """{"code":"SUCCESS","data":{"actions":[{"getMultiPageMenuAction":{"menu":{"multiPageMenuRenderer":{"sections":[
            {"accountSectionListRenderer":{"contents":[{"accountItemSectionRenderer":{"contents":[${item("Meyus", null)},${item("Void Müzik", brand)}]}}]}}]}}}}]}}"""
        inside = tries(
            Triple("menu entry", 200, """{"responseContext":{},"selectText":{"runs":[{"text":"OK"}]}}"""),
            Triple("page", 401, "no"),
            Triple("old address", 200, list),
        )
        assertTrue(account.adopt("SAPISID=abc"))
        waitFor("the libraries, from a later try") { account.state.value.choices != null }
        assertEquals(listOf("Meyus", "Void Müzik"), account.state.value.choices!!.map { it.name })
        account.signOut()

        // Neither way works: the panel says so, with how each answer was built and nothing it said.
        inside = tries(
            Triple(
                "menu entry", 200,
                """{"responseContext":{"serviceTrackingParams":[{"service":"GFEEDBACK","params":[{"key":"logged_in","value":"1"}]}]},"selectText":{"runs":[{"text":"Meyus"}]}}""",
            ),
            Triple("old address", 0, "TypeError: Failed to fetch"),
        )
        assertTrue(account.adopt("SAPISID=abc"))
        waitFor("the failure") { account.state.value.askFailed != null }
        assertEquals(
            "accounts_list direct Browse 403; page menu entry 200 in=1 {selectText{runs[{text}]}}; page old address 0 TypeError: Failed to fetch",
            account.state.value.askFailed,
        )
        assertTrue("nothing an answer said is in the report", "Meyus" !in account.state.value.askFailed!!)
        assertTrue(account.state.value.questioning)
        account.choose(null)
        assertTrue(!account.state.value.questioning)
        account.signOut()
        scope.cancel()
        server.shutdown()
    }
}
