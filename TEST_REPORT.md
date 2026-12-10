# TEST REPORT

Son güncelleme: 2026-12-09 · Dal: `ccr-8edd0bca-hu7qgn`

## Ortam
- Bulut Linux konteyner, JDK 21, Android SDK 36, Gradle 8.14.3. **KVM yok → emülatör ve Desktop Head Unit çalıştırılamadı.**
- Gerçek telefon/araç bağlantısı yok. Bu rapordaki hiçbir madde gerçek araç testi değildir.

## Otomatik testler (yerel, 2026-12-09)
`./gradlew testDebugUnitTest` → **448 test, 0 hata** (Robolectric + MockWebServer + Turbine + car-app-testing).

| Modül | Test | Kapsam |
|---|---|---|
| core:safety | 21 | Park/hareket geçişleri, kırmızı ışık senaryosu, hız sinyali yok, onay temizleme |
| media | 37 | Tarama ağacı, medya kimlikleri, yayın yeniden deneme/takılma, geçmiş |
| car | 29 | Şablon ekranlar, servis anahtarlayıcı, yüzey (surface) sunucusu |
| core:network | 23 | HTTP hata eşlemesi, Overpass ayna geçişi, Nominatim |
| core:settings | 12 | DataStore ayarları, şifreli anahtar deposu (sahte şifreleyiciyle) |
| core:location | 7 | İzin durumu, konum kaynağı |
| data:weather | 24 | Open-Meteo ayrıştırma, WMO kodları, buzlanma/sis tahmini, önbellek |
| data:places | 17 | Overpass eşleme, açılış saatleri ayrıştırma |
| data:fuel | 39 | Dağıtıcı/EPDK fiyat ayrıştırma, sıralama, önbellek, fiyatsız istasyon |
| data:traffic | 10 | TomTom (belge örnekleriyle), anahtar yok/geçersiz, anahtar diske yazılmıyor |
| data:trip | 16 | Mesafe/hız birikimi, gürültü filtresi, depo |
| data:radio | 18 | Sunucu keşfi/yedek, kategori, favori/son dinlenen |
| ui:car | 44 | 800×480 ve 1280×720 ekran testleri, video kilidi, fiyat etiketleri, durum ekranları |
| data:tv | 41 | M3U/XMLTV ayrıştırma, içe aktarma, EPG eşleme, doğrulanmış TRT yayınları |
| data:youtube | 18 | YouTube Data API arama/eşleme, anahtar yok/kota hataları |
| data:spotify | 20 | App Remote bağlantı durumu, yeniden bağlanma, Spotify yüklü değil |
| data:localmedia | 14 | SAF klasör tarama, altyazı eşleme, kalıcı izin |
| ui:phone | 58 | Kurulum sihirbazı, izinler, API anahtar maskeleme, ayarlar, silme onayları, ekran görüntüleri |

## Derleme
- `:app:assembleDebug` ✅ · `:app:assembleRelease` (R8 küçültme) ✅ — yerel.
- GitHub Actions: her push'ta debug + release APK artifact'ı ve birim testleri.
- Çözüldü: iki zaman aşımı testi yalnızca GitHub Actions'ta başarısızdı. Sebep: orada `localhost` IPv6'ya da
  çözülüyor, test sunucusu yalnızca IPv4'te. Testler artık `java.net.preferIPv4Stack=true` ile çalışıyor.

## Uç nokta doğrulamaları
Bkz. `docs/API_RESEARCH.md` (2026-12-08 tarihli gerçek istekler). TomTom yalnızca erişilebilirlik (401) — gerçek anahtarla test edilmedi.

## Gerçek cihaz kontrol listesi (kullanıcı tarafından doldurulacak)
| # | Kontrol | Sonuç |
|---|---|---|
| 1 | INNOVA Drive AA medya uygulamaları listesinde görünüyor | ⬜ |
| 2 | Radyo çalıyor; Google Maps yanında bölünmüş ekranda medya kartı görünüyor | ⬜ |
| 3 | Direksiyon ileri/geri tuşları istasyon değiştiriyor | ⬜ |
| 4 | Navigasyon sesi radyoyu kısıyor, telefon araması duraklatıyor | ⬜ |
| 5 | "Yol yardımcısı" APK ile kurulumda listede **yok** (beklenen, COMPATIBILITY.md Kaynak 1); Play dahili test kanalından kurulunca listede var | ⬜ |
| 6 | Yakıt listesi konuma göre doluyor; "Google Maps ile rota" Maps navigasyonunu başlatıyor | ⬜ |
| 7 | Hava ve yolculuk ekranları açılıyor | ⬜ |
| 8 | Tanılama: araç hız sinyali var mı? (Gelişmiş ekran / güvenlik durumu) | ⬜ |
| 9 | Gelişmiş araç ekranı açılınca Google Maps rotası devam ediyor mu? | ⬜ |
| 10 | Gelişmiş araç ekranında dokunma doğru noktaya gidiyor | ⬜ |
| 11 | USB çıkar-tak sonrası oynatma geri geliyor (ayar açıkken, otomatik başlatmadan) | ⬜ |
| 12 | Telefonda kurulum sihirbazı (9 adım) tamamlanıyor; izinler bir kez soruluyor | ⬜ |
| 13 | Kurulumdaki "araç bağlantısı testi" AA bağlanınca yeşile dönüyor | ⬜ |
| 14 | TRT yayınları telefonda oynuyor; araç ekranında yalnızca park hâlinde | ⬜ |
| 15 | M3U içe aktarma (URL veya dosya) ve XMLTV rehberi | ⬜ |
| 16 | Spotify: yetkilendirme, şu an çalan bilgisi, oynat/duraklat (Spotify uygulaması gerekli) | ⬜ |
| 17 | Yerel klasör seçimi; video/ses oynatma; altyazı | ⬜ |
| 18 | YouTube arama (kendi API anahtarınızla), park hâlinde oynatma | ⬜ |
| 19 | AA bağlanınca telefonda "araç hızı" izni isteniyor mu? İzin verince park onayı açılıyor mu? | ⬜ |
| 20 | Park hâlinde video 15 sn sonra kesiliyor mu? (Araç hız sinyalini sürekli göndermiyorsa ve GPS yoksa beklenen davranış) | ⬜ |
| 21 | Medya, Bilinmeyen kaynaklar açıkken APK kurulumunda görünüyor (başka bir araçta da) | ⬜ |
| 22 | Medya kökünde 4 sekme simgeli (Favoriler, Radyo, Son çalınanlar, Yerel müzik); sekmesiz ekranda liste | ⬜ |
| 23 | İstasyon logoları listede ve şu an çalan kartında görünüyor | ⬜ |
| 24 | Şu an çalan kartında şarkı adı (ICY) ve altında istasyon adı | ⬜ |
| 25 | Kalp (favori) eylemi görünüyor veya taşma menüsünde; dokununca Favoriler sekmesi güncelleniyor | ⬜ |
| 26 | "Hey Google, Kral FM radyosunu aç" / "Power Türk'ü çal" doğru istasyonu çalıyor; "radyo çal" son istasyonu açıyor | ⬜ |
| 27 | Direksiyon ileri/geri, açılan listenin (favoriler/sonuçlar) içinde ilerliyor | ⬜ |
| 28 | 30 sn'den uzun duraklatma sonrası canlı yayına dönüyor (eski ses çalmıyor) | ⬜ |
| 29 | .pls/.m3u adresli istasyonlar çalıyor | ⬜ |
| 30 | Medya tuşu ile devam: "Bağlanınca çalmaya devam et" kapalıyken çalmıyor, açıkken çalıyor | ⬜ |
| 31 | Boş favoriler/son çalınanlarda kısa başlık ("Henüz favori yok") görünüyor ve dokunulunca çalmaya çalışmıyor | ⬜ |
| 32 | Nöbetçi eczane: İzmir/Ankara'da "Nöbetçi" etiketli liste, başka ilde etiketsiz "Eczaneler"; "Ara" çeviriciyi, "rota" Maps'i açıyor | ⬜ |
| 33 | Depremler: son 24 saatin M3+ depremleri en yeni üstte; boşsa "Son 24 saatte M3,0+ deprem yok" | ⬜ |
| 34 | Hız sınırı: sürüşte güncelleniyor, "şablon kotası" hatası yok, kamera bilgisi yok | ⬜ |
| 35 | Ana ızgarada sınır aşılınca "Diğer" kutusu; kalan kutular orada | ⬜ |
| 36 | Araç hızı izni bağlantı başına en çok bir kez soruluyor | ⬜ |
| 37 | Gece/gündüz modunda şablon simgeleri okunaklı | ⬜ |
| 38 | Kablosuz Android Auto ile de 21–37 aynı | ⬜ |

## QA incelemesi (bağımsız, 2026-12-09)
Araç ekranında hareket halindeyken video gösterme yolu bulunmadı. Düzeltilen bulgular:
- H1 Ağ yanıtları ana iş parçacığında okunuyordu → `fetchText` artık IO'da okuyor, JSON çözümü Default'ta.
- M1 Başka uygulamalar medya oturumuna rastgele URI oynatabiliyordu → bilinmeyen `local:item` yalnızca
  kendi uygulamamızdan veya kullanıcının izin verdiği klasörden kabul ediliyor.
- M2 YouTube anahtarı HTTP disk önbelleğine düz metin yazılabiliyordu → YouTube istemcisinde önbellek kapalı.
- M4 Eski araç hızı süresiz geçerliydi → 15 sn örnek gelmezse GPS doğrulamadıkça PARK bozulur, onay silinir.
- M5 Hiç hareket sinyali yokken telefonda video açıktı → AA bağlıyken sinyal yoksa telefonda da kilitli;
  GPS aboneliği izin sonradan verilirse yenilenir.
- M6 Eski konum güncel gibi gösteriliyordu → 10 dk'dan eski son konum kullanılmıyor; kaynak zamanı gerçek fix zamanı.
- M7 CAR_SPEED izni hiç istenmiyordu → araç oturumu açılınca isteniyor.
- L1 GPS titremesi sonrası onaysız PARK'a dönüş → durağanlık bozulunca onay silinir.
- L2 Uygulama kapsamındaki hata süreci çökertiyordu → hata yakalayıcı eklendi.
- L5 Geçici Keystore hatası anahtarı siliyordu → yalnızca kalıcı çözme hatasında siliniyor.
- L10 Debug loglarında konum → enlem/boylam ve koordinatlar maskeleniyor.

Açık kalanlar (bilinçli):
- M3 Release, depodaki debug anahtarıyla imzalanıyor. Bilgisayarı olmayan kullanıcının telefondan güncelleme
  kurabilmesi için gerekli. Depo özel tutulmalı; kendi anahtarınız için `INNOVA_KEYSTORE_*` GitHub sırlarını tanımlayın (BUILD.md).
- L3 servis kapanırken yerel dosya konumu, L4 bağlantıda radyoyu önceden hazırlama, L6 yolculuk için ön plan servisi,
  L7 denetleyici bağlanamazsa komut kuyruğu, L8 kodda kalan birkaç Türkçe metin, L9 HTTP yayın yönlendirmesi
  (bazı radyo/TV yayınları yalnızca HTTP).
