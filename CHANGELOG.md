# CHANGELOG

Tüm sürümler gerçek araçta henüz doğrulanmadı; bkz. `TEST_REPORT.md`.

## [Yayınlanmadı] — 0.1.0 test sürümleri

### Eklendi
- Android Auto medya servisi (Media3): internet radyosu (Radio Browser), favoriler, son dinlenenler, yerel medya.
- Android Auto araç uygulaması (POI şablonları): yakıt fiyatları ve istasyonlar, yakındaki yerler (OpenStreetMap),
  hava ve yol riski (Open-Meteo), yolculuk istatistikleri, Google Maps ile rota (yalnızca intent).
- Deneysel tam araç ekranı (varsayılan kapalı, telefondan açılır).
- Merkezi güvenlik denetleyicisi: video yalnızca araç hızı ≥5 sn 0 + GPS + kullanıcı onayı ile.
- TV: 4 doğrulanmış resmî TRT yayını, M3U içe aktarma, XMLTV rehberi.
- YouTube arama (kullanıcının kendi API anahtarıyla), Spotify App Remote, SAF ile yerel klasörler.
- Telefon uygulaması: 9 adımlı kurulum sihirbazı, ana sayfa, medya kaynakları, yolculuk geçmişi, ayarlar,
  API anahtarları (Android Keystore ile şifreli).
- GitHub Actions: her push'ta debug ve küçültülmüş release APK.
