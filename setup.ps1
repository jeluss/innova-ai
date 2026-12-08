<#
.SYNOPSIS
  INNOVA Drive - Windows development environment setup.
.DESCRIPTION
  Checks for and (optionally) installs JDK 21, Android command-line tools, SDK platform 36,
  build-tools 36.0.0, platform-tools (adb) and the Android Auto Desktop Head Unit (DHU).
  Installs only into the user profile (no admin rights, no system security settings changed).
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\setup.ps1            # check + install missing
  powershell -ExecutionPolicy Bypass -File .\setup.ps1 -CheckOnly
#>
param([switch]$CheckOnly)
$ErrorActionPreference = "Stop"

function Ok($m)   { Write-Host "  [OK]   $m" -ForegroundColor Green }
function Warn($m) { Write-Host "  [EKSIK] $m" -ForegroundColor Yellow }
function Info($m) { Write-Host "  $m" -ForegroundColor Gray }

Write-Host "INNOVA Drive - ortam kontrolu" -ForegroundColor Cyan

# 1. JDK
$java = Get-Command java -ErrorAction SilentlyContinue
$javaOk = $false
if ($java) {
    $v = (& java -version 2>&1 | Select-Object -First 1).ToString()
    if ($v -match '"(\d+)') { $javaOk = [int]$Matches[1] -ge 17 }
    if ($javaOk) { Ok "Java: $v" } else { Warn "Java 17+ gerekli, bulunan: $v" }
} else { Warn "Java bulunamadi" }
if (-not $javaOk -and -not $CheckOnly) {
    if (Get-Command winget -ErrorAction SilentlyContinue) {
        Info "JDK 21 kuruluyor (winget, kullanici kapsami)..."
        winget install --id Microsoft.OpenJDK.21 -e --scope user --accept-source-agreements --accept-package-agreements
    } else { Warn "winget yok. JDK 21'i https://learn.microsoft.com/java/openjdk/download adresinden kurun." }
}

# 2. Android SDK
$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$sdkManager = Join-Path $sdk "cmdline-tools\latest\bin\sdkmanager.bat"
if (-not (Test-Path $sdkManager)) {
    Warn "Android command-line tools yok ($sdk)"
    if (-not $CheckOnly) {
        $zip = Join-Path $env:TEMP "cmdline-tools.zip"
        $url = "https://dl.google.com/android/repository/commandlinetools-win-17093898_latest.zip"
        Info "Indiriliyor: $url"
        Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing
        $tmp = Join-Path $env:TEMP "cmdline-tools-extract"
        if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
        Expand-Archive $zip -DestinationPath $tmp
        New-Item -ItemType Directory -Force -Path (Join-Path $sdk "cmdline-tools") | Out-Null
        $dest = Join-Path $sdk "cmdline-tools\latest"
        if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
        Move-Item (Join-Path $tmp "cmdline-tools") $dest
        Ok "cmdline-tools kuruldu"
    }
} else { Ok "Android SDK: $sdk" }

if ((Test-Path $sdkManager) -and -not $CheckOnly) {
    Info "Lisanslar kabul ediliyor ve paketler kuruluyor..."
    "y`ny`ny`ny`ny`ny`ny`ny`n" | & $sdkManager --sdk_root=$sdk --licenses | Out-Null
    & $sdkManager --sdk_root=$sdk "platforms;android-36" "build-tools;36.0.0" "platform-tools" "extras;google;auto"
}

# 3. Report
$adb = Join-Path $sdk "platform-tools\adb.exe"
$dhu = Join-Path $sdk "extras\google\auto\desktop-head-unit.exe"
if (Test-Path $adb) { Ok "adb: $adb" } else { Warn "adb yok" }
if (Test-Path $dhu) { Ok "Desktop Head Unit: $dhu" } else { Warn "Desktop Head Unit yok (extras;google;auto)" }

# local.properties (gitignored) so Gradle finds the SDK
$lp = Join-Path $PSScriptRoot "local.properties"
"sdk.dir=$($sdk -replace '\\','\\\\')" | Set-Content -Encoding ASCII $lp
Ok "local.properties yazildi"

Write-Host "`nSonraki adim: .\build.ps1  (APK uretir)  ->  .\install.ps1 (telefona kurar)" -ForegroundColor Cyan
