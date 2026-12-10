# INNOVA Drive

Hyundai Elantra CN7 (2022, 8" ekran) ve Samsung Galaxy S21 Ultra için Android Auto multimedya ve sürüş
yardımcısı. Türkçe. Root, OBD2 veya araç kodlaması gerektirmez.

> Durum: **alfa** — gerçek araçta henüz doğrulanmadı. Hangi özelliğin nerede test edildiği
> `TEST_REPORT.md` ve `COMPATIBILITY.md` dosyalarında açıkça yazılıdır.

## Telefona kurulum (bilgisayarsız)
1. GitHub'da bu depoda **Actions** sekmesi → en son yeşil (✓) "Android APK" çalıştırması → sayfanın altındaki
   **Artifacts** → `INNOVA-Drive-apk-<numara>` dosyasını indirin (zip).
2. Zip'i açın. İki APK vardır:
   - `INNOVA-Drive-<n>.apk` — önerilen (küçültülmüş, hızlı)
   - `INNOVA-Drive-debug-<n>.apk` — hata ayıklama sürümü
   İkisi de aynı anahtarla imzalıdır; yeni sürüm eskisinin üzerine **güncelleme** olarak kurulur, verileriniz korunur.
3. APK'ya dokunun → "Bilinmeyen kaynaklardan yüklemeye izin ver" (Samsung: Ayarlar → Uygulamalar → Özel erişim →
   Bilinmeyen uygulamaları yükle → Dosyalarım/Chrome → İzin ver) → **Yükle**.
4. INNOVA Drive'ı açın, kurulum sihirbazını tamamlayın.

## Android Auto'da görünmesi için (bir kez)
1. Telefonda Android Auto ayarlarını açın (Ayarlar → Bağlı cihazlar → Android Auto).
2. En alttaki **Sürüm** satırına 10 kez dokunun → geliştirici modu açılır.
3. Sağ üst menü (⋮) → **Geliştirici ayarları** → **Bilinmeyen kaynaklar** seçeneğini açın.

APK ile kurulumda araç ekranında **medya** bölümü (radyo, yerel müzik) görünür. Yakıt, yerler, hava, eczane gibi
araç ekranları Android Auto kuralı gereği yalnızca **Google Play** üzerinden (ör. dahili test kanalı) kurulumda görünür.
Ayrıntılar ve bilinen sınırlamalar: `COMPATIBILITY.md`.

## Belgeler
- `API_SETUP.md` — Spotify, TomTom, YouTube anahtarları
- `COMPATIBILITY.md` — Android Auto uyumluluğu ve sınırlamalar
- `ARCHITECTURE.md` — mimari kararlar
- `BUILD.md` — derleme (Windows / Linux / GitHub Actions)
- `TEST_REPORT.md`, `PROGRESS.md`, `CHANGELOG.md`
- `THIRD_PARTY_NOTICES.md` — lisanslar
