# GlassIME build script: no Gradle, no Android Studio.
# aapt2 compile -> aapt2 link -> javac -> d8 -> repackage -> zipalign -> apksigner
param(
    [string]$SdkRoot = (Join-Path $PSScriptRoot "..\android-sdk"),
    [switch]$Install
)

$ErrorActionPreference = "Continue"
$ProjectRoot = $PSScriptRoot
$SdkRoot = (Resolve-Path $SdkRoot).Path

$AppDir = Join-Path $ProjectRoot "app"
$SrcDir = Join-Path $AppDir "src\main"
$BuildDir = Join-Path $ProjectRoot "build"
$GenDir = Join-Path $BuildDir "gen"
$ClassesDir = Join-Path $BuildDir "classes"
$DexDir = Join-Path $BuildDir "dex"
$ResFlat = Join-Path $BuildDir "res-flat"

$buildTools = Get-ChildItem (Join-Path $SdkRoot "build-tools") -Directory |
    Sort-Object Name -Descending | Select-Object -First 1
if (-not $buildTools) { throw "build-tools not found under $SdkRoot\build-tools" }

$platform = Get-ChildItem (Join-Path $SdkRoot "platforms") -Directory |
    Sort-Object Name -Descending | Select-Object -First 1
if (-not $platform) { throw "platform not found under $SdkRoot\platforms" }

$aapt2 = Join-Path $buildTools.FullName "aapt2.exe"
$d8 = Join-Path $buildTools.FullName "d8.bat"
$zipalign = Join-Path $buildTools.FullName "zipalign.exe"
$apksigner = Join-Path $buildTools.FullName "apksigner.bat"
$androidJar = Join-Path $platform.FullName "android.jar"
$adb = Join-Path (Join-Path $SdkRoot "platform-tools") "adb.exe"

foreach ($tool in @($aapt2, $d8, $zipalign, $apksigner, $androidJar)) {
    if (-not (Test-Path $tool)) { throw "missing tool: $tool" }
}

$manifest = Join-Path $SrcDir "AndroidManifest.xml"
$resDir = Join-Path $SrcDir "res"

Write-Host "[1/7] clean build dir"
if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $GenDir, $ClassesDir, $DexDir, $ResFlat | Out-Null

Write-Host "[2/7] aapt2 compile resources"
& $aapt2 compile --dir $resDir -o $ResFlat
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
$flatFiles = Get-ChildItem $ResFlat -Recurse -Filter *.flat | ForEach-Object FullName
Write-Host "      $($flatFiles.Count) flat files"

Write-Host "[3/7] aapt2 link (shell apk + R.java)"
$baseApk = Join-Path $BuildDir "base.apk"
& $aapt2 link -o $baseApk -I $androidJar --manifest $manifest --java $GenDir `
    --min-sdk-version 26 --target-sdk-version 34 @flatFiles
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[4/7] javac"
$javaFiles = @()
$javaFiles += Get-ChildItem (Join-Path $SrcDir "java") -Recurse -Filter *.java | ForEach-Object FullName
$javaFiles += Get-ChildItem $GenDir -Recurse -Filter *.java | ForEach-Object FullName
$env:JAVA_TOOL_OPTIONS = "-Duser.language=en -Duser.country=US"
$ErrorActionPreference = "Continue"
$javacOutput = & javac -encoding UTF-8 --release 11 `
    -cp $androidJar -d $ClassesDir @javaFiles 2>&1 | Out-String
$javacExit = $LASTEXITCODE
$ErrorActionPreference = "Continue"
Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
if ($javacExit -ne 0) {
    Write-Host $javacOutput
    throw "javac failed"
}

Write-Host "[5/7] d8 (min-api 26)"
$classesJar = Join-Path $BuildDir "classes.jar"
& jar cf $classesJar -C $ClassesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& $d8 --release --lib $androidJar --min-api 26 --output $DexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }
$dexPath = Join-Path $DexDir "classes.dex"

Write-Host "[6/7] repackage + zipalign"
$unaligned = Join-Path $BuildDir "unaligned.apk"
Copy-Item $baseApk $unaligned -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unaligned, "Update")
try {
    $null = [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, $dexPath, "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
} finally {
    $zip.Dispose()
}

$aligned = Join-Path $BuildDir "aligned.apk"
& $zipalign -f -p 4 $unaligned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[7/7] apksigner"
$keystore = Join-Path $ProjectRoot "debug.keystore"
if (-not (Test-Path $keystore)) {
    Write-Host "      generating debug keystore"
    & keytool -genkeypair -keystore $keystore -alias androiddebugkey `
        -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Android Debug,O=Android,C=US" 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $keystore)) { throw "keytool failed" }
}

$apk = Join-Path $BuildDir "glassime-debug.apk"
& $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apk $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

$sizeMb = [math]::Round((Get-Item $apk).Length / 1MB, 2)
Write-Host ""
Write-Host "APK: $apk ($sizeMb MB)" -ForegroundColor Green

if ($Install) {
    if (-not (Test-Path $adb)) { throw "adb not found: $adb" }
    Write-Host "installing..."
    & $adb install -r $apk
}
