<#
.SYNOPSIS  Builds INNOVA Drive APKs.
.EXAMPLE   .\build.ps1            # debug APK + unit tests
.EXAMPLE   .\build.ps1 -Release   # minified release APK (signed with INNOVA_KEYSTORE_* env vars, else repo debug key)
.EXAMPLE   .\build.ps1 -SkipTests
#>
param([switch]$Release, [switch]$SkipTests)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$tasks = @()
if (-not $SkipTests) { $tasks += "testDebugUnitTest" }
$tasks += ":app:assembleDebug"
if ($Release) { $tasks += ":app:assembleRelease" }
& .\gradlew.bat @tasks --stacktrace
if ($LASTEXITCODE -ne 0) { Write-Host "Derleme BASARISIZ" -ForegroundColor Red; exit $LASTEXITCODE }
Write-Host "`nAPK dosyalari:" -ForegroundColor Green
Get-ChildItem -Recurse app\build\outputs\apk -Filter *.apk | ForEach-Object { "  " + $_.FullName }
