# Void Mobile

[Android için indir](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk) · [macOS uygulaması](https://github.com/mephistoggz/void-music) · [English](README.md)

Kotlin ve Jetpack Compose ile yazılmıştır; Mac penceresinin kopyası değildir, telefon için tasarlanmıştır. Arayüz Türkçe ve İngilizcedir.

<p align="center">
  <img src="screenshots/home.png" width="19%" alt="Android için Void: adaptif temayla ana sayfa">
  <img src="screenshots/player.png" width="19%" alt="Android için Void: şimdi çalıyor ekranı">
  <img src="screenshots/playlist.png" width="19%" alt="Android için Void: çalma listesi">
  <img src="screenshots/library.png" width="19%" alt="Android için Void: arşiv">
  <img src="screenshots/themes.png" width="19%" alt="Android için Void: ilk açılışta tema seçimi">
</p>
<p align="center">
  <img src="screenshots/equalizer.png" width="19%" alt="Android için Void: ekolayzer">
  <img src="screenshots/sound.png" width="19%" alt="Android için Void: ses ayarları">
  <img src="screenshots/sleep.png" width="19%" alt="Android için Void: uyku zamanlayıcısı">
  <img src="screenshots/crop.png" width="19%" alt="Android için Void: liste kapağını kırpma">
</p>

**İndir:** [Void.apk](https://github.com/mephistoggz/void-mobile/releases/latest/download/Void.apk) (Android 8.0 ve üzeri, 12 MB). Dosyayı telefonda açın ve Android sorduğunda kuruluma izin verin. Yeni sürüm çıktığında uygulama haber verir.

- **Arama, Keşfet ve Listeler.** API anahtarı olmadan şarkı, çalma listesi, sanatçı ve albüm araması.
- **Arka planda çalma.** Ekran kapalıyken müzik sürer; bildirim, kilit ekranı, kulaklık ve Bluetooth düğmeleri çalışır. Ana ekran aracı ve Android Auto desteği vardır.
- **İndirme.** Şarkıları ve bütün çalma listelerini çevrimdışı dinlemek için kaydedebilirsiniz.
- **YouTube Music hesabı.** Bir kez oturum açınca çalma listeleriniz ve beğenileriniz iki yönlü eşitlenir. Uygulamada oluşturulan liste YouTube Music’te de oluşur; silinen liste bir uyarıdan sonra orada da silinir.
- **İki tema.** Normal tema simge gibi siyah ve beyazdır. Adaptif tema renklerini çalan şarkının kapağından yavaşça alır.
- **Çalma listeleri.** Listeye kendi kapak resminizi koyup kırpabilir, listeleri ve içlerindeki şarkıları sürükleyip bırakarak sıralayabilirsiniz.
- **Ses.** Hazır ayarları olan beş bantlı ekolayzer, ses seviyesi dengeleme ve şarkılar arasında yumuşak geçiş.
- **Uyku zamanlayıcısı.** Müziği seçilen süre sonunda ya da şarkı bitince, sesi yavaşça kısarak durdurur.
- **Arşiv.** Favoriler, geçmiş, ana sayfada son dinlenen listeler ve şarkılar, telefondaki ses dosyaları ve LRCLIB’den gelen eşzamanlı şarkı sözleri.

Android uygulaması Mac uygulamasından farklı çalışır. Gömülü YouTube oynatıcısı yerine ses akışını doğrudan çalar ([NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) ile) ve indirme yapabilir. Bu, YouTube kullanım koşullarına aykırıdır; bu yüzden uygulama Google Play’de yer alamaz, APK olarak kurulur ve YouTube bir şeyi değiştirdiğinde çalışmayabilir.

APK’yı kendiniz derlemek için JDK 21 ve Android SDK gerekir:

```sh
./gradlew :app:assembleRelease
```

İmzalama, testler ve kod düzeni için [derleme notlarına](README.md#building) bakın. `void-mobile` deposundaki kod, NewPipeExtractor’a bağlandığı için ayrı olarak [GPL-3.0](https://github.com/mephistoggz/void-mobile/blob/main/LICENSE) ile lisanslıdır; Mac uygulamasından alınan kısımlar MIT olarak kalır ([NOTICE](https://github.com/mephistoggz/void-mobile/blob/main/NOTICE)).
