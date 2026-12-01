package app.nocturne.ui

import androidx.compose.runtime.staticCompositionLocalOf
import app.nocturne.net.Issue
import java.util.Locale

/** Every word the app shows, in English and Turkish. Switching language needs no restart. */
class Strings(val turkish: Boolean) {
    private fun t(en: String, tr: String) = if (turkish) tr else en

    // Navigation
    val home get() = t("Home", "Ana Sayfa")
    val search get() = t("Search", "Ara")
    val explore get() = t("Explore", "Keşfet")
    val charts get() = t("Charts", "Listeler")
    val library get() = t("Library", "Arşiv")
    val settings get() = t("Settings", "Ayarlar")
    val back get() = t("Back", "Geri")

    // Home
    fun greeting(hour: Int) = when (hour) {
        in 5..11 -> t("Good morning", "Günaydın")
        in 12..17 -> t("Good afternoon", "İyi günler")
        in 18..22 -> t("Good evening", "İyi akşamlar")
        else -> t("Good night", "İyi geceler")
    }
    val recentSongs get() = t("Recent songs", "Son dinlenen şarkılar")
    val recentLists get() = t("Recent playlists", "Son dinlenen listeler")
    val forYou get() = t("For you", "Senin için")
    val basedOnListening get() = t("Based on your listening", "Dinlediklerine göre")
    val yourPlaylists get() = t("Your playlists", "Çalma listelerin")
    val emptyHome get() = t(
        "Find music and save your favorite tracks.", "Müzik bul, sevdiğin parçaları kaydet."
    )
    val searchMusic get() = t("Search music", "Müzik ara")

    // Search
    val searchHint get() = t("Songs, artists, playlists or a YouTube link", "Şarkı, sanatçı, liste veya YouTube bağlantısı")
    val songs get() = t("Songs", "Şarkılar")
    val albums get() = t("Albums", "Albümler")
    val artists get() = t("Artists", "Sanatçılar")
    val playlists get() = t("Playlists", "Çalma listeleri")
    val recentSearches get() = t("Recent searches", "Son aramalar")
    val clear get() = t("Clear", "Temizle")
    val noResults get() = t("No results found.", "Sonuç bulunamadı.")
    val albumsNeedSignIn get() = t(
        "YouTube Music only lists albums for signed-in accounts. Sign in from Settings to search albums.",
        "YouTube Music albümleri yalnızca giriş yapılmış hesaplara listeliyor. Albüm aramak için Ayarlar'dan giriş yap."
    )

    // Lists and tracks
    val favorites get() = t("Favorites", "Favoriler")
    val downloads get() = t("Downloads", "İndirilenler")
    val history get() = t("History", "Geçmiş")
    val localFiles get() = t("Files on this phone", "Telefondaki dosyalar")
    val addFiles get() = t("Add audio files", "Ses dosyası ekle")
    val newPlaylist get() = t("New playlist", "Yeni çalma listesi")
    val playlistName get() = t("Playlist name", "Çalma listesi adı")
    val create get() = t("Create", "Oluştur")
    val cancel get() = t("Cancel", "Vazgeç")
    val save get() = t("Save", "Kaydet")
    val delete get() = t("Delete", "Sil")
    val rename get() = t("Rename", "Yeniden adlandır")
    val play get() = t("Play", "Oynat")
    val pause get() = t("Pause", "Duraklat")
    val shuffle get() = t("Shuffle", "Karıştır")
    val repeat get() = t("Repeat", "Tekrarla")
    val next get() = t("Next", "Sonraki")
    val previous get() = t("Previous", "Önceki")
    val more get() = t("More", "Daha fazla")
    val showAll get() = t("Show all", "Tümünü göster")
    val showLess get() = t("Show less", "Daha az göster")
    val retry get() = t("Retry", "Yeniden dene")
    val nothingHere get() = t("No tracks here yet.", "Burada henüz parça yok.")
    fun trackCount(n: Int) = if (turkish) "$n parça" else if (n == 1) "1 track" else "$n tracks"
    val deletePlaylistQuestion get() = t("Delete this playlist?", "Bu çalma listesi silinsin mi?")
    val deletePlaylistNote get() = t("The songs stay in your library.", "Şarkılar arşivinde kalır.")
    val deleteAccountNote get() = t(
        "This playlist will also be removed from your YouTube Music account. If you created it, it is deleted there for good and cannot be brought back.",
        "Bu çalma listesi YouTube Music hesabından da kaldırılacak. Listeyi sen oluşturduysan YouTube'dan kalıcı olarak silinir ve geri getirilemez."
    )
    val deletedFromYouTube get() = t("Playlist deleted, on YouTube Music too", "Çalma listesi YouTube Music'ten de silindi")
    val createsOnYouTube get() = t("It will be created in your YouTube Music account too.", "YouTube Music hesabında da oluşturulacak.")
    val createdOnYouTube get() = t("Playlist created, on YouTube Music too", "Çalma listesi YouTube Music'te de oluşturuldu")
    val createdOnPhoneOnly get() = t(
        "YouTube Music did not answer, so the playlist was created on this phone only.",
        "YouTube Music yanıt vermedi, çalma listesi yalnızca bu telefonda oluşturuldu."
    )
    val chooseCover get() = t("Choose cover", "Kapak seç")
    val removeCover get() = t("Remove cover", "Kapağı kaldır")
    val coverFailed get() = t("This picture could not be used.", "Bu resim kullanılamadı.")
    val reorder get() = t("Drag to reorder", "Sıralamak için sürükle")
    val onThisPhone get() = t("On this phone", "Bu telefonda")
    val working get() = t("Talking to YouTube Music…", "YouTube Music ile konuşuluyor…")
    val clearHistoryQuestion get() = t("Clear listening history?", "Dinleme geçmişi temizlensin mi?")
    val youtubeMusic get() = "YouTube Music"
    val likedMusic get() = t("Liked Music", "Beğenilen müzikler")

    // Track menu
    val playNext get() = t("Play next", "Sıradaki olarak çal")
    val addToQueue get() = t("Add to queue", "Sıraya ekle")
    val favorite get() = t("Add to favorites", "Favorilere ekle")
    val unfavorite get() = t("Remove from favorites", "Favorilerden çıkar")
    val addToPlaylist get() = t("Add to playlist", "Çalma listesine ekle")
    val download get() = t("Download", "İndir")
    val removeDownload get() = t("Remove download", "İndirileni sil")
    val cancelDownload get() = t("Cancel download", "İndirmeyi iptal et")
    val removeFromPlaylist get() = t("Remove from playlist", "Çalma listesinden çıkar")
    val removeFromQueue get() = t("Remove from queue", "Sıradan çıkar")
    val removeFromLibrary get() = t("Remove from library", "Arşivden kaldır")
    val moveUp get() = t("Move up", "Yukarı taşı")
    val moveDown get() = t("Move down", "Aşağı taşı")
    val share get() = t("Share", "Paylaş")
    val saveAsPlaylist get() = t("Save as playlist", "Çalma listesi olarak kaydet")
    val savedPlaylist get() = t("Saved to your playlists", "Çalma listelerine kaydedildi")
    val alreadySaved get() = t("Already in your playlists", "Zaten çalma listelerinde")
    val downloadAll get() = t("Download all", "Tümünü indir")
    fun added(name: String) = if (turkish) "\"$name\" listesine eklendi" else "Added to \"$name\""
    val addedToQueue get() = t("Added to queue", "Sıraya eklendi")
    val addedToFavorites get() = t("Added to favorites", "Favorilere eklendi")
    val removedFromFavorites get() = t("Removed from favorites", "Favorilerden çıkarıldı")

    // Downloads
    val downloading get() = t("Downloading", "İndiriliyor")
    val downloaded get() = t("Downloaded", "İndirildi")
    val queued get() = t("Waiting", "Sırada")
    val downloadFailed get() = t("Download failed", "İndirilemedi")
    fun downloadStarted(n: Int) = if (turkish) "$n parça indiriliyor" else if (n == 1) "Downloading 1 track" else "Downloading $n tracks"
    val allDownloaded get() = t("Everything here is already downloaded", "Buradaki her şey zaten indirilmiş")
    val downloadsEmpty get() = t(
        "Songs you download play without internet. Use the menu next to a song, or the download button on a playlist.",
        "İndirdiğin şarkılar internetsiz çalar. Bir şarkının yanındaki menüyü ya da çalma listesindeki indirme düğmesini kullan."
    )
    val deleteDownloadsQuestion get() = t("Delete all downloads?", "Tüm indirilenler silinsin mi?")
    val deleteAllDownloads get() = t("Delete all downloads", "Tüm indirilenleri sil")

    // Player
    val nowPlaying get() = t("Now playing", "Şimdi çalıyor")
    val nothingPlaying get() = t("Nothing playing", "Çalan bir şey yok")
    val lyrics get() = t("Lyrics", "Şarkı sözleri")
    val queue get() = t("Queue", "Sıra")
    val noLyrics get() = t("No lyrics found for this track.", "Bu parça için şarkı sözü bulunamadı.")
    val queueEmpty get() = t("Queue is empty", "Sıra boş")
    val playbackFailed get() = t(
        "This song could not be played. Check your connection or try another one.",
        "Bu şarkı çalınamadı. Bağlantını kontrol et ya da başka bir şarkı dene."
    )
    val close get() = t("Close", "Kapat")

    // Settings
    val theme get() = t("Theme", "Tema")
    val appearance get() = t("Appearance", "Görünüm")
    val system get() = t("System", "Sistem")
    val light get() = t("Light", "Açık")
    val dark get() = t("Dark", "Koyu")
    val language get() = t("Language", "Dil")
    val playback get() = t("Playback", "Oynatma")
    val autoplay get() = t("Keep the music going", "Müzik bitmesin")
    val autoplayNote get() = t(
        "When the queue ends, similar songs continue.", "Sıra bitince benzer şarkılarla devam eder."
    )
    val suggestions get() = t("Suggestions on Home", "Ana sayfada öneriler")
    val suggestionsNote get() = t(
        "Personalize Home from listening history.", "Ana sayfayı dinleme geçmişine göre kişiselleştir."
    )
    val account get() = t("YouTube Music account", "YouTube Music hesabı")
    val signIn get() = t("Sign in to YouTube Music", "YouTube Music'te oturum aç")
    val signInNote get() = t(
        "Sign in once and your YouTube Music playlists and likes appear here and stay up to date. No API key is needed.",
        "Bir kez oturum aç; YouTube Music çalma listelerin ve beğenilerin burada görünür ve güncel tutulur. API anahtarı gerekmez."
    )
    val signedInNote get() = t(
        "Playlists sync every 30 minutes while Void is open.",
        "Çalma listeleri Void açıkken 30 dakikada bir eşitlenir."
    )
    val syncNow get() = t("Sync now", "Şimdi eşitle")
    val syncing get() = t("Syncing playlists…", "Çalma listeleri eşitleniyor…")
    val lastSynced get() = t("Last synced", "Son eşitleme")
    val signOut get() = t("Sign out", "Oturumu kapat")
    val storage get() = t("Storage", "Depolama")
    fun downloadsSize(count: Int, size: String) =
        if (turkish) "$count indirilen şarkı, $size" else "$count downloaded songs, $size"
    val clearHistory get() = t("Clear listening history", "Dinleme geçmişini temizle")
    val about get() = t("About", "Hakkında")
    val aboutText get() = t(
        "Void for Android. A port of the Void Mac app by Burak Sarıkaya (MIT). Audio is read with NewPipe Extractor, so this app is free software under the GPL-3.0 licence. It is not affiliated with YouTube or Google.",
        "Android için Void. Burak Sarıkaya'nın Void Mac uygulamasından (MIT) uyarlandı. Ses NewPipe Extractor ile okunur; bu yüzden uygulama GPL-3.0 lisanslı özgür yazılımdır. YouTube veya Google ile bağlantısı yoktur."
    )
    val version get() = t("Version", "Sürüm")

    val themeAdaptive get() = t("Adaptive", "Adaptif")
    val themeAdaptiveNote get() = t(
        "Colours follow the cover of the song that is playing.", "Renkler çalan şarkının kapağına göre değişir."
    )
    val themeNormal get() = t("Normal", "Normal")
    val themeNormalNote get() = t("Black and white, like the Void icon.", "Void simgesi gibi siyah ve beyaz.")

    // First run
    val welcome get() = t("Welcome to Void", "Void'a hoş geldin")
    val chooseTheme get() = t("Which theme would you like?", "Hangi temayı kullanmak istersin?")
    val changeLater get() = t("You can change this later in Settings.", "Bunu sonra Ayarlar'dan değiştirebilirsin.")
    val next2 get() = t("Continue", "Devam")
    val syncTitle get() = t("Sync with your Google account", "Google hesabınla eşitle")
    val syncNote get() = t(
        "Sign in once and your YouTube Music playlists and likes appear here and stay up to date. Playlists you make or delete in Void are made or deleted on YouTube too.",
        "Bir kez oturum aç; YouTube Music çalma listelerin ve beğenilerin burada görünür ve güncel kalır. Void'da oluşturduğun ya da sildiğin çalma listeleri YouTube'da da oluşur ya da silinir."
    )
    val signInGoogle get() = t("Sign in with Google", "Google ile oturum aç")
    val notNow get() = t("Not now", "Şimdi değil")

    fun mixName(name: String) = if (!turkish) name else when (name) {
        "Night Drive" -> "Gece Sürüşü"
        "Gaming" -> "Oyun"
        "Chill" -> "Sakin"
        "Focus" -> "Odak"
        "Energy" -> "Enerji"
        else -> name
    }

    fun issue(kind: Issue.Kind) = when (kind) {
        Issue.Kind.Search -> t("YouTube search is unavailable.", "YouTube aramasına ulaşılamıyor.")
        Issue.Kind.Browse -> t(
            "YouTube Music could not load this page. It may be private or unavailable.",
            "YouTube Music bu sayfayı yükleyemedi. Gizli veya kullanılamıyor olabilir."
        )
        Issue.Kind.Write -> t("YouTube Music did not accept this change.", "YouTube Music bu değişikliği kabul etmedi.")
        Issue.Kind.SignedOut -> t(
            "Your YouTube Music session expired. Sign in again.",
            "YouTube Music oturumunun süresi doldu. Yeniden oturum aç."
        )
        Issue.Kind.NoAccountLists -> t(
            "No playlists were found in this YouTube Music account. Sign in again if the session expired.",
            "Bu YouTube Music hesabında çalma listesi bulunamadı. Oturumun süresi dolduysa yeniden oturum aç."
        )
        Issue.Kind.Offline -> t("No connection. Downloaded songs still play.", "Bağlantı yok. İndirilen şarkılar yine de çalar.")
        Issue.Kind.Stream -> playbackFailed
    }

    // Sound
    val sound get() = t("Sound", "Ses")
    val equalizer get() = t("Equalizer", "Ekolayzer")
    val equalizerNote get() = t("Shape the bass, the middle and the treble.", "Bası, ortayı ve tizi kendine göre ayarla.")
    val off get() = t("Off", "Kapalı")
    val reset get() = t("Reset", "Sıfırla")
    fun presetName(key: String) = when (key) {
        "flat" -> t("Flat", "Düz")
        "bass" -> t("Bass boost", "Bas güçlendirme")
        "treble" -> t("Treble boost", "Tiz güçlendirme")
        "vocal" -> t("Vocal", "Vokal")
        "rock" -> "Rock"
        "pop" -> "Pop"
        "electronic" -> t("Electronic", "Elektronik")
        "acoustic" -> t("Acoustic", "Akustik")
        else -> t("Custom", "Özel")
    }
    fun bandName(hz: Float) = if (hz >= 1000f) {
        val k = hz / 1000f
        (if (k % 1f == 0f) k.toInt().toString() else (if (turkish) "%.1f".format(k).replace('.', ',') else "%.1f".format(java.util.Locale.US, k))) + " kHz"
    } else "${hz.toInt()} Hz"
    fun decibels(db: Float): String {
        val n = Math.round(db)
        return (if (n > 0) "+$n" else "$n") + " dB"
    }
    val normalize get() = t("Even out the volume", "Ses seviyesini dengele")
    val normalizeNote get() = t(
        "Loud songs are turned down and quiet ones up, so you do not reach for the volume between songs.",
        "Yüksek sesli şarkılar kısılır, kısık olanlar açılır; şarkı aralarında sese uzanmazsın."
    )
    val crossfade get() = t("Crossfade between songs", "Şarkılar arası geçiş")
    val crossfadeNote get() = t(
        "The end of a song runs into the start of the next one.", "Şarkının sonu bir sonrakinin başına karışarak geçer."
    )
    fun seconds(n: Int) = if (turkish) "$n sn" else "$n s"

    // Sleep timer
    val sleepTimer get() = t("Sleep timer", "Uyku zamanlayıcısı")
    val sleepNote get() = t(
        "When the time is up the music fades away slowly and stops.", "Süre dolarken müzik yavaşça kısılır ve durur."
    )
    fun minutes(n: Int) = if (turkish) "$n dakika" else "$n minutes"
    val endOfSong get() = t("When this song ends", "Bu şarkı bitince")
    val sleepOff get() = t("Turn off the timer", "Zamanlayıcıyı kapat")
    fun sleepLeft(time: String) = if (turkish) "Müzik $time sonra duracak" else "Music stops in $time"
    val sleepAfterSong get() = t("Music stops when this song ends", "Müzik bu şarkı bitince duracak")
    fun sleepSet(n: Int) = if (turkish) "Müzik $n dakika sonra duracak" else "Music will stop in $n minutes"

    // Cover crop
    val cropTitle get() = t("Crop the cover", "Kapağı kırp")
    val cropNote get() = t("Drag to move, pinch to zoom.", "Kaydırmak için sürükle, yakınlaştırmak için iki parmağını aç.")
    val use get() = t("Use", "Kullan")

    // Updates
    val updates get() = t("Updates", "Güncellemeler")
    val autoUpdate get() = t("Tell me about new versions", "Yeni sürümleri haber ver")
    val autoUpdateNote get() = t(
        "Void is not in a store, so it looks for a newer version itself when it starts.",
        "Void bir mağazada olmadığı için açılırken yeni sürüm var mı diye kendisi bakar."
    )
    val checkNow get() = t("Check for updates", "Güncellemeleri denetle")
    val upToDate get() = t("You have the newest version.", "En yeni sürümü kullanıyorsun.")
    val updateFailed get() = t("Could not check for updates.", "Güncelleme denetlenemedi.")
    fun updateReady(version: String) = if (turkish) "Void $version hazır" else "Void $version is ready"
    val updateNote get() = t(
        "The download opens in your browser. Open the file when it has finished to install it over this version; your library stays.",
        "İndirme tarayıcıda açılır. Bitince dosyayı açıp bu sürümün üzerine kur; arşivin yerinde kalır."
    )
    val download2 get() = t("Download", "İndir")
    val later get() = t("Later", "Sonra")
    val skipVersion get() = t("Skip this version", "Bu sürümü atla")

    companion object {
        private val en = Strings(false)
        private val tr = Strings(true)
        fun of(language: String): Strings = when (language) {
            "tr" -> tr
            "en" -> en
            else -> if (Locale.getDefault().language == "tr") tr else en
        }
    }
}

val LocalStrings = staticCompositionLocalOf { Strings.of("system") }
