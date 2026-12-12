# Android Auto uyumluluğu ve bilinen sınırlamalar

Hedef: Hyundai Elantra CN7 Smart 2022 (TR), 8" fabrika ekranı · Samsung Galaxy S21 Ultra, Android 15 · USB Android Auto.
İkincil hedef: Android Auto destekleyen diğer araçlar (kablolu ve kablosuz). Android Automotive OS (AAOS) hedef değildir.

> **Önemli:** Aşağıdaki maddelerin hiçbiri henüz gerçek araçta veya Desktop Head Unit (DHU) ile doğrulanmadı.
> Geliştirme ortamında (bulut, KVM yok) emülatör/DHU çalıştırılamadı. Buradaki bilgiler resmî Android for Cars
> belgelerine ve birim testlerine dayanır. Doğrulama durumu: TEST_REPORT.md.

## "Araçta sadece radyo (medya) görünüyor" — neden?
Resmî belge (Kaynak 1, "Run your app on a real vehicle"):

> "Android Auto has a developer option that lets you run apps that aren't installed from a trusted source. This setting
> applies to media, messaging notifications, and parked apps but doesn't apply to apps built using the Android for Cars
> App Library."

Sonuç: APK dosyasıyla (Play Store dışı) kurulan INNOVA'da **Bilinmeyen kaynaklar** açık olsa bile gerçek araçta
yalnızca **medya** parçası görünür. Car App Library ile yapılan **Yol yardımcısı** ve **Gelişmiş araç ekranı**
gerçek araçta görünmez. Bu, araç markasıyla ilgili değildir; tüm araçlarda aynıdır. Uygulama içinden çözülemez.

Resmî yol: uygulamayı güvenilir bir kaynaktan kurmak, yani Google Play **dahili test kanalı** (Internal testing) veya
**dahili uygulama paylaşımı** (Internal app sharing) (Kaynak 1). DHU geliştirme içindir; bu kısıtlama DHU'da yoktur,
bu yüzden DHU'da görünmesi araçta görüneceği anlamına gelmez.

Topluluk raporları (resmî değil, yalnızca destekleyici): Fermata #846 (Android Auto 17.7 sonrası şablon uygulaması
için "Package DENIED" günlüğü; Bilinmeyen kaynaklar yalnızca medyayı kapsıyor) ve Vela #86 (Android Auto içinde paket
ve imzaya bağlı izin listesi). Bu kaynaklardaki geçici çözümler (Play Store kurulumu gibi gösterme vb.) INNOVA'da
**kullanılmaz** ve önerilmez.

## INNOVA'nın Android Auto'daki üç parçası
| Parça | Android Auto'da nasıl görünür | APK ile kurulumda (sideload) | Play dahili test ile |
|---|---|---|---|
| **Medya** (radyo, yerel müzik) | Medya uygulamaları arasında "INNOVA Drive"; bölünmüş ekranda medya kartı; direksiyon ileri/geri | AA geliştirici ayarları → Bilinmeyen kaynaklar açıkken görünür | Görünür |
| **Yol yardımcısı** (yakıt, yakın yerler, nöbetçi eczane, hava, trafik, hız sınırı, depremler, yolculuk) | Uygulama listesinde ayrı simge; şablon ekranları | **Görünmez** (Kaynak 1) | Görünür (doğrulanmadı) |
| **Gelişmiş araç ekranı** (deneysel, NAVIGATION) | Tam INNOVA arayüzü | **Görünmez** (Kaynak 1) | Play politikası ayrıca uygulanır; video için aşağıya bakın |

## Android Auto geliştirici modu (yalnızca medya için)
1. Android Auto ayarları → en alttaki **Sürüm**'e 10 kez dokunun → onaylayın.
2. ⋮ menü → **Geliştirici ayarları** → **Bilinmeyen kaynaklar**: açık.
3. Android Auto → **Başlatıcıyı özelleştir** → INNOVA simgesini işaretleyin.

## Park halinde video
Resmî "parked apps" kategorileri (Kaynak 2): **Video yalnızca Android Automotive OS**'te, Oyunlar Android Auto ve
AAOS'ta, Tarayıcılar yalnızca AAOS'ta. Yani Android Auto'da (telefon yansıtma) park halinde video için resmî bir
kategori yoktur. Gelişmiş araç ekranındaki park-yalnız video deneyseldir, varsayılan kapalıdır ve Play dağıtımında
politika engeline takılabilir. Güvenlik kapısı (SafetyController) değiştirilmedi.

## Medya katmanı — uyumluluk kararları
| Konu | Resmî kural | INNOVA |
|---|---|---|
| Kök sekmeleri | Host `EXTRAS_KEY_ROOT_CHILDREN_LIMIT` gönderir (genelde 4); kök çocukları yalnızca göz atılabilir olmalı (Kaynak 3) | Favoriler, Radyo, Son çalınanlar, Yerel müzik. Sınır <4 ise son sekme "Diğer" klasörü olur; sekmesiz host'ta da liste olarak çalışır |
| Sekme simgeleri | Tek renk, beyaz vektör (Kaynak 3) | Yerel `android.resource://` beyaz simgeler |
| İçerik stilleri / grup başlıkları | LIST/GRID/CATEGORY; aynı grup başlığı ardışık olmalı (Kaynak 4) | "Kısayollar/Türler", "Bugün/Dün/Daha önce", "Favorilerim/İstasyonlar" |
| Kapak görselleri | URI yerel olmalı: `content://` veya `android.resource://`; uzak URL desteklenmez (Kaynak 5) | İstasyon logoları uygulamanın `ArtworkProvider`'ı üzerinden `content://` olarak, host'un istediği boyuta küçültülerek verilir |
| Sayfalama | AA/AAOS sayfalama desteklemez (Kaynak 3) | Her düğüm tek seferde, sınırlı sayıda öğe döner |
| Boş durum | — | Yalnızca kısa başlıklı, çalınamaz tek satır ("Henüz favori yok" vb.), açıklama yok. AA'nın bu satırı göstermesi araçta doğrulanmalı |
| Sesli komut | `onPlayFromSearch`; boş sorgu = son çalınanı çal; odak/tür ekstraları (Kaynak 6) | Boş sorgu → son istasyon/ilk favori; favori → son çalınan → tür → Radio Browser araması; Türkçe ek/dolgu kelime temizliği |
| Hatalar | `STATE_ERROR` + yerelleştirilmiş, telefonda ne yapılacağını söyleyen mesaj (Kaynak 7) | `MediaSession.sendError` + Türkçe mesajlar |
| Özel eylemler | Standart eylemleri tekrar etmeyin; taşma menüsüne düşebilir (Kaynak 8) | Tek özel eylem: favori (kalp), taşma yuvasında; desteklemeyen host'ta yalnızca gizlenir |
| Bağlanınca otomatik çalma | Bağlanınca kendiliğinden çalmayın (Kaynak 8) | `onPlaybackResumption` yalnızca telefondaki "Bağlanınca çalmaya devam et" açıksa; medya tuşu alıcısı tanımlı |
| Akış biçimleri | — | MP3/AAC/AAC+/HLS; `.pls`/`.m3u` çalma listeleri çözülür; ICY `StreamTitle` şarkı adı olarak gösterilir; uzun duraklamadan sonra canlı uca dönülür |

## Şablon katmanı — uyumluluk kararları
| Konu | Resmî kural | INNOVA |
|---|---|---|
| Ekran yığını | Görev başına en çok 5 şablon (Kaynak 9) | Ana ızgara → liste → ayrıntı; derinlik ≤3 |
| Öğe sınırları | `ConstraintManager` ile host sınırı sorgulanır (Kaynak 9) | Ana ızgara sınırı aşarsa son kutu "Diğer" olur; Car API 1–2'de de çalışır (testli) |
| Yenileme kotası | PaneTemplate: başlık, satır sayısı ve satır başlıkları aynıysa "yenileme" sayılır; ListTemplate/GridTemplate için benzer kurallar (Kaynak 10) | Hız sınırı ekranı sabit satır başlıkları + ≥2 sn aralık kullanır |
| Arama ve rota | `startCarApp` ile `ACTION_DIAL tel:` ve `ACTION_NAVIGATE geo:` (Kaynak 11) | Nöbetçi eczane: "Ara" ve "Google Maps ile rota" |
| Araç hızı | İzin AA'da `com.google.android.gms.permission.CAR_SPEED`, AAOS'ta `android.car.permission.CAR_SPEED` (Kaynak 12) | Platforma göre doğru izin istenir; süreç başına bir kez sorulur |
| Host doğrulayıcı | Hata ayıklama sürümünde `ALLOW_ALL_HOSTS_VALIDATOR`, aksi halde izin listesi (Kaynak 13) | Aynen uygulanıyor. Not: bu INNOVA'nın hangi host'ları kabul ettiğidir; yukarıdaki sideload engelini aşmaz |
| Gece/gündüz | `CarContext.isDarkMode()` (Kaynak 11) | Simgeler `CarColor.DEFAULT` ile renklendirilir, host karşıtlığı uygular |
| Oturum yaşam döngüsü | `onCreateSession(SessionInfo)` her API seviyesinde çağrılır (Kaynak 13) | Yeniden bağlanma ve süreç ölümü sonrası ekranlar veriyi baştan yükler; durmuş ekran dinleyicisi veri işlemez |
| Bağlantı türü | `CarConnection`: NOT_CONNECTED / NATIVE / PROJECTION (Kaynak 14) | Kablolu ve kablosuz AA aynı yoldan (PROJECTION) çalışır |

## Bilinen sınırlamalar (tasarım gereği)
- **Google Maps yeniden yazılmadı.** INNOVA hedefi Google Maps'e gönderir; Maps'in aktif rotasını okuyamaz.
- **Bölünmüş ekran düzenini Android Auto belirler.** INNOVA yalnızca medya kartının içeriğini sağlar.
- **Park algılama:** Android Auto üçüncü taraf uygulamalara el freni/vites bilgisi vermez. Araç ekranında
  video ancak şu koşulların hepsi sağlanınca kendiliğinden açılır: araç hızı sinyali mevcut, ≥30 sn kesintisiz
  0 km/s ve GPS hızı < 3 km/s. Elle onay adımı yoktur. Araç hız sinyali gelmiyorsa araç ekranında video **hiç açılmaz** (telefonda açılır).
  Herhangi bir hareket algılanınca video anında durur ve gizlenir. Bu kontrolü kapatan bir ayar yoktur.
- **Gelişmiş araç ekranı NAVIGATION kategorisi kullanır.** Android Auto bunu bir harita uygulaması gibi
  görebilir ve Google Maps'i bölünmüş ekrandaki harita alanından çıkarabilir. Bu yüzden varsayılan kapalıdır.
- **Hız sınırı** OSM verisidir; yol levhaları her zaman geçerlidir. Araç ekranında yalnızca sayı ve yol adı
  gösterilir (OSM'de etiket yoksa yasal varsayılan değer de yalnızca sayı olarak). Sınır belirlenemezse "—".
  **Hız kameraları gösterilmez** (KTY md. 101).
- **Depremler** erken uyarı değildir; AFAD ve Kandilli'nin yayımladığı, olmuş depremlerin listesidir (son 24 saat, M3+).
- **Nöbetçi eczane** yalnızca kaynağı doğrulanmış illerde (şu an İzmir, Ankara) "Nöbetçi" etiketi gösterir; diğer
  yerlerde yakındaki OSM eczaneleri etiketsiz ("Eczaneler" başlığıyla) listelenir. Nöbet bilgisi her zaman değişebilir.
- **Araç ekranında kaynak/açıklama satırı yoktur** (kullanıcı isteği). OSM (ODbL) ve İzmir açık verisi (CC BY 4.0)
  atıf gerektirir; atıf telefondaki uygulamada bir "Veri kaynakları" bölümünde verilmelidir (henüz yok, bkz. PROGRESS.md).
- **Spotify:** Spotify'ın kendi Android Auto medya kartı vardır. INNOVA, Spotify sesini kendi oturumundan geçirmez;
  Spotify uygulamasını App Remote SDK ile yönetir. İki medya kartı arasında geçişte Android Auto son çalanı gösterir.
- **Akaryakıt fiyatları** dağıtıcı firmaların il/ilçe fiyatı veya EPDK il ortalamasıdır; ekranda türü yazılır.
  İstasyonun pompa fiyatından farklı olabilir. BP için doğrulanmış kaynak bulunamadı (fiyat gösterilmez).
- **Trafik** TomTom anahtarı olmadan çalışmaz; KGM'nin makine tarafından okunabilir yol durumu servisi bulunamadı.
- **Yolculuk kaydı** ön plan servisi kullanmaz; uygulama süreci (medya/araç servisi) çalışırken kaydeder.
- **OBD2/CAN** kullanılmaz (istek gereği).
- **AAOS** (Google yerleşik araçlar) hedef değildir; manifestte otomotiv özelliği bildirilmez.

## Kaynaklar
1. https://developer.android.com/training/cars/testing (bölüm "Run your app on a real vehicle" / unknown sources)
2. https://developer.android.com/training/cars/parked
3. https://developer.android.com/training/cars/media/create-media-browser/content-hierarchy
4. https://developer.android.com/training/cars/media/create-media-browser/content-styles
5. https://developer.android.com/training/cars/media/create-media-browser/media-artwork
6. https://developer.android.com/training/cars/media/voice-actions
7. https://developer.android.com/training/cars/media/errors
8. https://developer.android.com/training/cars/media/enable-playback
9. https://developer.android.com/training/cars/apps (şablon kısıtlamaları)
10. https://developer.android.com/reference/androidx/car/app/model/PaneTemplate ,
    .../ListTemplate , .../GridTemplate (yenileme koşulları)
11. https://developer.android.com/reference/androidx/car/app/CarContext (startCarApp)
12. https://developer.android.com/training/cars/apps/library/car-hardware-api
13. https://developer.android.com/reference/androidx/car/app/CarAppService (createHostValidator, onCreateSession)
14. https://developer.android.com/reference/androidx/car/app/connection/CarConnection
15. Topluluk (resmî değil): https://github.com/AndreyPavlenko/Fermata/issues/846 ,
    https://github.com/PimpinPumpkin/Vela/issues/86

## Gerçek araçta doğrulanacaklar
Liste ve sonuç sütunu: TEST_REPORT.md → "Gerçek cihaz kontrol listesi".
