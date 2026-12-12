param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$DebugKeystore = (Join-Path ($env:ANDROID_USER_HOME ?? "$env:USERPROFILE/.android") 'debug.keystore')
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$output = Join-Path $repo 'build/playback-a11y-android'
$androidJar = Join-Path $Sdk 'platforms/android-35/android.jar'
$buildTools = Join-Path $Sdk 'build-tools/35.0.0'
New-Item -ItemType Directory -Force -Path $output | Out-Null

function Invoke-Checked([string]$Command, [string[]]$Arguments) {
    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Command 执行失败（$LASTEXITCODE）" }
}

Push-Location $output
try {
    @'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.xmusic.verify.accessibility">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35" />
    <application android:label="XMusic 无障碍测试" />
    <instrumentation android:name=".PlaybackAccessibilityCheck" android:targetPackage="com.xmusic.app.sessionverify" />
</manifest>
'@ | Set-Content -LiteralPath AndroidManifest.xml -Encoding utf8

    Invoke-Checked javac @('-encoding', 'UTF-8', '--release', '8', '-classpath', $androidJar, '-d', '.', (Join-Path $PSScriptRoot 'android/PlaybackAccessibilityCheck.java'))
    Invoke-Checked (Join-Path $buildTools 'd8.bat') @('--lib', $androidJar, '--min-api', '26', '--output', '.', 'com/xmusic/verify/accessibility/PlaybackAccessibilityCheck.class')
    $aapt = Join-Path $buildTools 'aapt.exe'
    Invoke-Checked $aapt @('package', '-f', '-M', 'AndroidManifest.xml', '-I', $androidJar, '-F', 'unsigned.apk')
    Invoke-Checked $aapt @('add', 'unsigned.apk', 'classes.dex')
    Invoke-Checked (Join-Path $buildTools 'apksigner.bat') @('sign', '--ks', $DebugKeystore, '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--out', 'playback-a11y.apk', 'unsigned.apk')
    Write-Output (Join-Path $output 'playback-a11y.apk')
} finally {
    Pop-Location
}
