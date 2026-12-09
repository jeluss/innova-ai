# Android Auto uyumluluğu ve bilinen sınırlamalar

Hedef: Hyundai Elantra CN7 Smart 2022 (TR), 8" fabrika ekranı · Samsung Galaxy S21 Ultra, Android 15 · USB Android Auto.

> **Önemli:** Aşağıdaki maddelerin hiçbiri henüz gerçek araçta veya Desktop Head Unit (DHU) ile doğrulanmadı.
> Geliştirme ortamında (bulut, KVM yok) emülatör/DHU çalıştırılamadı. Doğrulama durumu: TEST_REPORT.md.

## INNOVA'nın Android Auto'daki üç parçası
| Parça | Android Auto'da nasıl görünür | Gereken ayar |
|---|---|---|
| **Medya** (radyo, yerel müzik) | Medya uygulamaları arasında "INNOVA Drive"; Google Maps yanında bölünmüş ekranda medya kartı; direksiyon ileri/geri tuşları | Normalde yok. Görünmezse: AA geliştirici ayarları → Bilinmeyen kaynaklar |
| **Yol yardımcısı** (yakıt, yakın yerler, hava, yolculuk) | Uygulama listesinde ayrı simge; Android Auto şablon ekranları | AA geliştirici ayarları → **Bilinmeyen kaynaklar** (Play Store dışı kurulum) |
| **Gelişmiş araç ekranı** (deneysel) | Tam INNOVA arayüzü (park halindeyken video/TV dahil) | Telefonda Ayarlar → "Gelişmiş araç ekranı (deneysel)" + Bilinmeyen kaynaklar. Açılınca "Yol yardımcısı" bununla yer değiştirir; telefonu araçtan çıkarıp yeniden bağlayın |

## Android Auto geliştirici modu (bir kez)
1. Android Auto ayarları → en alttaki **Sürüm**'e 10 kez dokunun → onaylayın.
2. ⋮ menü → **Geliştirici ayarları** → **Bilinmeyen kaynaklar**: açık.
3. Android Auto → **Başlatıcıyı özelleştir** → INNOVA simgelerini işaretleyin.
Fermata ve AAAD daha önce telefonunuzda çalıştığı için bu ayarlar büyük olasılıkla zaten açık.

## Bilinen sınırlamalar (tasarım gereği)
- **Google Maps yeniden yazılmadı.** INNOVA hedefi Google Maps'e gönderir; Maps'in aktif rotasını okuyamaz.
- **Bölünmüş ekran düzenini Android Auto belirler.** INNOVA yalnızca medya kartının içeriğini sağlar.
- **Park algılama:** Android Auto üçüncü taraf uygulamalara el freni/vites bilgisi vermez. Araç ekranında
  video ancak şu koşulların hepsi sağlanınca açılır: araç hızı sinyali mevcut, ≥5 sn 0 km/s, GPS hızı < 3 km/s,
  ve "Araç park halinde" onayı. Araç hız sinyali gelmiyorsa araç ekranında video **hiç açılmaz** (telefonda açılır).
  Herhangi bir hareket algılanınca video anında durur ve gizlenir. Bu kontrolü kapatan bir ayar yoktur.
- **Gelişmiş araç ekranı NAVIGATION kategorisi kullanır.** Android Auto bunu bir harita uygulaması gibi
  görebilir ve Google Maps'i bölünmüş ekrandaki harita alanından çıkarabilir. Bu yüzden varsayılan kapalıdır.
- **Spotify:** Spotify'ın kendi Android Auto medya kartı vardır. INNOVA, Spotify sesini kendi oturumundan geçirmez;
  Spotify uygulamasını App Remote SDK ile yönetir. İki medya kartı arasında geçişte Android Auto son çalanı gösterir.
- **Akaryakıt fiyatları** dağıtıcı firmaların il/ilçe fiyatı veya EPDK il ortalamasıdır; ekranda türü yazılır.
  İstasyonun pompa fiyatından farklı olabilir. BP için doğrulanmış kaynak bulunamadı (fiyat gösterilmez).
- **Trafik** TomTom anahtarı olmadan çalışmaz; KGM'nin makine tarafından okunabilir yol durumu servisi bulunamadı.
- **Yolculuk kaydı** ön plan servisi kullanmaz; uygulama süreci (medya/araç servisi) çalışırken kaydeder.
- **OBD2/CAN** kullanılmaz (istek gereği).

## Gerçek araçta doğrulanacaklar
Liste ve sonuç sütunu: TEST_REPORT.md → "Gerçek cihaz kontrol listesi".
