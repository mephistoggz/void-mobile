# Void Music 1.5.2

Paket adı `app.nocturne`, sürüm kodu 16. 1.5.1 ile aynı anahtarla imzalandı.

## İlk kurulum ve oynatıcı

İlk kurulumda Adaptif tema seçili gelir. Mevcut tema tercihi güncellemede korunur. Hazır çalma listeleri artık oluşturulmaz. Eski hazır listelerden adı, içeriği, parça sırası veya kapağı değiştirilmiş olanlar kişisel liste olarak kalır.

**Ayarlar → Oynatma → Canvas** varsayılan olarak kapalıdır. Açıldığında tam ekran oynatıcıda, uygun bir klip bulunursa 6. saniyeden başlayan sekiz saniyelik bölüm sessiz döner. Klibin sesi devre dışıdır. Video bulunamazsa kapak görünür. Mobil veri kullanabilir. Yerel dosyalarda çalışmaz.

Kapak veya Canvas açıkken yukarı kaydırarak sıradaki, aşağı kaydırarak önceki parçaya geçebilirsin. Sözler ve sıra kendi içinde kayar. Canvas açıkken görüntünün ortasına dokunmak kontrolleri gizler. Tekrar dokunmak geri getirir. Video ekranı kaplar. Ses kesintisiz 1,8 saniye oynadıktan sonra yeni klip araması başlar. Şarkıyı başa sarmak Canvas döngüsünü başa almaz. Arka planda görüntü duraklatılır ve 30 saniyeden sonra oynatıcı serbest bırakılır. Son klip bilgisi ve varsa görüntüsü yeniden kullanılmak üzere bellekte kısa süre tutulur.

## Akış

Akış açıkken 12 saniye boyunca oynatma ilerlemezse tekrar deneme seçeneği görünür. Arka arkaya elenen videolar süreyi uzatmaz. Sekmeden çıkıldığında bekleyen radyo istekleri iptal edilir. Aynı mod ve geçmişle üç dakika içinde geri dönersen hazır önerilerden en fazla sekizi yeniden kullanılabilir. Klip ve AMV modlarında Normal moda da geçebilirsin. Öneriler yüklenmezse veya oynatma başlamazsa Yeniden dene ile yeni bir oturum başlatabilirsin.

Alt menü Akış açıkken de görünür. Alt menüde **Ana Sayfa → Ara → Akış → Arşiv** sıralaması var. Ana sekmeler arasında sağa veya sola kaydırabilirsin. Keşif, ana sayfada Şarkıyı bul’un yanında.

Akış’ta yukarı kaydırarak sonraki şarkıya, aşağı kaydırarak öncekine geç. Tek dokunuş duraklatır veya devam ettirir. Çift dokunuş favorilere ekler. Sağdaki kalbin altında yer alan **Listeye ekle** simgesiyle mevcut bir listeyi seçebilir veya yeni bir liste oluşturabilirsin. Liste seçimi sırasında önizleme durur. **Tamamını çal** ve liste işlemleri her zaman önerilen asıl kaydı kullanır.

Akış, uygulama temasından bağımsız olarak beyaz kontroller ve karartılmış kenarlar kullanır. Seçtiğin modun altında beyaz bir çizgi görünür.

- **Klip** ilk açılışta seçilidir. Öncelik resmî müzik videolarındadır. Sanatçı kanalındaki etiketsiz klipler ve diğer uygun videolar da değerlendirilebilir.
- **AMV** şarkının ismiyle anime müzik videoları arar. Sanatçının yazılmadığı bazı videoları da başlık ve süreye göre değerlendirir. Eşleşmeler hatalı olabilir.
- **Normal** hareketli kapakla yalnızca sesi çalar. Son seçtiğin mod hatırlanır.

Her önizleme en fazla 20 saniye sürer. Ses her modda önerilen şarkının kendisinden gelir. Video ayrı ve sessiz oynar. Kliplerin farklı girişleri veya kısa montajlar nedeniyle görüntü müziğe tam uymayabilir. Klip ve Canvas için sanatçı, VEVO ve bazı plak şirketi kanalları aranır. Kanal adı ve başlık üzerinden yapılan denetim kesin doğrulama sağlamaz. Yatay videolar dikey alana ortalanıp kırpılır. AMV için yalnızca dikey videolar seçilir. Ölçümsüz Wi-Fi’da 720p, diğer bağlantılarda varsa 480p tercih edilir. AMV için her bağlantıda 720p aranır. İki aramanın sonuçları birleştirilir. Şarkıyla en iyi eşleşen en fazla dört adaydan ölçü ve süre koşullarını karşılayanlar arasında görünen beğeni sayısı en yüksek olan seçilir. Sayılar eşitse veya hepsi gizliyse eşleşme sırası kullanılır.

Akış, sıradaki kartı oynatıcıda hazırlar. Arkasındaki dokuz videonun her birinden ölçümsüz Wi-Fi’da en fazla 512 KiB, diğer bağlantılarda 256 KiB önceden indirir. Bu sırada yalnızca iki ön yükleme aynı anda çalışır. Video önbelleği 16 MiB ile sınırlıdır. Öneriler dinleme geçmişine bağlı kalır. İlk açılış, art arda hızlı kaydırma, az sayıda dikey eşleşme veya zayıf bağlantıda bekleme olabilir. Önyükleme mobil veri kullanır.

Basılı tutarak geçici olarak 2× hızda oynat. Üç nokta menüsündeki **İlgileniyorum** ve **İlgilenmiyorum** seçimleri sonraki önerileri etkiler. İlgilenmediğin şarkı hemen geçilir. Sağ üstteki saatten **Akış geçmişi** açılır. Oynatılan son 1000 farklı önizleme tutulur. 1.4.0 dönemindeki kayıtların sadece bilgileri bulunanları görünebilir.

İlk üç saniye içinde geçtiğin ve en az 18 saniye dinlediğin kartlar sonraki öneri gruplarını etkiler. Bu tercihler telefonda tutulur ve yerel dinleme geçmişini temizlediğinde silinir.

## Ana sayfa ve Keşif

Son dinlenen listeler için YouTube Music geçmişi ve yeniden dinleme bölümleri taranır. Dinlenen şarkılardan liste tahmini yapılmaz.

Favoriler ve İndirilenler Arşiv’dedir. Keşif’te geçmişe göre en fazla 30 öneri, ruh hâli seçenekleri, son dinlemelerinde olmayan favoriler ve iki haftanın dinleme süresi karşılaştırması yer alır. Yeniler ve Listeler sekmeleri de buradadır.

## Şarkı sözleri

**Okunuş**, İngilizce için CMUdict tabanlı Türkçe bir telaffuz yaklaşımı kullanır. Sözlük lisansı uygulamanın assets/speech klasöründedir. Kiril harfleri ve bazı Asya yazıları için yaklaşık harf dönüşümü bulunur. Her dil ve özel isim desteklenmez. Okunuş için sözler cihazdan çıkmaz. **Söz paylaş** ile görünür metinden en fazla dört satır seçip 1080 × 1920 PNG oluştur.

## Şarkı sözü çevirisi

Oynatıcıda **Şarkı sözleri → Sözleri çevir** yolunu izle. Solda otomatik algılama veya şarkının dili, sağda hedef dil yer alır. **Google ile çevir** seçildiğinde metin ve dil bilgileri Google Çeviri’nin web bağlantısına gönderilir. Çeviri isteğine YouTube hesabı, parça kimliği, zaman damgaları veya ses eklenmez. Dil paketi ve API anahtarı gerekmez. Google bu resmî olmayan bağlantıyı değiştirebilir veya istekleri sınırlayabilir. Çeviri gelmezse orijinal sözler kullanılabilir.

Sözler sığdığında tek istekte gönderilir. Uzun metinlerde komşu bölümler son iki satırı paylaşır. Zamanlamayı korumak için satır sayısı değişen kısımlar küçük gruplarla yeniden denenir. Tekrarlanan sözler ilk karşılığını korur. Deyimler, argo ve karışık diller hatalı çevrilebilir. En son altı çeviri yalnızca uygulama belleğinde saklanır. Çeviri tamamlandığında yalnızca seçtiğin dildeki sözler görünür. Satır zamanları ve satıra dokununca o bölüme atlama korunur. Orijinal metne dönmek için **Orijinal** düğmesine dokun. Çeviri sağlayıcısının bilgilerine dil seçiminin yanındaki bilgi simgesinden ulaşabilirsin.

## Öneriler

Öneriler Void’deki son şarkıların, dinleme istatistiklerinin ve eşitleme açıksa YouTube Music’ten gelen son dinlemelerin üzerinden hazırlanır. Sık dinlediklerin ve farklı sanatçılar önceliklidir. Yerel müziklerin için sanatçı ve parça adıyla çevrimiçi arama yapılır. Dinleme geçmişi yoksa önce bir şarkı dinle. Akış rastgele popüler parçalarla doldurulmaz.

Eşleşen video kimlikleri ve normalleştirilmiş sanatçı ile parça adları elenir. Daha önce çalınan önizlemelerden son 1000 tanesi ayrıca hatırlanır. Çevrimiçi geçmiş tüm yılları kapsamayabilir. Başka adla yüklenen kayıtlar bu filtreden geçebilir. Önizlemeler dinleme istatistiklerine veya YouTube Music geçmişine yazılmaz. Kalp düğmesi, normal favorilerle aynı şekilde bağlı hesabı da günceller.

## Şarkıyı bul

Ana sayfada **Şarkıyı bul → Dinlemeye başla** yolunu izle. Mikrofon izni verdiğinde 8 saniye boyunca ortamdaki ses dinlenir. Kapatmak işlemi iptal eder. Ham ses dosyaya yazılmaz. Cihazda çıkarılan akustik parmak izi Shazam’ın resmî olmayan web bağlantısına gönderilir. Sonuçtaki **Ara** düğmesi sanatçı ve şarkı adıyla Void aramasını açar.

Android 13 ve sonrasında ilk kurulumda veya **Ayarlar → Kişiselleştirme** üzerinden **Void Echo** şarkı tanıma kutucuğunu Hızlı Ayarlar’a ekleme isteği gönderebilirsin. Sistem panelinin düzenleme menüsünden de eklenebilir. İzin verilmişse kutucuk Void’i açıp tanımayı başlatır.

## Ana ekran widget’ları

**Ayarlar → Kişiselleştirme** bölümünden Void veya Aura’yı seç. Void ailesinde yedi düzen, Aura’da kare, yatay, dikey ve yuvarlak Plak seçenekleri var. Boyutları karşılaştırmak için önizlemeye bakıp **Ana ekrana ekle** düğmesine dokun. Başlatıcı bu işlevi desteklemiyorsa ana ekrana basılı tutarak widget menüsünden ekleyebilirsin. Ana ekrandaki son boyut başlatıcının verdiği alana bağlıdır. Arka plan şeffaflığı tüm widget’ları etkiler.

Dalga simgesine dokunarak şarkı sözleri, sıra, söz paylaşımı ve Mood Mix arasında geç. Çarpı düğmesiyle oynatıcıya dön. Sıradaki üç parçadan birine dokunarak ona geçebilir veya yanındaki çarpıyla onu çıkarabilirsin. Sözler bulunduğunda ilgili satırları paylaşabilir, görsel olarak kaydedebilir ya da çevrimiçi şarkının zaman damgalı bağlantısını kopyalayabilirsin. Hikâye seçeneği Instagram’ı açmayı dener. Uygulama bulunamazsa sistemin paylaşım menüsü açılır.

Mood Mix bölümündeki çizgiler beş kademelidir. Enerji, tempo ve ruh hâli seçiminle sanatçı adına göre şarkı araması yapılır. Bu değerler aramayı yönlendirir. Ses analizi veya gerçek BPM ölçümü yapılmaz. Oynat düğmesi mevcut sırayı sonuçlarla değiştirir.

## Görünüm ve ses

Kişiselleştirme bölümünde Klasik, Mor, Turkuaz ve Mercan simgeleri ile tüm widget’lar için ortak arka plan şeffaflığı bulunur. Telefonun başlatıcısı yeni simgeyi geç gösterebilir.

Wi-Fi ve mobil veri için ayrı kalite seçilir. Tasarruf 64, Normal 128 kb/sn’ye kadar sunulan seçenekleri önceliklendirir. Daha düşük seçenek yoksa en düşük akış kullanılır. Yüksek, en yüksek sıkıştırılmış akışı seçer. Kayıpsız, gerçekten FLAC veya ALAC sunulursa onu, aksi halde en yüksek mevcut kaliteyi seçer. HLS kurtarma yayını kendi kalitesini belirleyebilir. İndirilmiş ve yerel dosyaların biçimi değişmez.

## Hesap

**Ayarlar → Hesap** bölümünde YouTube Music’e giriş yap. Geçmişi alma ve gönderme varsayılan olarak açıktır. İlk kez giriş yapıldığında veya mevcut oturum geri yüklendiğinde otomatik olarak çalışır. Gönderim tek başına kapatılabilir. Geçmişi alma kapatılınca gönderim de durur.

- **YouTube Music geçmişi** son dinlemeleri getirir. Ana sayfada önce yerel kayıtlar, ardından YouTube Music’ten gelen ek parçalar görünür. En fazla 12 farklı şarkı gösterilir. Uygulamayı yeniden kurduğunda bu alan, girişten sonra hesabındaki şarkılarla dolar. Uygulama açıkken yaklaşık 30 dakikada bir yenilenir. **Şimdi eşitle** ile de yenileyebilirsin.
- **Dinlediklerimi YouTube Music’e gönder** yalnızca açık olduğunda, normal oynatıcıda en az 30 saniye dinlenen çevrimiçi parçaları duraklatma, parça geçişi veya oynatma sonu sırasında iletmeyi dener. Gönderim başarısız olursa Ayarlar’da bilgi görünür. Önceki dinlemeler toplu olarak gönderilmez.

**Arşiv → Geçmiş** veya **Dinleme özeti → Tüm zamanlar** açıldığında YouTube Music geçmişinin ilk sayfasından sonra en fazla 30 ek sayfa istenir. Kurulum öncesi dahil erişilebilen şarkı ve sanatçılar birleşik sayılara katılır. Aynı kimlik veya eşleşen şarkı ve sanatçı adı tekrar sayılmaz. Geçmiş tam olmayabilir. Uzak kayıtlardan süre, saat veya çalma sayısı tahmin edilmez. Aylık ve yıllık özetler, sıralamalar ve süreler Void’in yerel kayıtlarına dayanır.

Hesap değişiminde eski hesaptan gelen kayıtlar temizlenir. Ayarlar cihazda korunur. Alınan geçmiş yalnızca bellekte tutulur. Yerel geçmişi temizlemek YouTube Music’teki kayıtlara ve dinleme özeti istatistiklerine dokunmaz. İki servis de kullandıkları web arayüzünü değiştirirse ilgili özellik çalışmayabilir.

## Derleme ve kontrol

JDK 17, Android SDK 35 ve projenin Gradle sarmalayıcısı kullanılır. Kaynak arşivi özel anahtar veya parola içermez. İmzalı güncelleme için kendi anahtarını ve signing.properties dosyanı proje kökündeki signing dizininde yerel olarak tut. Anahtarsız release derlemeleri projenin mevcut ayarı gereği debug anahtarına döner.

```sh
./gradlew testDebugUnitTest --tests '*Release153Test' --tests '*DiscoveryTest' --tests '*FlowTest' --tests '*VerticalFeedTest' --tests '*Update15Test' --tests '*PreviewAndLyricsTest'
./gradlew assembleRelease
```

Cihazda Klip ve AMV’de ilk kareden önce ses başlamadığını ve oynatılamayan kartın geçildiğini kontrol et. 2× hızın bırakınca normale döndüğünü, önizlemenin arka planda sustuğunu doğrula. Aynı hesaptaki bir şarkının Tüm zamanlar’da tek sayıldığını, eşitlemeyi kapatınca uzak kayıtların kaldırıldığını kontrol et.
