<h1 align="center">Void Mobile</h1>

<p align="center">YouTube Music listelerini yola çıkmadan indir. Metroda çevrimdışı dinle, arabada Android Auto ile kaldığın yerden devam et.</p>

<p align="center"><strong><a href="https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk">Android için indir (APK)</a></strong> &nbsp;·&nbsp; Android 8.0+</p>

<p align="center"><a href="https://github.com/mephistoggz/void-mobile/releases">Sürüm notları</a> · <a href="https://github.com/mephistoggz/void-music">Mac uygulaması</a> · <a href="https://mephistoggz.github.io/void-music/tr/">Web sitesi</a> · <a href="README.md">English</a></p>

<p align="center">
  <a href="screenshots/home.png"><img src="screenshots/home.png" width="154" alt="Ana ekran"></a>
  <a href="screenshots/player.png"><img src="screenshots/player.png" width="154" alt="Oynatıcı"></a>
  <a href="screenshots/library.png"><img src="screenshots/library.png" width="154" alt="Arşiv"></a>
  <br><sub>Ana ekran, oynatıcı ve arşiv. Tam boy görmek için bir görsele dokun.</sub>
</p>

## İlk kullanım

1. Android 8.0 veya üzeri telefonuna [Void.apk](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk) dosyasını indir.
2. APK’yı aç. Android sorarsa tarayıcına veya dosya yöneticine uygulama yükleme izni ver.
3. Void’i aç, temayı seç ve bir şarkı ara. Listelerini ve beğenilerini eşitlemek istediğinde YouTube Music hesabına giriş yap.

## Bir listeyi çevrimdışı dinle

Çalma listesini açıp **Tümünü indir** düğmesine dokun. İndirme tamamlandığında **Arşiv → İndirilenler** bölümünden listeye kaydettiğin parçaları dinleyebilirsin. Tek şarkı için oynatıcıdaki **İndir** düğmesini kullan.

## Android’de dinleme

- **Kataloğu keşfet.** Şarkı, sanatçı, albüm veya liste ara. Keşfet’ten yeni çıkanlara, Listeler’den bölgesel sıralamalara ulaş.
- **Yerel arşiv.** Telefonundaki ses dosyalarını çal, favorilerine ve dinleme geçmişine dön.
- **Listelerini düzenle.** Listeleri ve içlerindeki şarkıları sürükleyerek sırala. Kapak seçip kırp. Oturum açtığında listelerin ve beğenilerin eşitlenir. Hesap listesini silmeyi onaylarsan o liste YouTube Music’ten de silinir.

### Ses ve oynatma

- **Sesi ayarla.** Hazır ayarlı beş bantlı ekolayzeri kullan, parçalar arasındaki ses farkını dengele veya geçişleri 12 saniyeye kadar yumuşat.
- **Çalmayı kontrol et.** Kilit ekranından, bildirimden, ana ekran aracından veya kulaklığından oynatmayı yönet. Android Auto ile arabadan arşive göz at, şarkı ara ve kaldığın yerden devam et.
- **Uyku zamanlayıcısı kur.** 15–90 dakika arasından bir süre seç veya şarkının sonunda durdur. Ses, durmadan önce yavaşça kısılır.
- **Sözleri takip et.** LRCLIB’den gelen sözler müzikle birlikte ilerler. Siyah-beyaz temayı kullan veya renkleri albüm kapağına uyarla. Arayüz Türkçe ve İngilizceyi destekler.

## Uygulamadan görüntüler

Liste kapakları ve temalar

<p align="center">
  <a href="screenshots/playlist.png"><img src="screenshots/playlist.png" width="154" alt="Çalma listesi"></a>
  <a href="screenshots/themes.png"><img src="screenshots/themes.png" width="154" alt="Temalar"></a>
  <a href="screenshots/crop.png"><img src="screenshots/crop.png" width="154" alt="Kapak düzenleyici"></a>
</p>

Ekolayzer, ses ayarları ve uyku zamanlayıcısı

<p align="center">
  <a href="screenshots/equalizer.png"><img src="screenshots/equalizer.png" width="154" alt="Ekolayzer"></a>
  <a href="screenshots/sound.png"><img src="screenshots/sound.png" width="154" alt="Ses ayarları"></a>
  <a href="screenshots/sleep.png"><img src="screenshots/sleep.png" width="154" alt="Uyku zamanlayıcısı"></a>
</p>

## Geliştirme

<details>
<summary>Derleme, test ve sürüm hazırlama adımlarını göster</summary>

JDK 21, Android SDK Platform 35 ve Build Tools 35 gerekir. SDK yolunu `local.properties` dosyasında `sdk.dir` ile belirt.

```sh
git clone https://github.com/mephistoggz/void-mobile.git
cd void-mobile
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

APK’nın kaydedildiği konum `app/build/outputs/apk/release/app-release.apk`. Ağ servislerini de sınamak için test komutuna `-Plive` ekle. Ekran görüntüsü almak için kullanacağın ek seçenekler `-Pshots --tests '*ScreensTest*'`.

Sürüm imzalamak için anahtar deposunu `signing/` altına koy. `signing/signing.properties` içinde `storeFile`, `storePassword`, `keyAlias` ve `keyPassword` alanlarını tanımla. Bu dosya yoksa derleme hata ayıklama anahtarını kullanır. Kurulu APK’nın üzerine güncelleme yüklemek için aynı imza anahtarı gerekir.

APK’yı `Void.apk` adıyla yayımla ve uygulama içi güncelleme denetimi için [version.json](version.json) dosyasını güncelle. 1.2.0 kullanıcılarına ulaşmak için [eski güncelleme dosyasını](https://github.com/mephistoggz/void-music/blob/main/android/version.json) da güncelle.

</details>

## Kaynak kodu ve lisans

[Kotlin kaynaklarında](app/src/main/java/app/nocturne) Compose arayüzü, Media3 oynatma servisi, ses işleme ve indirme kuyruğu ayrı klasörlerdedir. Çevrimiçi oynatma [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) kullanır ve YouTube’daki değişikliklerden etkilenebilir.

Void Mobile [GPL-3.0](LICENSE) lisansıyla dağıtılır. Mac uygulamasından uyarlanan bölümler MIT lisansını korur. Atıflar [NOTICE](NOTICE) dosyasındadır.
