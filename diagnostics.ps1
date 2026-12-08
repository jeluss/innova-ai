<#
.SYNOPSIS  Collects INNOVA Drive / Android Auto diagnostics from the connected phone.
.DESCRIPTION
  Writes diagnostics-<date>.txt: device + Android version, Android Auto / Maps / Spotify versions,
  INNOVA services state, media sessions, and a filtered logcat. No personal data is collected beyond
  what dumpsys prints for these packages; review the file before sharing.
.EXAMPLE   .\diagnostics.ps1
.EXAMPLE   .\diagnostics.ps1 -Dhu     # also starts the Desktop Head Unit (phone must be in AA developer mode with head unit server running)
#>
param([switch]$Dhu)
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$adb = Join-Path $sdk "platform-tools\adb.exe"
$out = Join-Path $PSScriptRoot ("diagnostics-" + (Get-Date -Format "yyyyMMdd-HHmmss") + ".txt")
function Section($t, $cmd) { "`n===== $t =====" | Out-File $out -Append; (& $adb shell $cmd 2>&1) | Out-File $out -Append }
"INNOVA Drive diagnostics $(Get-Date)" | Out-File $out
(& $adb devices -l) | Out-File $out -Append
Section "Device" "getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.version.sdk"
foreach ($p in "com.innova.drive","com.google.android.projection.gearhead","com.google.android.apps.maps","com.spotify.music") {
    Section "Package $p" "dumpsys package $p | grep -E 'versionName|enabled=|firstInstallTime|installerPackageName'"
}
Section "INNOVA components" "dumpsys package com.innova.drive | grep -A2 -E 'CarAppService|MediaLibraryService|MediaBrowserService'"
Section "Media sessions" "dumpsys media_session | head -n 120"
Section "Logcat (INNOVA, CarApp, Media)" "logcat -d -t 2000 | grep -iE 'innova|CarApp|MediaSession|ExoPlayer|gearhead' | tail -n 600"
Write-Host "Rapor: $out" -ForegroundColor Green
if ($Dhu) {
    & $adb forward tcp:5277 tcp:5277
    $dhuExe = Join-Path $sdk "extras\google\auto\desktop-head-unit.exe"
    if (Test-Path $dhuExe) { Start-Process $dhuExe } else { Write-Host "DHU yok: setup.ps1 calistirin" -ForegroundColor Yellow }
}
