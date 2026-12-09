# TEST REPORT

Son güncelleme: 2026-12-09 · Dal: `ccr-8edd0bca-hu7qgn`

## Ortam
- Bulut Linux konteyner, JDK 21, Android SDK 36, Gradle 8.14.3. **KVM yok → emülatör ve Desktop Head Unit çalıştırılamadı.**
- Gerçek telefon/araç bağlantısı yok. Bu rapordaki hiçbir madde gerçek araç testi değildir.

## Otomatik testler (yerel, 2026-12-09)
`./gradlew testDebugUnitTest` → **297 test, 0 hata** (Robolectric + MockWebServer + Turbine + car-app-testing).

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
Diğer modüllerin testleri henüz yok veya ikinci dalgada geliyor (multimedya, telefon arayüzü).

## Derleme
- `:app:assembleDebug` ✅ · `:app:assembleRelease` (R8 küçültme) ✅ — yerel.
- GitHub Actions: bkz. Actions sekmesi; her push'ta test + APK.

## Uç nokta doğrulamaları
Bkz. `docs/API_RESEARCH.md` (2026-12-08 tarihli gerçek istekler). TomTom yalnızca erişilebilirlik (401) — gerçek anahtarla test edilmedi.

## Gerçek cihaz kontrol listesi (kullanıcı tarafından doldurulacak)
| # | Kontrol | Sonuç |
|---|---|---|
| 1 | INNOVA Drive AA medya uygulamaları listesinde görünüyor | ⬜ |
| 2 | Radyo çalıyor; Google Maps yanında bölünmüş ekranda medya kartı görünüyor | ⬜ |
| 3 | Direksiyon ileri/geri tuşları istasyon değiştiriyor | ⬜ |
| 4 | Navigasyon sesi radyoyu kısıyor, telefon araması duraklatıyor | ⬜ |
| 5 | "Yol yardımcısı" uygulaması listede (Bilinmeyen kaynaklar açıkken) | ⬜ |
| 6 | Yakıt listesi konuma göre doluyor; "Google Maps ile rota" Maps navigasyonunu başlatıyor | ⬜ |
| 7 | Hava ve yolculuk ekranları açılıyor | ⬜ |
| 8 | Tanılama: araç hız sinyali var mı? (Gelişmiş ekran / güvenlik durumu) | ⬜ |
| 9 | Gelişmiş araç ekranı açılınca Google Maps rotası devam ediyor mu? | ⬜ |
| 10 | Gelişmiş araç ekranında dokunma doğru noktaya gidiyor | ⬜ |
| 11 | USB çıkar-tak sonrası oynatma geri geliyor (ayar açıkken, otomatik başlatmadan) | ⬜ |
