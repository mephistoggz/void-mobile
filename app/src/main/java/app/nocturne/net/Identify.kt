package app.nocturne.net

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.nocturne.audio.AcousticPrint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class IdentifiedSong(val title: String, val artist: String)
class MicrophoneUnavailable : IOException()

object Identify {
    private const val RATE = 16000
    private const val SECONDS = 8

    /** Caller requests RECORD_AUDIO first. Nonblocking reads let dismissal stop the mic promptly. */
    @SuppressLint("MissingPermission")
    private suspend fun capture(pcm: ShortArray, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val channel = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(RATE, channel, format)
        if (min <= 0) throw MicrophoneUnavailable()
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, channel, format, maxOf(min, RATE))
        try {
            if (mic.state != AudioRecord.STATE_INITIALIZED) throw MicrophoneUnavailable()
            mic.startRecording()
            if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneUnavailable()
            withTimeoutOrNull(12_000) {
                var offset = 0
                while (offset < pcm.size) {
                    ensureActive()
                    val n = mic.read(pcm, offset, pcm.size - offset, AudioRecord.READ_NON_BLOCKING)
                    if (n < 0) throw MicrophoneUnavailable()
                    offset += n
                    if (n > 0) withContext(Dispatchers.Main) { progress(offset.toFloat() / pcm.size) }
                    if (offset < pcm.size) delay(50)
                }
                true
            } ?: throw MicrophoneUnavailable()
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
    }

    suspend fun listen(http: OkHttpClient, progress: (Float) -> Unit): IdentifiedSong? {
        val samples = ShortArray(RATE * SECONDS)
        val print = try {
            capture(samples, progress)
            withContext(Dispatchers.Default) { AcousticPrint.encode(samples) { ensureActive() } }
        } finally {
            samples.fill(0)
        } ?: return null
        return lookup(http, print)
    }

    internal fun parse(text: String): IdentifiedSong? {
        val response = Json.parseToJsonElement(text).jsonObject
        val track = response["track"] as? JsonObject
        if (track == null && response["matches"] is JsonArray && response["matches"]!!.jsonArray.isEmpty()) return null
        val title = Innertube.string(track?.get("title"))?.takeIf { it.isNotBlank() } ?: throw IOException()
        return IdentifiedSong(title, Innertube.string(track?.get("subtitle")).orEmpty())
    }

    // Unofficial Shazam web lookup. No cookies, raw audio, device identifiers or location.
    internal suspend fun lookup(http: OkHttpClient, print: ByteArray): IdentifiedSong? = suspendCancellableCoroutine { result ->
        val now = System.currentTimeMillis()
        val body = buildJsonObject {
            put("timestamp", now)
            put("timezone", "UTC")
            putJsonObject("signature") {
                put("timestamp", now)
                put("samplems", SECONDS * 1000)
                put("uri", "data:audio/vnd.shazam.sig;base64," + Base64.getEncoder().encodeToString(print))
            }
        }
        val uid = UUID.randomUUID().toString().uppercase()
        val url = "https://amp.shazam.com/discovery/v5/en/US/web/-/tag/$uid/" + UUID.randomUUID() +
            "?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"
        val request = Request.Builder().url(url)
            .header("Content-Language", "en_US")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        val call = http.newBuilder().callTimeout(15, TimeUnit.SECONDS).followRedirects(false)
            .retryOnConnectionFailure(false).build().newCall(request)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                val match = try {
                    response.use {
                        if (!it.isSuccessful) throw IOException()
                        parse(it.body?.string() ?: throw IOException())
                    }
                } catch (e: Exception) {
                    result.resumeWithException(e)
                    return
                }
                result.resume(match)
            }
        })
    }
}
