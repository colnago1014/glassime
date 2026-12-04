# Build the Windows companion client (same sync protocol as the Android app).
param(
    [string]$SdkRoot = (Join-Path $PSScriptRoot "..\android-sdk")
)

$ErrorActionPreference = "Continue"
$ProjectRoot = $PSScriptRoot
$SdkRoot = (Resolve-Path $SdkRoot).Path

$ktCompiler = Join-Path $SdkRoot "kotlin\kotlin-compiler-embeddable.jar"
$ktStdlib = Join-Path $SdkRoot "kotlin\kotlin-stdlib.jar"
$ktCoroutines = Join-Path $SdkRoot "kotlin\kotlinx-coroutines-core-jvm.jar"
$ktTrove = Join-Path $SdkRoot "kotlin\trove4j.jar"
$ktAnnotations = Join-Path $SdkRoot "kotlin\annotations.jar"
$compilerCp = "$ktCompiler;$ktStdlib;$ktCoroutines;$ktTrove;$ktAnnotations"

$outDir = Join-Path $ProjectRoot "build\desktop"
$classesDir = Join-Path $outDir "classes"
$distDir = Join-Path $ProjectRoot "dist"

if (Test-Path $outDir) { Remove-Item $outDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $classesDir, $distDir | Out-Null

$sources = @()
$sources += Get-ChildItem (Join-Path $ProjectRoot "app\src\main\kotlin\com\colna\glassime\sync") -Filter *.kt |
    ForEach-Object FullName
$sources += (Join-Path $ProjectRoot "desktop\DesktopMain.kt")

Write-Host "[1/2] kotlinc desktop"
$out = & java -cp $compilerCp org.jetbrains.kotlin.cli.jvm.K2JVMCompiler `
    -no-stdlib -no-reflect -classpath $ktStdlib -d $classesDir @sources 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) {
    Write-Host $out
    throw "kotlinc failed"
}

Write-Host "[2/2] jar"
$manifest = Join-Path $outDir "MANIFEST.MF"
Set-Content -Path $manifest -Value "Main-Class: com.colna.glassime.desktop.DesktopMainKt" -Encoding ASCII
$jarPath = Join-Path $distDir "glassime-desktop.jar"
& jar cfm $jarPath $manifest -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }

Write-Host ""
Write-Host "JAR: $jarPath" -ForegroundColor Green
Write-Host "run: java -cp `"$jarPath;$ktStdlib`" com.colna.glassime.desktop.DesktopMainKt --name 我的电脑 --pass 口令"
