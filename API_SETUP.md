# API ve hesap yapılandırması

INNOVA Drive anahtarsız çalışan ücretsiz servislerle başlar. Anahtar gerektiren servisler isteğe bağlıdır;
anahtar girilmezse yalnızca o özellik "Anahtar gerekli" durumunu gösterir, diğer her şey çalışır.
Anahtarlar telefondaki **Ayarlar → API anahtarları** ekranından girilir ve Android Keystore ile şifrelenerek
yalnızca cihazda saklanır. APK içine hiçbir gizli anahtar gömülmez.

| Özellik | Servis | Anahtar | Maliyet |
|---|---|---|---|
| Hava durumu, buzlanma tahmini | Open-Meteo | Gerekmez | Ücretsiz (ticari olmayan kullanım) |
| İnternet radyosu | Radio Browser | Gerekmez | Ücretsiz |
| İstasyon / yakındaki yerler | OpenStreetMap Overpass | Gerekmez | Ücretsiz (adil kullanım) |
| Akaryakıt fiyatları | Dağıtıcı firmaların kamuya açık fiyat sayfaları | Gerekmez | Ücretsiz — ayrıntı: docs/API_RESEARCH.md |
| Trafik akışı ve olaylar | TomTom Traffic API | **Gerekli** | Ücretsiz katman (günlük istek limiti var) |
| YouTube arama | YouTube Data API v3 | **Gerekli** | Ücretsiz kota (arama başına 100 birim, günlük 10.000) |
| Spotify kontrolü | Spotify App Remote SDK | **Client ID gerekli** | Ücretsiz; tam kontrol için Spotify Premium |

## Spotify (Client ID)
1. https://developer.spotify.com/dashboard adresinde Spotify hesabınızla oturum açın → **Create app**.
2. Uygulama adı: `INNOVA Drive` (serbest). **Redirect URI**: `innovadrive://spotify-callback`
3. "Which API/SDKs are you planning to use?" → **Android**.
4. Android paket bilgisi:
   - Package name: `com.innova.drive`
   - SHA1 fingerprint (GitHub Actions'ın ürettiği APK'lar repo'daki imza anahtarıyla imzalanır):
     `A2:F3:4B:03:5E:25:B7:7C:A3:0D:0A:E1:F8:AF:C3:1C:8E:A2:1B:66`
     (Kendi anahtarınızla imzalarsanız `keytool -list -v -keystore anahtariniz.jks` ile kendi SHA1'inizi ekleyin.)
5. Kaydedin, **Client ID** değerini kopyalayın (Client Secret GEREKMEZ, girmeyin).
6. Yeni uygulamalar "Development mode"dadır: **User Management** bölümüne kendi Spotify e-postanızı ekleyin.
7. Telefonda INNOVA → Ayarlar → API anahtarları → Spotify Client ID alanına yapıştırın → **Bağlan**.
   Spotify uygulaması açılır ve izin ister; onaylayın.

Not: Spotify kendi Android Auto medya kartına sahiptir. INNOVA, Spotify sesini kendi medya oturumundan
geçirmez; Spotify'ı App Remote ile kontrol eder. Spotify Free hesaplarda bazı komutlar (ör. belirli parçayı
çalma) Spotify tarafından kısıtlanır.

## TomTom Traffic
1. https://developer.tomtom.com → ücretsiz hesap → **API & SDK Keys** → yeni anahtar (Traffic API yetkili).
2. Telefonda Ayarlar → API anahtarları → TomTom alanına yapıştırın. **Test et** düğmesi anahtarı doğrular.

## YouTube Data API v3
1. https://console.cloud.google.com → yeni proje → **APIs & Services → Library → YouTube Data API v3 → Enable**.
2. **Credentials → Create credentials → API key**. Önerilen: anahtarı "Android apps" ile kısıtlayın
   (paket `com.innova.drive`, yukarıdaki SHA1) ve yalnızca YouTube Data API v3'e izin verin.
3. Telefonda Ayarlar → API anahtarları → YouTube alanına yapıştırın.
Video oynatma resmî YouTube IFrame oynatıcısıyla yapılır; reklam/ücretli içerik kısıtlamaları değiştirilmez.

## IPTV / Canlı TV
Uygulama hazır, doğrulanmamış yayın adresi içermez. Ayarlar → Medya kaynakları → **M3U listesi ekle** ile
yasal olarak erişim hakkınız olan bir M3U/M3U8 adresini veya dosyasını içe aktarın; isteğe bağlı XMLTV EPG
adresi girilebilir. Uygulamanın doğruladığı resmî yayın kaynakları docs/API_RESEARCH.md içinde listelenir.
