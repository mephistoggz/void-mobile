package app.nocturne.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume

/**
 * Puts a question to YouTube Music from inside its own page, in a web view nobody sees. The page is
 * signed in through the cookies the sign-in left, so the request is the one the site itself makes.
 * Used when the same question asked directly brings nothing.
 */
object PageAsk {
    /**
     * What the page brought back for "which accounts does this sign-in have" (read with
     * [app.nocturne.net.Innertube.pageIdentities]), or null when the page could not be asked.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun accounts(context: Context): String? = withContext(Dispatchers.Main) {
        val script = runCatching { context.assets.open("accounts.js").use { it.readBytes().decodeToString() } }.getOrNull()
            ?: return@withContext null
        withTimeoutOrNull(40_000) {
            val view = runCatching { WebView(context) }.getOrNull() ?: return@withTimeoutOrNull null
            try {
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                view.settings.userAgentString = view.settings.userAgentString.replace("; wv", "")
                CookieManager.getInstance().setAcceptCookie(true)
                val loaded = CompletableDeferred<Boolean>()
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView?, url: String?) {
                        if (url != null && android.net.Uri.parse(url).host == "music.youtube.com") loaded.complete(true)
                    }

                    override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        if (request?.isForMainFrame == true) loaded.complete(false)
                    }
                }
                view.loadUrl("https://music.youtube.com/")
                if (!loaded.await()) return@withTimeoutOrNull null
                view.evaluateJavascript(script, null)
                var answer: String? = null
                while (answer == null) {
                    delay(300)
                    answer = read(view, "window.__voidAccounts")
                }
                answer
            } finally {
                view.destroy()
            }
        }
    }

    /** The value of a script expression that is a string, or null while it is not one. */
    suspend fun read(view: WebView, expression: String): String? = suspendCancellableCoroutine { waiting ->
        view.evaluateJavascript(expression) { value ->
            val text = if (value == null || value == "null") null else runCatching { Json.decodeFromString<String>(value) }.getOrNull()
            if (waiting.isActive) waiting.resume(text)
        }
    }
}
