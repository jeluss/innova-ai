<#
.SYNOPSIS  Installs the newest INNOVA Drive APK on the USB-connected phone (USB debugging must be on).
.EXAMPLE   .\install.ps1                 # newest built APK
.EXAMPLE   .\install.ps1 -Apk C:\Downloads\INNOVA-Drive-42.apk
#>
param([string]$Apk)
$ErrorActionPreference = "Stop"
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$adb = Join-Path $sdk "platform-tools\adb.exe"
if (-not (Test-Path $adb)) { Write-Host "adb bulunamadi. Once .\setup.ps1 calistirin." -ForegroundColor Red; exit 1 }
if (-not $Apk) {
    $Apk = (Get-ChildItem -Recurse (Join-Path $PSScriptRoot "app\build\outputs\apk") -Filter *.apk |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
}
if (-not $Apk) { Write-Host "APK yok. Once .\build.ps1 calistirin." -ForegroundColor Red; exit 1 }
& $adb devices
Write-Host "Kuruluyor: $Apk" -ForegroundColor Cyan
& $adb install -r -d $Apk
if ($LASTEXITCODE -eq 0) { Write-Host "Kurulum tamam." -ForegroundColor Green }
