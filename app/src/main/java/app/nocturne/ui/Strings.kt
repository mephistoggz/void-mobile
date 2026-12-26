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
    val explore get() = t("Discover", "Keşif")
    val charts get() = t("Charts", "Listeler")
    val library get() = t("Library", "Arşiv")
    val settings get() = t("Settings", "Ayarlar")
    val back get() = t("Back", "Geri")

    val flowHistory get() = t("Flow history", "Akış geçmişi")
    val flowTitle get() = t("Flow", "Akış")
    val exploreHint get() = t("Daily picks", "Günlük öneriler")
    val clipMode get() = t("Clip", "Klip")
    val coverOnly get() = t("Audio only", "Sadece ses")
    val saveSong get() = t("Add to playlist", "Listeye ekle")
    val swipeHint get() = t("Swipe up for the next song", "Sıradaki şarkı için yukarı kaydır")
    val fullSong get() = t("Play full song", "Tamamını çal")
    val noSeeds get() = t("Play a song in Void Music or enable YouTube Music history to start.", "Başlamak için Void Music’te bir şarkı dinle veya YouTube Music geçmişini aç.")
    val noMore get() = t("No new songs left for these artists. Listen to more music to refresh your feed.", "Bu sanatçılar için yeni öneri kalmadı. Farklı şarkılar dinledikçe akışın yenilenir.")
    val feedError get() = t("Couldn’t load recommendations.", "Öneriler alınamadı.")
    fun reason(artist: String) = t("Because you listened to $artist", "$artist dinlediğin için")
    val identify get() = t("Identify", "Şarkıyı bul")
    val nearby get() = t("Around you", "Ortamı dinle")
    val micNote get() = t("Void Music listens for 8 seconds and sends an acoustic fingerprint to Shazam. Audio stays in memory and is discarded.", "Void Music 8 saniye dinler ve sesin parmak izini Shazam’a gönderir. Ses kaydı cihazdan çıkmaz ve bellekten silinir.")
    val micOff get() = t("Microphone access is needed. Check the app permissions.", "Mikrofon izni gerekli. Uygulama izinlerini kontrol et.")
    val micError get() = t("Can’t use the microphone right now.", "Mikrofon şu an kullanılamıyor.")
    val listen get() = t("Listen now", "Dinlemeye başla")
    val listening get() = t("Listening…", "Dinliyorum…")
    val matching get() = t("Finding the song…", "Şarkı aranıyor…")
    val notFound get() = t("No match. Move closer to the music and try again.", "Eşleşme yok. Müziğe biraz daha yaklaşarak tekrar dene.")
    val identifyError get() = t("Couldn’t reach the recognition service.", "Şarkı tanıma servisine ulaşılamadı.")
    val readHistory get() = t("YouTube Music history", "YouTube Music geçmişi")
    val readNote get() = t("Use available history for suggestions and all-time recap. Turn off to forget it.", "Erişilebilen geçmişi önerilerde ve Tüm zamanlar özetinde kullan. Kapatınca alınan geçmiş silinir.")
    val sendHistory get() = t("Share plays with YouTube Music", "Dinlediklerimi YouTube Music’e gönder")
    val sendNote get() = t("When you pause or change songs, send plays of at least 30 seconds. Excludes previews and local files.", "Duraklatınca veya şarkı değişince en az 30 saniyelik dinlemeleri gönder. Önizlemeler ve yerel dosyalar hariç.")
    val historyProblem get() = t("Couldn’t refresh history. Try syncing again.", "Geçmiş yenilenemedi. Tekrar eşitlemeyi dene.")
    val sendProblem get() = t("YouTube Music did not confirm the last play.", "YouTube Music son dinlemeyi doğrulamadı.")
    val readingHistory get() = t("Getting recent plays…", "Son dinlenenler alınıyor…")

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
    val clearHistoryQuestion get() = t("Clear local listening history?", "Yerel dinleme geçmişi temizlensin mi?")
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
    val translate get() = t("Translate lyrics", "Sözleri çevir")
    val googleTranslate get() = t("Translate with Google", "Google ile çevir")
    val originalLyrics get() = t("Original", "Orijinal")
    val sourceLanguage get() = t("Search original language", "Şarkının dilini ara")
    val targetLanguage get() = t("Search target language", "Hedef dili ara")
    val autoDetect get() = t("Detect", "Otomatik")
    val translating get() = t("Translating lyrics…", "Sözler çevriliyor…")
    val translationLimited get() = t("Google limited requests. Try again later.", "Google istekleri sınırladı. Daha sonra tekrar dene.")
    val sameLanguage get() = t("Choose another language or set the source manually.", "Aynı dil algılandı. Başka bir dil seç veya şarkının dilini elle belirt.")
    val translationFailed get() = t("Translation unavailable. Check your connection or try later.", "Çeviri alınamadı. Bağlantını kontrol et veya daha sonra tekrar dene.")
    val translationNotice get() = t("When you translate, the lyrics are sent to Google Translate. No language pack is downloaded. Translations may contain mistakes.", "Çeviriyi başlattığında sözler Google Çeviri’ye gönderilir. Dil paketi indirilmez. Çeviri hata içerebilir.")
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
        "Sync playlists and likes. By default, Void Music also reads recent plays and sends songs played for at least 30 seconds. Change this in Settings.",
        "Listelerini ve beğenilerini eşitle. Void Music varsayılan olarak son dinlemelerini alır ve en az 30 saniye dinlediğin şarkıları gönderir. Ayarlar’dan kapatabilirsin."
    )
    val signedInNote get() = t(
        "Playlists and enabled history refresh every 30 minutes while Void Music is open.",
        "Void Music açıkken listeler ve etkinleştirdiğin geçmiş 30 dakikada bir yenilenir."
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
        "Void Music for Android. A port of the Void Mac app by Burak Sarıkaya (MIT). Audio is read with NewPipe Extractor, so this app is free software under the GPL-3.0 licence. It is not affiliated with YouTube or Google.",
        "Android için Void Music. Burak Sarıkaya'nın Void Mac uygulamasından (MIT) uyarlandı. Ses NewPipe Extractor ile okunur; bu yüzden uygulama GPL-3.0 lisanslı özgür yazılımdır. YouTube veya Google ile bağlantısı yoktur."
    )
    val version get() = t("Version", "Sürüm")

    val themeAdaptive get() = t("Adaptive", "Adaptif")
    val themeAdaptiveNote get() = t(
        "Colours follow the cover of the song that is playing.", "Renkler çalan şarkının kapağına göre değişir."
    )
    val themeNormal get() = t("Normal", "Normal")
    val themeNormalNote get() = t("Black and white, like the Void Music icon.", "Void Music simgesi gibi siyah ve beyaz.")

    // First run
    val welcome get() = t("Welcome to Void Music", "Void Music’e hoş geldin")
    val chooseTheme get() = t("Which theme would you like?", "Hangi temayı kullanmak istersin?")
    val changeLater get() = t("You can change this later in Settings.", "Bunu sonra Ayarlar'dan değiştirebilirsin.")
    val next2 get() = t("Continue", "Devam")
    val syncTitle get() = t("Sync with your Google account", "Google hesabınla eşitle")
    val syncNote get() = t(
        "Playlist changes and likes sync with YouTube Music. By default, Void Music also reads recent plays and sends songs played for at least 30 seconds. You can turn this off in Settings.",
        "Liste değişikliklerin ve beğenilerin YouTube Music ile eşitlenir. Void Music son dinlemelerini alır ve en az 30 saniye dinlediğin şarkıları gönderir. Geçmiş eşitlemesini Ayarlar’dan kapatabilirsin."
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
        "Void Music is not in a store, so it looks for a newer version itself when it starts.",
        "Void Music bir mağazada olmadığı için açılırken yeni sürüm var mı diye kendisi bakar."
    )
    val checkNow get() = t("Check for updates", "Güncellemeleri denetle")
    val upToDate get() = t("You have the newest version.", "En yeni sürümü kullanıyorsun.")
    val updateFailed get() = t("Could not check for updates.", "Güncelleme denetlenemedi.")
    fun updateReady(version: String) = if (turkish) "Void Music $version hazır" else "Void Music $version is ready"
    val updateNote get() = t(
        "The download opens in your browser. Open the file when it has finished to install it over this version; your library stays.",
        "İndirme tarayıcıda açılır. Bitince dosyayı açıp bu sürümün üzerine kur; arşivin yerinde kalır."
    )
    val download2 get() = t("Download", "İndir")
    val later get() = t("Later", "Sonra")
    val skipVersion get() = t("Skip this version", "Bu sürümü atla")

    // Choosing between the libraries of one sign-in
    val chooseAccount get() = t("Which account?", "Hangi hesap?")
    val chooseAccountNote get() = t(
        "Choose the YouTube Music account for playlists, likes and listening history.",
        "Çalma listelerini, beğenilerini ve dinleme geçmişini eşitlemek istediğin YouTube Music hesabını seç."
    )
    val accounts get() = t("Accounts", "Hesaplar")
    val accountsNote get() = t(
        "Playlists, likes and enabled history sync with this account. You can switch in Settings.",
        "Listeler, beğeniler ve açıksa dinleme geçmişi bu hesapla eşitlenir. Hesabı Ayarlar’dan değiştirebilirsin."
    )
    val accountsLoading get() = t("Getting your accounts…", "Hesapların getiriliyor…")
    val accountsFailed get() = t(
        "YouTube did not hand over the list of accounts on this sign-in.",
        "YouTube bu oturumdaki hesapların listesini vermedi."
    )
    val accountsContinue get() = t("Continue with the default account", "Varsayılan hesapla devam et")
    val accountsDetail get() = t("Copy details", "Ayrıntıyı kopyala")
    val switchAccount get() = t("Switch account", "Hesap değiştir")
    val onlyOneAccount get() = t(
        "This sign-in has only this one YouTube Music account.", "Bu oturuma bağlı yalnızca bu YouTube Music hesabı var."
    )
    fun syncedWith(name: String) = if (turkish) "Eşitlenen hesap: $name" else "Syncing with: $name"
    val inUse get() = t("In use", "Kullanılıyor")
    val ownChannel get() = t("Google account", "Google hesabı")
    val brandAccount get() = t("Brand account", "Marka hesabı")

    // Bringing lists in from elsewhere
    val importTitle get() = t("Import from Spotify", "Spotify'dan aktar")
    val spotifySignIn get() = t("Sign in with Spotify", "Spotify ile giriş yap")
    val spotifyMine get() = t("My Spotify playlists", "Spotify listelerim")
    val spotifySignInNote get() = t(
        "Sign in on Spotify's own page and pick from your playlists, private and long ones included. Void Music never sees your password.",
        "Spotify'ın kendi sayfasında giriş yap, gizli ve uzun olanlar dahil kendi listelerinden seç. Void Music şifreni görmez."
    )
    val spotifyOther get() = t("Without signing in", "Giriş yapmadan")
    val spotifyLists get() = t("Your Spotify playlists", "Spotify listelerin")
    val spotifyPick get() = t("Tap a playlist to bring it over.", "Aktarmak istediğin listeye dokun.")
    val spotifyReading get() = t("Getting your playlists…", "Listelerin getiriliyor…")
    fun spotifySongs(got: Int, total: Int) = when {
        total > 0 -> if (turkish) "$got / $total şarkı okundu" else "$got of $total songs read"
        got > 0 -> if (turkish) "$got şarkı okundu" else "$got songs read"
        else -> t("Opening the playlist…", "Liste açılıyor…")
    }
    val spotifyFailed get() = t(
        "The playlists could not be read from the Spotify page. Spotify may have changed it, or it is waiting for you to answer something.",
        "Listeler Spotify sayfasından okunamadı. Spotify sayfayı değiştirmiş olabilir ya da sayfa senden bir yanıt bekliyor."
    )
    val spotifyShowPage get() = t("Show the page", "Sayfayı göster")
    val spotifyHidePage get() = t("Hide the page", "Sayfayı gizle")
    val spotifySignOut get() = t("Sign out of Spotify", "Spotify'dan çık")
    val spotifyUnofficial get() = t(
        "This reads Spotify's web player, which Spotify does not offer for this purpose; it can stop working when they change it.",
        "Bu yol Spotify'ın web oynatıcısını okur; Spotify bunu bu amaçla sunmuyor, sayfayı değiştirirse çalışmayabilir."
    )
    val likedSongs get() = t("Liked Songs", "Beğenilen Şarkılar")
    val refresh get() = t("Refresh", "Yenile")
    val importShort get() = t("Bring a playlist over", "Çalma listesi getir")
    val importNote get() = t(
        "Paste the link of a Spotify playlist or album. In Spotify: Share, then Copy link. The list has to be public.",
        "Bir Spotify çalma listesinin ya da albümünün bağlantısını yapıştır. Spotify'da: Paylaş, sonra Bağlantıyı kopyala. Liste herkese açık olmalı."
    )
    val importHint get() = t("Spotify link", "Spotify bağlantısı")
    val importFetch get() = t("Find the list", "Listeyi getir")
    val importFile get() = t("Choose a file", "Dosya seç")
    val importFileNote get() = t(
        "For lists longer than 100 songs, or private ones: export the list as a CSV file (for example with Exportify) and choose that file here. A text file with one \"Artist - Song\" per line works too.",
        "100 şarkıdan uzun ya da gizli listeler için: listeyi CSV dosyası olarak dışa aktar (örneğin Exportify ile) ve o dosyayı burada seç. Her satırında \"Sanatçı - Şarkı\" olan bir metin dosyası da olur."
    )
    fun importCut(n: Int) = if (turkish) "Spotify bağlantıyla yalnızca ilk $n şarkıyı veriyor. Listenin tamamı için dosyadan aktar."
        else "Spotify only gives the first $n songs through a link. For the whole list, import from a file."
    val importStart get() = t("Import", "Aktar")
    val importToYouTube get() = t("Also create it in my YouTube Music account", "YouTube Music hesabımda da oluştur")
    fun importProgress(done: Int, total: Int) = if (turkish) "$done / $total şarkı aranıyor" else "Looking up song $done of $total"
    fun importDone(found: Int, total: Int) = if (turkish) "$total şarkıdan $found tanesi aktarıldı" else "$found of $total songs imported"
    val importMissed get() = t("Not found on YouTube Music", "YouTube Music'te bulunamayanlar")
    val importNothing get() = t("None of the songs could be found.", "Şarkıların hiçbiri bulunamadı.")
    val importFailed get() = t(
        "This list could not be read. It may be private, or the link may not be a playlist or album.",
        "Bu liste okunamadı. Gizli olabilir ya da bağlantı bir çalma listesi veya albüm olmayabilir."
    )
    val importEmptyFile get() = t("No songs were found in this file.", "Bu dosyada şarkı bulunamadı.")
    val importAnother get() = t("Import another", "Başka bir liste aktar")
    val openList get() = t("Open the playlist", "Çalma listesini aç")
    fun songCount(n: Int) = if (turkish) "$n şarkı" else if (n == 1) "1 song" else "$n songs"
    val stop get() = t("Stop", "Durdur")

    // Listening summary
    val recap get() = t("Your listening summary", "Dinleme özetin")
    val recapShort get() = t("Summary", "Özet")
    val recapTeaser get() = t("Your top songs and artists, as a story.", "En çok dinlediklerin, bir hikâye gibi.")
    val thisMonth get() = t("This month", "Bu ay")
    val thisYear get() = t("This year", "Bu yıl")
    val allTime get() = t("All time", "Tüm zamanlar")
    fun monthName(month: Int) = (if (turkish) listOf(
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
    ) else listOf(
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
    )).getOrElse(month - 1) { "" }
    fun recapTitle(span: app.nocturne.data.Span, year: Int, month: Int) = when (span) {
        app.nocturne.data.Span.Month -> if (turkish) "${monthName(month)} özetin" else "Your ${monthName(month)}"
        app.nocturne.data.Span.Year -> if (turkish) "$year özetin" else "Your $year"
        app.nocturne.data.Span.All -> if (turkish) "Tüm zamanların" else "All your time in Void Music"
    }
    val recapIntro get() = t("Here is what you listened to.", "Neler dinlediğine bir bakalım.")
    /** Capitals the way the language writes them: i becomes İ in Turkish. */
    fun upper(text: String) = text.uppercase(if (turkish) java.util.Locale("tr") else java.util.Locale.ROOT)
    /** The title of the summary in two parts: the big word and what goes under it. */
    fun recapParts(span: app.nocturne.data.Span, year: Int, month: Int): Pair<String, String> = when (span) {
        app.nocturne.data.Span.Month -> monthName(month) to t("in review", "özetin")
        app.nocturne.data.Span.Year -> "$year" to t("in review", "özetin")
        app.nocturne.data.Span.All -> t("All time", "Tüm zamanlar") to t("in review", "özetin")
    }
    fun firstSong(span: app.nocturne.data.Span) = when (span) {
        app.nocturne.data.Span.Month -> t("You started the month with", "Aya bununla başladın")
        app.nocturne.data.Span.Year -> t("You opened the year with", "Yılı bununla açtın")
        app.nocturne.data.Span.All -> t("Your first song in Void Music", "Void Music’teki ilk şarkın")
    }
    fun dayOf(day: Int, month: Int) = if (turkish) "$day ${monthName(month)}" else "${monthName(month)} $day"
    val journey get() = t("The road of your number one", "Bir numaranın yolculuğu")
    fun journeyPeakMonth(month: Int) = if (turkish) "En çok ${monthName(month)} ayında dinledin" else "It peaked in ${monthName(month)}"
    fun journeyPeakDay(day: Int, month: Int) = if (turkish) "En çok ${dayOf(day, month)} günü dinledin" else "It peaked on ${dayOf(day, month)}"
    val soundOn get() = t("Sound on", "Sesi aç")
    val soundOff get() = t("Sound off", "Sesi kapat")
    val tapToContinue get() = t("Tap to go on, hold to pause", "İlerlemek için dokun, durdurmak için basılı tut")
    val youListened get() = t("You listened for", "Toplam")
    val minutesWord get() = t("minutes", "dakika")
    val minutesTail get() = t("of music.", "müzik dinledin.")
    fun hoursOf(hours: Int) = if (turkish) "Bu, yaklaşık $hours saat eder." else "That is about $hours hours."
    fun daysNonStop(days: String) = if (turkish) "Hiç durmadan $days gün demek." else "$days days without a pause."
    val topArtist get() = t("Your number one artist", "Bir numaralı sanatçın")
    fun minutesTogether(n: Int) = if (turkish) "$n dakika birlikteydiniz" else "$n minutes together"
    val topArtists get() = t("The artists you kept coming back to", "Dönüp dolaşıp geldiğin sanatçılar")
    val topSong get() = t("Your song", "Senin şarkın")
    fun playedTimes(n: Int) = if (turkish) "$n kez çaldın" else if (n == 1) "Played once" else "Played $n times"
    val topSongs get() = t("Your top songs", "En çok dinlediğin şarkılar")
    val whenYouListen get() = t("When you listen", "Ne zaman dinliyorsun")
    fun dayPart(part: Int) = when (part) {
        0 -> t("Night owl", "Gece kuşu")
        1 -> t("Early bird", "Sabah insanı")
        2 -> t("Afternoon listener", "Öğleden sonracı")
        else -> t("Evening listener", "Akşamcı")
    }
    fun dayPartNote(part: Int) = when (part) {
        0 -> t("Most of your music plays while others sleep.", "Müziğinin çoğu herkes uyurken çalıyor.")
        1 -> t("Your day starts with music.", "Günün müzikle başlıyor.")
        2 -> t("Your afternoons have a soundtrack.", "Öğleden sonraların müzikli geçiyor.")
        else -> t("Evenings are when your music plays.", "Müziğin en çok akşamları çalıyor.")
    }
    fun peakHour(hour: Int) = if (turkish) "En yoğun saat: %02d:00".format(hour) else "Busiest hour: %02d:00".format(hour)
    val inNumbers get() = t("In numbers", "Sayılarla")
    val differentSongs get() = t("different songs", "farklı şarkı")
    val differentArtists get() = t("different artists", "farklı sanatçı")
    val daysWithMusic get() = t("days with music", "müzikli gün")
    val longestStreak get() = t("days in a row", "gün üst üste")
    fun bestDay(day: Int, month: Int, minutes: Int) =
        if (turkish) "En çok dinlediğin gün $day ${monthName(month)}: $minutes dakika" else "Your biggest day was ${monthName(month)} $day: $minutes minutes"
    val recapEnd get() = t("That was your summary", "İşte özetin")
    val playTop get() = t("Play my top songs", "En çok dinlediklerimi çal")
    val saveTop get() = t("Make it a playlist", "Çalma listesi yap")
    val shareRecap get() = t("Share", "Paylaş")
    val shareFailed get() = t("The picture could not be shared.", "Resim paylaşılamadı.")
    val recapEmpty get() = t(
        "Your summary fills up as you listen. Void Music counts what you play from this version on, and only on this phone.",
        "Özetin dinledikçe dolar. Void Music, bu sürümden itibaren çaldıklarını sayıyor; sayım yalnızca bu telefonda kalır."
    )
    val recapEmptySpan get() = t("Nothing was played in this period yet.", "Bu dönemde henüz bir şey çalınmadı.")
    fun topOf(title: String) = if (turkish) "$title: en çok dinlenenler" else "$title: top songs"
    val minutesShort get() = t("min", "dk")
    val topArtistShort get() = t("Top artist", "Bir numara")

    /** 1.406 in Turkish, 1,406 in English. */
    fun grouped(n: Int) = "%,d".format(java.util.Locale.US, n).let { if (turkish) it.replace(',', '.') else it }
    val recapTile get() = t("Your listening", "Dinlediklerin")
    val importTile get() = t("Import a list", "Liste aktar")
    val smartMixNeedsFade get() = t("Sets the transition to 8 seconds when it is off.", "Geçiş kapalıysa 8 saniyeye ayarlar.")

    // Smart transitions
    val smartMix get() = t("Smart mix", "Akıllı geçiş")
    val smartMixNote get() = t(
        "Mixes one song into the next the way a DJ would. It skips the silence and the fade at a song's end. When the tempos are close it eases the old song to the new tempo, lays the beats on top of each other, swaps the basses on a beat and sweeps the old song out; when they are not, the old song thins out and leaves on an echo. Skipping to another song gets a short way out instead of a cut. The slider sets the longest two songs may play together.",
        "Bir şarkıyı sonrakine bir DJ gibi bağlar. Şarkı sonundaki sessizliği ve sönmeyi atlar. Tempolar yakınsa eski şarkıyı yeni tempoya kaydırır, vuruşları üst üste bindirir, basları vuruşta değiştirir ve eski şarkıyı filtreyle süpürür; tempolar uymuyorsa eski şarkı incelip yankıyla çıkar. Başka şarkıya geçtiğinde de eskisi kesilmez, kısa bir kapanışla gider. Kaydırıcı iki şarkının en fazla ne kadar birlikte çalacağını belirler."
    )
    fun mixStyle(style: app.nocturne.audio.MixStyle) = when (style) {
        app.nocturne.audio.MixStyle.Beat -> t("Beats matched", "Ritim eşlendi")
        app.nocturne.audio.MixStyle.Blend -> t("Beat carried over", "Ritim alttan sürüyor")
        app.nocturne.audio.MixStyle.Filter -> t("Filter and echo", "Filtre ve yankı")
        app.nocturne.audio.MixStyle.Smooth -> t("Smooth blend", "Yumuşak geçiş")
        app.nocturne.audio.MixStyle.Quick -> t("Short blend", "Kısa geçiş")
    }
    /** "125 → 122 BPM", or nothing when a tempo is not known. */
    fun mixTempo(from: Double, to: Double) =
        if (from > 0 && to > 0) "%.0f → %.0f BPM".format(java.util.Locale.US, from, to) else ""
    val recentMixes get() = t("Recent transitions", "Son geçişler")
    val recentMixesNone get() = t(
        "None yet. They are listed here as one song runs into the next with smart mix on.",
        "Henüz yok. Akıllı geçiş açıkken bir şarkı sonrakine bağlandıkça burada listelenir."
    )
    fun mixCount(n: Int) = if (n == 0) t("None yet", "Henüz yok") else t("$n listed", "$n geçiş")
    /** One transition in words, for the list and for copying. */
    fun mixLine(style: app.nocturne.audio.MixStyle, from: Double, to: Double, speed: Double, overlap: Double, cut: Double, silence: Double): String {
        fun one(v: Double) = "%.1f".format(java.util.Locale.US, v).let { if (turkish) it.replace('.', ',') else it }
        val parts = ArrayList<String>()
        parts += mixStyle(style)
        mixTempo(from, to).let { if (it.isNotEmpty()) parts += it }
        if (speed != 1.0) {
            val change = one(kotlin.math.abs(speed - 1) * 100)
            parts += if (speed > 1) t("sped up $change%", "%$change hızlandı") else t("slowed $change%", "%$change yavaşladı")
        }
        parts += t("${one(overlap)} s together", "${one(overlap)} sn birlikte")
        if (cut >= 0.5) parts += t("${one(cut)} s of the ending left out", "sondan ${one(cut)} sn atıldı")
        if (silence >= 0.5) parts += t("${one(silence)} s of silence skipped", "${one(silence)} sn sessizlik atlandı")
        return parts.joinToString(" · ")
    }
    val copy get() = t("Copy", "Kopyala")
    val copied get() = t("Copied", "Kopyalandı")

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
