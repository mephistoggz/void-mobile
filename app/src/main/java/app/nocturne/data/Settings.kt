package app.nocturne.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Adaptive takes its colours from the cover of the song that is playing; Normal keeps the app's own. */
enum class ThemeMode { Adaptive, Normal }
enum class Appearance { System, Light, Dark }

enum class AudioQuality { Saver, Normal, High, Lossless }

data class Prefs(
    val wifiQuality: AudioQuality = AudioQuality.High,
    val mobileQuality: AudioQuality = AudioQuality.Normal,
    val widgetOpacity: Int = 86,
    val theme: ThemeMode = ThemeMode.Adaptive,
    val appearance: Appearance = Appearance.Dark,
    /** "system", "tr" or "en". */
    val language: String = "system",
    /** Keep playing similar songs when the queue ends. */
    val autoplay: Boolean = true,
    /** "For you" on Home, built from the listening history. */
    val suggestions: Boolean = true,
    val canvas: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val lyricTarget: String = "",
    val feedMode: FeedMode = FeedMode.Clip,
    val sendHistory: Boolean = true,
    val readHistory: Boolean = true,
    val signedIn: Boolean = false,
    val cookie: String = "",
    /** The brand account chosen for syncing; empty for the Google account's own channel. */
    val accountPage: String = "",
    /** Which signed-in Google account the chosen library belongs to. */
    val accountUser: Int = 0,
    /** The chosen library's name, to show in Settings. */
    val accountName: String = "",
    val askedNotifications: Boolean = false,
    /** False until the first-run questions (theme, shortcut, then account) have been answered or skipped. */
    val onboarded: Boolean = false,
    val equalizer: Boolean = false,
    /** Key of the chosen curve in Equalizer.PRESETS, or "custom" once a slider was moved. */
    val eqPreset: String = "flat",
    /** One gain in decibels per band. */
    val eqGains: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    /** Bring loud and quiet songs to a similar level. */
    val normalize: Boolean = false,
    /** Seconds the end of a song runs into the next one; 0 is off. */
    val crossfade: Int = 0,
    /** Mix songs into each other by beat, key and voice instead of a plain fade. */
    val smartMix: Boolean = true,
    /** Look for a newer version when the app starts. */
    val autoUpdate: Boolean = true,
    /** The newest version the user chose not to be told about again. */
    val skippedVersion: String = "",
)

class Settings(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Prefs> get() = _state
    val value: Prefs get() = _state.value

    private fun read() = Prefs(
        wifiQuality = AudioQuality.entries.find { it.name == store.getString("wifiQuality", null) } ?: AudioQuality.High,
        mobileQuality = AudioQuality.entries.find { it.name == store.getString("mobileQuality", null) } ?: AudioQuality.Normal,
        widgetOpacity = store.getInt("widgetOpacity", 86).coerceIn(0, 100),
        theme = runCatching { ThemeMode.valueOf(store.getString("themeMode", null) ?: "") }.getOrDefault(
            if (store.getBoolean("onboarded", false)) ThemeMode.Normal else ThemeMode.Adaptive
        ),
        appearance = runCatching { Appearance.valueOf(store.getString("appearance", null) ?: "") }.getOrDefault(Appearance.Dark),
        language = store.getString("language", "system") ?: "system",
        autoplay = store.getBoolean("autoplay", true),
        canvas = store.getBoolean("canvas", false),
        suggestions = store.getBoolean("suggestions", true),
        shuffle = store.getBoolean("shuffle", false),
        repeat = store.getInt("repeat", 0),
        lyricTarget = store.getString("lyricTarget", "") ?: "",
        feedMode = FeedMode.entries.find { it.name == store.getString("feedMode", null) } ?: FeedMode.Clip,
        sendHistory = store.getBoolean("sendHistory", true),
        readHistory = store.getBoolean("readHistory", true),
        signedIn = store.getBoolean("signedIn", false),
        cookie = store.getString("cookie", "") ?: "",
        accountPage = store.getString("accountPage", "") ?: "",
        accountUser = store.getInt("accountUser", 0),
        accountName = store.getString("accountName", "") ?: "",
        askedNotifications = store.getBoolean("askedNotifications", false),
        onboarded = store.getBoolean("onboarded", false),
        equalizer = store.getBoolean("equalizer", false),
        eqPreset = store.getString("eqPreset", "flat") ?: "flat",
        eqGains = (store.getString("eqGains", "") ?: "").split(',').mapNotNull { it.toFloatOrNull() }
            .takeIf { it.size == 5 } ?: listOf(0f, 0f, 0f, 0f, 0f),
        normalize = store.getBoolean("normalize", false),
        crossfade = store.getInt("crossfade", 0),
        smartMix = store.getBoolean("smartMix", true),
        autoUpdate = store.getBoolean("autoUpdate", true),
        skippedVersion = store.getString("skippedVersion", "") ?: "",
    )

    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(_state.value)
        if (next == _state.value) return
        _state.value = next
        store.edit()
            .putString("wifiQuality", next.wifiQuality.name)
            .putString("mobileQuality", next.mobileQuality.name)
            .putInt("widgetOpacity", next.widgetOpacity)
            .putString("themeMode", next.theme.name)
            .putString("appearance", next.appearance.name)
            .putString("language", next.language)
            .putBoolean("autoplay", next.autoplay)
            .putBoolean("canvas", next.canvas)
            .putBoolean("suggestions", next.suggestions)
            .putBoolean("shuffle", next.shuffle)
            .putInt("repeat", next.repeat)
            .putString("lyricTarget", next.lyricTarget)
            .putString("feedMode", next.feedMode.name)
            .putBoolean("sendHistory", next.sendHistory)
            .putBoolean("readHistory", next.readHistory)
            .putBoolean("signedIn", next.signedIn)
            .putString("cookie", next.cookie)
            .putString("accountPage", next.accountPage)
            .putInt("accountUser", next.accountUser)
            .putString("accountName", next.accountName)
            .putBoolean("askedNotifications", next.askedNotifications)
            .putBoolean("onboarded", next.onboarded)
            .putBoolean("equalizer", next.equalizer)
            .putString("eqPreset", next.eqPreset)
            .putString("eqGains", next.eqGains.joinToString(","))
            .putBoolean("normalize", next.normalize)
            .putInt("crossfade", next.crossfade)
            .putBoolean("smartMix", next.smartMix)
            .putBoolean("autoUpdate", next.autoUpdate)
            .putString("skippedVersion", next.skippedVersion)
            .apply()
    }
}
