<div align="center">

# INNOVA Drive

### Her otomobil için tasarlanan akıllı multimedya ve sürüş yardımcı platformu.

Android Auto odaklı • Kotlin • Jetpack Compose • Media3 • Android for Cars App Library

[![Android APK](https://github.com/jeluss/innova-ai/actions/workflows/android.yml/badge.svg)](https://github.com/jeluss/innova-ai/actions/workflows/android.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![Min SDK](https://img.shields.io/badge/minSdk-29-blue)
![Status](https://img.shields.io/badge/status-alpha-orange)

[Özellikler](#özellikler) · [Ekran görüntüleri](#ekran-görüntüleri) · [Kurulum](#kurulum) · [Mimari](#mimari) · [Dokümantasyon](#dokümantasyon)

</div>

---

INNOVA Drive; otomobil içi medya deneyimini, yolculuk yardımcılarını ve günlük araç ihtiyaçlarını tek bir Android uygulamasında birleştirmeyi amaçlayan bir projedir.

Proje, belirli bir otomobil markasına veya ekran modeline kilitlenmeyecek şekilde geliştirilmektedir. İlk geliştirme ve saha denemelerinde Hyundai Elantra CN7 (2022) ve Samsung Galaxy S21 Ultra kullanılmıştır; bunlar hedef platformun tamamı değil, test cihazlarıdır.

> **Proje durumu: Alpha / aktif geliştirme.** Özelliklerin bir bölümü otomatik testlerden geçmiştir; Android Auto host'ları ve farklı araçlardaki gerçek kullanım henüz kapsamlı biçimde doğrulanmamıştır. Bu depo şu anda üretim kararlılığı veya tüm araçlarla doğrulanmış uyumluluk iddiasında bulunmaz.

## Ekran görüntüleri

Ekran görüntüleri Compose/Robolectric tabanlı arayüz testlerinden alınan tasarım önizlemeleridir; her biri gerçek araçta çekilmiş fotoğraf veya saha doğrulaması değildir.

| Telefon arayüzü | Kompakt araç ekranı |
|---|---|
| ![INNOVA Drive telefon ana ekranı](docs/screenshots/phone/home_full.png) | ![INNOVA Drive CN7 uyumlu ana ekran önizlemesi](docs/screenshots/car/home_cn7_700x480.png) |

| Araç ekranı — uygulamalar | Araç ekranı — medya |
|---|---|
| ![Tüm uygulamalar](docs/screenshots/car/all_apps_1280x720.png) | ![Medya merkezi](docs/screenshots/car/media_hub_cn7_700x480.png) |

## Özellikler

### Medya ve eğlence
- Media3 tabanlı Android Auto medya servisi.
- Radio Browser üzerinden internet radyosu, favoriler ve son dinlenenler.
- Kullanıcının izin verdiği klasörlerden yerel müzik ve medya erişimi.
- Media3/ExoPlayer ile oynatma ve medya oturumu yönetimi.
- Spotify uygulamasını App Remote üzerinden kontrol etme; Spotify kendi Android Auto medya oturumunu kullanmaya devam eder.
- M3U/M3U8 içe aktarma ve XMLTV rehberi desteği.
- Türkiye için ücretsiz yayın listesi ve doğrulanmış yayın kaynakları üzerinde çalışma.
- YouTube bağlantı paylaşımı, kanal takibi ve mevcut YouTube uygulamasına yönlendirme akışları.

### Sürüş ve yolculuk yardımcıları
- Yakındaki benzin istasyonları ve akaryakıt fiyatları.
- Hava durumu ve yolculuk öncesi hava/yol riski bilgileri.
- Trafik bilgisine ve canlı trafik haritalarına erişim akışları.
- Yakındaki yerler ve temel POI araması.
- Yolculuk kaydı, istatistikler ve park konumu kaydetme.
- Köprü, tünel ve otoyol geçiş ücreti hesaplama.
- OpenStreetMap verilerinden hız sınırı bilgisi.
- AFAD ve Kandilli kaynaklarından yayımlanmış deprem kayıtlarını listeleme.
- Nöbetçi eczane verisi: doğrulanmış nöbet bilgisi şu anda Ankara ve İzmir kaynaklarıyla sınırlıdır. Diğer illerdeki genel eczane POI kayıtları nöbetçi bilgisi olarak değerlendirilmez.

### Telefon uygulaması
- Kurulum sihirbazı ve Android Auto bağlantı rehberi.
- Medya kaynakları ve yerel medya klasörü yönetimi.
- API anahtarı ve entegrasyon ayarları.
- Yolculuk geçmişi, tanılama ve uyumluluk ekranları.
- Veri kaynakları ve üçüncü taraf bildirimleri.

### Güvenlik ve araç deneyimi
- Android Auto medya ve Car App Library entegrasyonları.
- Araç ekranı için kompakt, standart ve geniş ekran yerleşimleri.
- Dokunmatik ve uygun host'larda D-pad/rotary gezinme desteği.
- Gece/gündüz tema uyumu.
- Araç hareket hâlindeyken video ve tarayıcı içeriğini kilitlemeye yönelik merkezi güvenlik denetimi.
- Ağ hatalarında önbellekteki son başarılı veriyi kullanma yaklaşımı.

Özelliklerin kullanılabilirliği Android Auto sürümüne, uygulamanın nasıl yüklendiğine, host desteğine, konum izinlerine ve isteğe bağlı servis anahtarlarına göre değişebilir.

## Android Auto uyumluluğu ve önemli sınırlamalar

INNOVA Drive'ın birincil hedefi **Android Auto**'dur. Android Automotive OS (AAOS) şu an hedef platform değildir.

Android Auto tarafında üç ayrı entegrasyon yolu bulunur:

| Katman | Teknoloji | Durum |
|---|---|---|
| Medya | Media3 MediaLibraryService | Ana medya entegrasyonu |
| Yol yardımcısı | Android for Cars App Library — POI şablonları | Varsayılan araç uygulaması |
| Gelişmiş araç ekranı | NAVIGATION kategorisi ve özel Surface/VirtualDisplay | Deneysel, varsayılan olarak kapalı |

### APK ile yükleme ve Google Play farkı

Android Auto'nun geliştirici ayarlarındaki **Bilinmeyen kaynaklar** seçeneği, APK ile yüklenen uygulamanın medya bölümünün görünmesine yardımcı olabilir. Bu seçenek, Car App Library kullanan POI uygulamalarının gerçek araçta görünmesini sağlamaz.

Yakıt, yakındaki yerler, hava ve diğer Car App Library ekranlarının araçta kullanılabilmesi için Google Play üzerinden uygun bir dağıtım akışı (ör. dahili test) gerekir. Desktop Head Unit (DHU) üzerinde görünmesi, gerçek araçta da otomatik olarak görüneceği anlamına gelmez.

### Deneysel tam ekran arayüz

Özel Surface tabanlı deneyim varsayılan olarak kapalıdır. NAVIGATION kategorisi kullandığı için Android Auto'nun ana navigasyon alanını etkileyebilir ve Google Maps'in yerleşimini değiştirebilir. Bu nedenle temel ürün deneyimi olarak kabul edilmemelidir.

### Park hâlinde medya

Video ve tarayıcı özellikleri Android Auto'nun standart medya deneyiminden ayrıdır. Android Auto ve Android Automotive OS aynı uygulama kategorilerini ve dağıtım kurallarını sunmaz. Araç ekranındaki deneysel video akışları güvenlik denetimine tabidir; hareket algılandığında içerik durdurulur ve gizlenir. Bu davranış, dağıtım veya politika kısıtlamalarını aşmak için kullanılmaz.

### Mevcut doğrulama durumu

- Otomatik birim, repository, UI ve ekran görüntüsü testleri projede bulunmaktadır.
- 800×480, 1280×720 ve ultra geniş ekranlar için adaptif arayüz testleri geliştirilmiştir.
- Hyundai Elantra CN7 üzerinde sınırlı kullanıcı denemeleri yapılmıştır.
- Farklı marka/model araçlarda kapsamlı saha doğrulaması tamamlanmamıştır.
- Deneysel Surface ekranına yönelik ilk CN7 denemesinde boyut/akış sorunları raporlanmış, düzeltmeler eklenmiş ancak tekrar saha testi beklemektedir.

Ayrıntılar: [COMPATIBILITY.md](COMPATIBILITY.md) ve [TEST_REPORT.md](TEST_REPORT.md).

## Teknoloji yığını

| Alan | Teknoloji |
|---|---|
| Dil | Kotlin |
| UI | Jetpack Compose |
| Asenkron işler | Kotlin Coroutines ve Flow |
| Dependency Injection | Hilt |
| Medya | AndroidX Media3 / ExoPlayer |
| Araç entegrasyonu | Android for Cars App Library |
| Ağ | OkHttp ve Retrofit |
| Kalıcı ayarlar | DataStore |
| Yerel veri | Room ve dosya önbellekleri |
| Görseller | Coil |
| Build | Gradle Kotlin DSL |
| CI | GitHub Actions |

**SDK hedefleri:** minSdk 29 (Android 10), targetSdk 35, compileSdk 36. CI ortamında JDK 21 ve Gradle 8.14.3 kullanılır.

## Kurulum

### Hazır APK indirme

Bilgisayara ihtiyaç duymadan GitHub Actions üzerinden test APK'sı alabilirsin:

1. Depodaki **Actions** sekmesini aç.
2. Son başarılı **Android APK** workflow çalıştırmasını seç.
3. Sayfanın altındaki **Artifacts** bölümünden INNOVA-Drive-apk arşivini indir.
4. Arşivi aç ve cihazına uygun APK'yı yükle.
5. Android'in istediği durumda, APK'yı indirdiğin uygulamaya bilinmeyen kaynaklardan yükleme izni ver.
6. INNOVA Drive'ı aç ve kurulum adımlarını tamamla.

Workflow her çalışmada debug ve küçültülmüş release APK üretir. Artifact'lar 30 gün saklanır.

> **İmza uyarısı:** Kendi release keystore'un tanımlanmamışsa workflow release paketini depodaki geliştirme anahtarıyla imzalayabilir. Bu paketleri genel dağıtım için kullanma. Kendi imza anahtarını GitHub Actions Secrets üzerinden tanımla.

### Android Auto'da medya bölümünü etkinleştirme

APK ile kurulumdan sonra medya uygulamasını Android Auto'da görmek için:

1. Telefonda Android Auto ayarlarını aç.
2. Sürüm satırına art arda dokunarak geliştirici ayarlarını etkinleştir.
3. Geliştirici ayarlarından **Bilinmeyen kaynaklar** seçeneğini aç.
4. Android Auto'nun başlatıcıyı özelleştirme bölümünde INNOVA Drive'ı etkinleştir.

Bu adımlar yalnızca medya entegrasyonu içindir. Car App Library tabanlı araç ekranları için yukarıdaki Google Play dağıtım gereksinimini dikkate al.

## Kaynaktan derleme

### Gereksinimler
- JDK 21
- Android SDK 36
- Android SDK Platform Tools
- Projenin Gradle Wrapper dosyaları

### Linux / macOS

~~~bash
git clone https://github.com/jeluss/innova-ai.git
cd innova-ai

export ANDROID_HOME="$HOME/Android/Sdk"

./gradlew testDebugUnitTest :app:assembleDebug
~~~

Debug APK çıktısı:

~~~text
app/build/outputs/apk/debug/app-debug.apk
~~~

Release derlemesi:

~~~bash
./gradlew :app:assembleRelease
~~~

### Windows

~~~powershell
git clone https://github.com/jeluss/innova-ai.git
cd innova-ai

powershell -ExecutionPolicy Bypass -File .\setup.ps1
.\build.ps1
~~~

Release derlemesi için:

~~~powershell
.\build.ps1 -Release
~~~

USB ile bağlı cihaza kurulum ve tanılama:

~~~powershell
.\install.ps1
.\diagnostics.ps1
~~~

Windows yardımcı betikleri JDK, Android SDK ve cihaz tanılaması için projede bulunmaktadır. Ayrıntılar: [BUILD.md](BUILD.md).

## İsteğe bağlı servis yapılandırması

INNOVA Drive temel işlevlerini mümkün olduğunca anahtar gerektirmeyen veri kaynaklarıyla sunmayı hedefler. Bazı entegrasyonlar kullanıcı tarafından sağlanan anahtar veya uygulama kimliği gerektirir.

| Entegrasyon | Yapılandırma |
|---|---|
| Open-Meteo | API anahtarı gerekmez |
| Radio Browser | API anahtarı gerekmez |
| OpenStreetMap / Overpass | API anahtarı gerekmez; kullanım politikaları geçerlidir |
| Akaryakıt kaynakları | Dağıtıcıların yayımladığı fiyat sayfaları ve EPDK verileri |
| TomTom | İsteğe bağlı Traffic API anahtarı |
| Spotify App Remote | Spotify Client ID |
| YouTube Data API | API anahtarı, yalnızca ilgili API özellikleri için |
| IPTV | Kullanıcının erişim hakkı bulunan M3U/M3U8 listesi; isteğe bağlı XMLTV |

Anahtarlar telefon uygulamasındaki API ayarlarından girilir ve Android Keystore tabanlı depolama üzerinden korunur. Gizli anahtarları kaynak koda, Git commit'lerine veya issue içeriklerine ekleme.

Ayrıntılı kurulum: [API_SETUP.md](API_SETUP.md).

## Mimari

Proje, sorumlulukları ayrılmış Gradle modüllerinden oluşur:

~~~text
INNOVA-Drive/
├── app/                 # Android uygulaması, başlangıç ve DI bağlantıları
├── core/
│   ├── model/           # Domain modelleri ve repository sözleşmeleri
│   ├── common/          # Ortak yardımcılar ve coroutine altyapısı
│   ├── design/          # Tasarım token'ları ve ortak Compose bileşenleri
│   ├── network/         # HTTP, JSON ve hata eşleme
│   ├── settings/        # DataStore ve güvenli anahtar depolama
│   ├── location/        # Konum sağlayıcısı ve izin durumu
│   └── safety/          # Araç hareketi ve güvenlik kuralları
├── data/                # Yakıt, hava, trafik, yerler, yolculuk, medya vb.
├── media/               # Media3 medya servisi ve oynatma altyapısı
├── car/                 # Android for Cars servisleri ve ekran adaptörleri
└── ui/
    ├── car/             # Araç ekranı arayüzü
    └── phone/           # Telefon arayüzü
~~~

Temel mimari ilkeler:

- UI katmanları repository arayüzleri üzerinden veri alır.
- Repository'ler hataları ortak DataResult modeliyle taşır.
- Ağ kullanan veri kaynakları son başarılı veriyi önbellekte tutar.
- API anahtarları SecretStore üzerinden yönetilir.
- Android Auto güvenliği, görsel işlevlerden önce gelir.
- Gerçek kaynak bulunmadığında sahte veri veya uydurma fiyat üretilmez.
- Google Maps yeniden uygulanmaz; hedef ve rota başlatma işlemleri sistem navigasyonuna devredilir.

Detaylar: [ARCHITECTURE.md](ARCHITECTURE.md).

## Veri kaynakları ve üçüncü taraf bildirimleri

Projede kullanılan başlıca kaynaklar:

- OpenStreetMap — harita ve POI verileri.
- Open-Meteo — hava durumu.
- Radio Browser — internet radyo istasyonu kataloğu.
- AFAD ve Kandilli — yayımlanmış deprem kayıtları.
- Akaryakıt dağıtıcılarının kamuya açık fiyat sayfaları ve EPDK verileri.
- Waze, Google Maps ve isteğe bağlı TomTom entegrasyonları.
- Kullanıcının içe aktardığı IPTV listeleri ve yapılandırdığı medya kaynakları.

Bu kaynakların kullanım koşulları, atıf yükümlülükleri ve servis limitleri ayrı ayrı geçerlidir. Ayrıntılı envanter: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) ve [docs/API_RESEARCH.md](docs/API_RESEARCH.md).

## Yol haritası

- [x] Android Auto medya servisi
- [x] Car App Library tabanlı POI/yol yardımcısı
- [x] Telefon uygulaması ve kurulum akışı
- [x] Radyo, yerel medya ve Spotify entegrasyonları
- [x] Yakıt, hava, trafik ve yakındaki yerler veri katmanları
- [x] Yolculuk, park konumu ve geçiş ücreti işlevleri
- [x] Adaptif telefon ve araç arayüzü
- [ ] Daha fazla marka/model üzerinde gerçek araç doğrulaması
- [ ] Deneysel Surface arayüzünün farklı head-unit'lerde yeniden doğrulanması
- [ ] Pil ve uzun süreli kullanım ölçümlerinin tamamlanması
- [ ] Bakım ve çoklu araç profili gibi ileri araç yönetimi işlevleri

OBD2/CAN-BUS, sesli asistan, Apple CarPlay ve Android Automotive OS şu anki geliştirme kapsamına dahil değildir.

## Dokümantasyon

| Dosya | Açıklama |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | Mimari kararlar, modül sahipliği ve güvenlik politikası |
| [COMPATIBILITY.md](COMPATIBILITY.md) | Android Auto kısıtları ve uyumluluk notları |
| [BUILD.md](BUILD.md) | Windows, Linux ve CI derleme adımları |
| [API_SETUP.md](API_SETUP.md) | İsteğe bağlı API ve hesap yapılandırması |
| [PROGRESS.md](PROGRESS.md) | Geliştirme durumu ve açık işler |
| [TEST_REPORT.md](TEST_REPORT.md) | Otomatik testler ve gerçek cihaz kontrol listesi |
| [CHANGELOG.md](CHANGELOG.md) | Değişiklik geçmişi |
| [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) | Bağımlılık lisansları ve veri kaynakları |
| [CLAUDE.md](CLAUDE.md) | Claude Code geliştirme yönergeleri |

## Katkıda bulunma

Katkı vermeden önce [CLAUDE.md](CLAUDE.md) ve [ARCHITECTURE.md](ARCHITECTURE.md) dosyalarını oku.

- Modül sahipliği ve mimari sınırlar korunmalıdır.
- Ortak domain sözleşmeleri koordine edilmeden değiştirilmemelidir.
- Her veri kaynağı için başarılı yanıt, HTTP hatası, timeout, bozuk JSON ve çevrimdışı önbellek testleri eklenmelidir.
- Araç ekranı değişikliklerinde kompakt ve geniş ekran boyutları kontrol edilmelidir.
- Gerçek cihazda test edilmeyen özellikler saha doğrulaması yapılmış gibi işaretlenmemelidir.
- Gizli anahtarlar ve kişisel veriler commit edilmemelidir.

Bug veya öneri bildirmek için [GitHub Issues](https://github.com/jeluss/innova-ai/issues) bölümünü kullanabilirsin.

## Lisans

Bu depoda şu anda proje kaynak kodunun tamamını kapsayan bir lisans dosyası bulunmamaktadır. Bir açık kaynak lisansı eklenene kadar proje kodunun yeniden kullanımı veya dağıtımı için izin verildiği varsayılmamalıdır. Üçüncü taraf bağımlılıkların kendi lisansları ve kullanım koşulları ayrıca geçerlidir.

---

<div align="center">

**INNOVA Drive** · Android Auto odaklı, modüler ve güvenlik öncelikli otomotiv platformu.

</div>
