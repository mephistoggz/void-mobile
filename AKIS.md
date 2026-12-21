# Void Mobile 1.3.1

Bu sürüm 1.3.0 kaynaklarından derlenir. Paket adı `app.nocturne`, sürüm kodu 10.

## Akış

Ana sayfada **Akış** düğmesine dokun. Her kart şarkının ortasına yakın bir yerden en fazla 20 saniye çalar. Yukarı kaydırarak geçebilir, aşağı kaydırarak geri dönebilir, kapağa dokunarak duraklatabilir veya kalple favorilerine ekleyebilirsin. **Tamamını çal** parçayı normal oynatıcıda baştan açar.

Öneriler Void’deki son şarkıların, dinleme istatistiklerinin ve eşitleme açıksa YouTube Music’ten gelen son dinlemelerin üzerinden hazırlanır. Sık dinlediklerin ve farklı sanatçılar önceliklidir. Yerel müziklerin için sanatçı ve parça adıyla çevrimiçi arama yapılır. Dinleme geçmişi yoksa önce bir şarkı dinle. Akış rastgele popüler parçalarla doldurulmaz.

Eşleşen video kimlikleri ve normalleştirilmiş sanatçı ile parça adları elenir. Daha önce çalınan önizlemelerden son 1000 tanesi ayrıca hatırlanır. Çevrimiçi geçmiş tüm yılları kapsamayabilir. Başka adla yüklenen kayıtlar bu filtreden geçebilir. Önizlemeler dinleme istatistiklerine veya YouTube Music geçmişine yazılmaz. Kalp düğmesi, normal favorilerle aynı şekilde bağlı hesabı da günceller.

## Şarkıyı bul

Ana sayfada **Şarkıyı bul → Dinlemeye başla** yolunu izle. Mikrofon izni verdiğinde 8 saniye boyunca ortamdaki ses dinlenir. Kapatmak işlemi iptal eder. Ham ses dosyaya yazılmaz. Cihazda çıkarılan akustik parmak izi Shazam’ın resmî olmayan web bağlantısına gönderilir. Sonuçtaki **Ara** düğmesi sanatçı ve şarkı adıyla Void aramasını açar.

## Hesap

**Ayarlar → Hesap** bölümünde YouTube Music’e giriş yap. Geçmişi alma ve gönderme varsayılan olarak açıktır. İlk kez giriş yapıldığında veya mevcut oturum geri yüklendiğinde otomatik olarak çalışır. Gönderim tek başına kapatılabilir. Geçmişi alma kapatılınca gönderim de durur.

- **YouTube Music geçmişi** son dinlemeleri getirir. Arşivdeki Geçmiş sayfasında önce yerel kayıtlar, sonra YouTube Music’ten gelen ek parçalar görünür. Uygulama açıkken yaklaşık 30 dakikada bir yenilenir. **Şimdi eşitle** ile de yenileyebilirsin.
- **Dinlediklerimi YouTube Music’e gönder** yalnızca açık olduğunda, normal oynatıcıda en az 30 saniye dinlenen çevrimiçi parçaları duraklatma, parça geçişi veya oynatma sonu sırasında iletmeyi dener. Gönderim başarısız olursa Ayarlar’da bilgi görünür. Önceki dinlemeler toplu olarak gönderilmez.

Hesap değişiminde eski hesaptan gelen kayıtlar temizlenir. Ayarlar cihazda korunur. Alınan geçmiş yalnızca bellekte tutulur. Yerel geçmişi temizlemek YouTube Music’teki kayıtlara ve dinleme özeti istatistiklerine dokunmaz. İki servis de kullandıkları web arayüzünü değiştirirse ilgili özellik çalışmayabilir.

## Derleme ve kontrol

JDK 17, Android SDK 35 ve projenin Gradle sarmalayıcısı kullanılır. Kaynak arşivi özel anahtar veya parola içermez. İmzalı güncelleme için kendi anahtarını ve signing.properties dosyanı proje kökündeki signing dizininde yerel olarak tut. Anahtarsız release derlemeleri projenin mevcut ayarı gereği debug anahtarına döner.

```sh
./gradlew testDebugUnitTest --tests '*DiscoveryTest'
./gradlew assembleRelease
```

Cihaz kontrolünde geçmişi bilinen bir hesapla eşitlemenin açık geldiğini doğrula, daha önce dinlenmiş bir şarkının Akış’a girmediğini doğrula. İki kart kaydır, uygulamayı arka plana al ve önizlemenin sustuğunu kontrol et. Tanıma ekranında hem mikrofon iznini reddetmeyi hem de çalan bir şarkıyla eşleşmeyi dene. Hesaba gönderimi kontrol etmek için bir çevrimiçi parçayı en az 30 saniye çal, duraklat ve YouTube Music’te geçmişi yenile.
