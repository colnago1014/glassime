# Install the built APK, enable + select the IME, open the settings page.
param(
    [string]$SdkRoot = (Join-Path $PSScriptRoot "..\android-sdk"),
    [string]$Apk = (Join-Path $PSScriptRoot "build\glassime-debug.apk")
)

$ErrorActionPreference = "Continue"
$adb = Join-Path (Join-Path $SdkRoot "platform-tools") "adb.exe"
$ime = "com.colna.glassime/.GlassImeService"

if (-not (Test-Path $adb)) { throw "adb not found: $adb" }
if (-not (Test-Path $Apk)) { throw "apk not found: $Apk (run build.ps1 first)" }

Write-Host "[1/4] waiting for device..."
& $adb wait-for-device
$devices = (& $adb devices) -join "`n"
Write-Host $devices

Write-Host "[2/4] installing $Apk"
& $adb install -r $Apk
if ($LASTEXITCODE -ne 0) { throw "install failed" }

Write-Host "[3/4] enabling IME ($ime)"
& $adb shell ime enable $ime
& $adb shell ime set $ime

Write-Host "[4/4] launching settings activity"
& $adb shell am start -n com.colna.glassime/.SettingsActivity

Write-Host ""
Write-Host "done. current IME list:" -ForegroundColor Green
& $adb shell ime list -s
