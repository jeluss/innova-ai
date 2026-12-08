# Derleme

## GitHub Actions (önerilen, bilgisayar gerekmez)
Her push'ta `.github/workflows/android.yml` çalışır: birim testleri → debug APK → küçültülmüş release APK →
Artifacts. Elle başlatmak için: Actions → Android APK → **Run workflow**.

Kendi imza anahtarınızla imzalamak için repo **Settings → Secrets and variables → Actions** altına ekleyin:
`INNOVA_KEYSTORE_B64` (jks dosyasının base64'ü), `INNOVA_KEYSTORE_PASSWORD`, `INNOVA_KEY_ALIAS`,
`INNOVA_KEY_PASSWORD`. Anahtar eklenmezse release APK repo'daki `config/debug.keystore` ile imzalanır
(kişisel kullanım için yeterli; dağıtım için kendi anahtarınızı kullanın). Anahtar değiştirmek, mevcut
kurulumun kaldırılmasını gerektirir (Android imza kuralı).

## Windows
```powershell
powershell -ExecutionPolicy Bypass -File .\setup.ps1     # JDK 21, Android SDK, adb, DHU (kullanıcı kapsamında)
.\build.ps1                                              # testler + debug APK
.\build.ps1 -Release                                     # + release APK
.\install.ps1                                            # USB ile bağlı telefona kur
.\diagnostics.ps1 [-Dhu]                                 # tanılama raporu (+ Desktop Head Unit)
```

## Linux / macOS
```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew testDebugUnitTest :app:assembleDebug
```

## Sürümler
AGP 8.13.2 · Kotlin 2.2.21 · Gradle 8.14.3 (wrapper) · compileSdk 36 · targetSdk 35 · minSdk 29 · JDK 17+ (CI: 21).
