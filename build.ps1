# GlassIME build script: no Gradle, no Android Studio.
# aapt2 compile -> aapt2 link -> (javac R.java) -> kotlinc or javac -> d8 -> repackage -> zipalign -> apksigner
param(
    [string]$SdkRoot = (Join-Path $PSScriptRoot "..\android-sdk"),
    [switch]$Install,
    [switch]$Java
)

$ErrorActionPreference = "Continue"
$ProjectRoot = $PSScriptRoot
$SdkRoot = (Resolve-Path $SdkRoot).Path

$AppDir = Join-Path $ProjectRoot "app"
$SrcDir = Join-Path $AppDir "src\main"
$BuildDir = Join-Path $ProjectRoot "build"
$GenDir = Join-Path $BuildDir "gen"
$GenClassesDir = Join-Path $BuildDir "gen-classes"
$ClassesDir = Join-Path $BuildDir "classes"
$DexDir = Join-Path $BuildDir "dex"
$ResFlat = Join-Path $BuildDir "res-flat"

$kotlinDir = Join-Path $SrcDir "kotlin"
$javaDir = Join-Path $SrcDir "java"
$useKotlin = (-not $Java) -and (Test-Path $kotlinDir)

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
$ktCompiler = Join-Path $SdkRoot "kotlin\kotlin-compiler-embeddable.jar"
$ktStdlib = Join-Path $SdkRoot "kotlin\kotlin-stdlib.jar"
$ktCoroutines = Join-Path $SdkRoot "kotlin\kotlinx-coroutines-core-jvm.jar"
$ktTrove = Join-Path $SdkRoot "kotlin\trove4j.jar"
$ktAnnotations = Join-Path $SdkRoot "kotlin\annotations.jar"

foreach ($tool in @($aapt2, $d8, $zipalign, $apksigner, $androidJar)) {
    if (-not (Test-Path $tool)) { throw "missing tool: $tool" }
}

$manifest = Join-Path $SrcDir "AndroidManifest.xml"
$resDir = Join-Path $SrcDir "res"

function Invoke-Checked {
    param([string]$Label, [scriptblock]$Command)
    $ErrorActionPreference = "Continue"
    $output = & $Command 2>&1 | Out-String
    $code = $LASTEXITCODE
    if ($code -ne 0) {
        Write-Host $output
        throw "$Label failed (exit $code)"
    }
}

Write-Host "[1/7] clean build dir"
if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $GenDir, $GenClassesDir, $ClassesDir, $DexDir, $ResFlat | Out-Null

Write-Host "[2/7] aapt2 compile resources"
Invoke-Checked "aapt2 compile" { & $aapt2 compile --dir $resDir -o $ResFlat }
$flatFiles = Get-ChildItem $ResFlat -Recurse -Filter *.flat | ForEach-Object FullName
Write-Host "      $($flatFiles.Count) flat files"

Write-Host "[3/7] aapt2 link (shell apk + R.java)"
$baseApk = Join-Path $BuildDir "base.apk"
Invoke-Checked "aapt2 link" {
    & $aapt2 link -o $baseApk -I $androidJar --manifest $manifest --java $GenDir `
        -A (Join-Path $SrcDir "assets") `
        --min-sdk-version 26 --target-sdk-version 34 @flatFiles
}

$rJava = @(Get-ChildItem $GenDir -Recurse -Filter *.java | ForEach-Object FullName)

if ($useKotlin) {
    if (-not (Test-Path $ktCompiler) -or -not (Test-Path $ktStdlib)) {
        throw "kotlin compiler not found under $SdkRoot\kotlin"
    }

    Write-Host "[4/7] javac R.java (kotlin mode)"
    Invoke-Checked "javac R.java" {
        & javac -encoding UTF-8 --release 11 -cp $androidJar -d $GenClassesDir @rJava
    }

    Write-Host "[5/7] kotlinc"
    $ktFiles = @(Get-ChildItem $kotlinDir -Recurse -Filter *.kt | ForEach-Object FullName)
    $compileCp = "$androidJar;$ktStdlib;$GenClassesDir"
    Invoke-Checked "kotlinc" {
        & java -cp "$ktCompiler;$ktStdlib;$ktCoroutines;$ktTrove;$ktAnnotations" `
            org.jetbrains.kotlin.cli.jvm.K2JVMCompiler `
            -no-stdlib -no-reflect -jvm-target 11 -classpath $compileCp `
            -d $ClassesDir @ktFiles
    }
    $extraDexInputs = @($ktStdlib)
} else {
    Write-Host "[4/7] javac (java mode)"
    $javaFiles = @()
    $javaFiles += Get-ChildItem $javaDir -Recurse -Filter *.java | ForEach-Object FullName
    $javaFiles += $rJava
    $env:JAVA_TOOL_OPTIONS = "-Duser.language=en -Duser.country=US"
    $javacOutput = & javac -encoding UTF-8 --release 11 -cp $androidJar -d $ClassesDir @javaFiles 2>&1 | Out-String
    $javacExit = $LASTEXITCODE
    Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
    if ($javacExit -ne 0) {
        Write-Host $javacOutput
        throw "javac failed"
    }
    $extraDexInputs = @()
}

Write-Host "[6/7] d8 (min-api 26)"
$classesJar = Join-Path $BuildDir "classes.jar"
Invoke-Checked "jar" { & jar cf $classesJar -C $ClassesDir . }
Invoke-Checked "d8" {
    & $d8 --release --lib $androidJar --min-api 26 --output $DexDir $classesJar @extraDexInputs
}
$dexPath = Join-Path $DexDir "classes.dex"

Write-Host "[7/7] package + zipalign + sign"
$unaligned = Join-Path $BuildDir "unaligned.apk"
Copy-Item $baseApk $unaligned -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unaligned, "Update")
try {
    $null = [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, $dexPath, "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
    # 原生库（librime_jni.so）直接塞进 lib/<abi>/
    $jniRoot = Join-Path $SrcDir "jniLibs"
    if (Test-Path $jniRoot) {
        Get-ChildItem $jniRoot -Directory | ForEach-Object {
            $abi = $_.Name
            Get-ChildItem $_.FullName -Filter *.so | ForEach-Object {
                $entryName = "lib/$abi/$($_.Name)"
                $null = [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                    $zip, $_.FullName, $entryName, [System.IO.Compression.CompressionLevel]::NoCompression)
                Write-Host "      + $entryName"
            }
        }
    }
} finally {
    $zip.Dispose()
}

$aligned = Join-Path $BuildDir "aligned.apk"
Invoke-Checked "zipalign" { & $zipalign -f -p 4 $unaligned $aligned }

$keystore = Join-Path $ProjectRoot "debug.keystore"
if (-not (Test-Path $keystore)) {
    Write-Host "      generating debug keystore"
    & keytool -genkeypair -keystore $keystore -alias androiddebugkey `
        -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=Android Debug,O=Android,C=US" 2>&1 | Out-Null
    if (-not (Test-Path $keystore)) { throw "keytool failed" }
}

$apk = Join-Path $BuildDir "glassime-debug.apk"
Invoke-Checked "apksigner" {
    & $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android --out $apk $aligned
}

$sizeMb = [math]::Round((Get-Item $apk).Length / 1MB, 2)
Write-Host ""
Write-Host "APK: $apk ($sizeMb MB, $(if ($useKotlin) { 'kotlin' } else { 'java' }))" -ForegroundColor Green

if ($Install) {
    if (-not (Test-Path $adb)) { throw "adb not found: $adb" }
    Write-Host "installing..."
    & $adb install -r $apk
}
