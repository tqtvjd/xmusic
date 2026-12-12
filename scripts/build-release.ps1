#requires -Version 7.0
<#
.SYNOPSIS
构建 XMusic Release APK，并核对 APK 签名证书与指定密钥库的指纹。
.DESCRIPTION
默认使用当前 Windows 用户保存的加密凭据。成品写入 _reference/release。
省略版本参数时，由 Gradle 按项目规则决定版本。
.EXAMPLE
pwsh -NoProfile -File .\scripts\build-release.ps1 -VersionName 0.1.0-alpha02 -VersionCode 2
#>
[CmdletBinding()]
param(
    [string]$KeystorePath = 'D:\AndroidDev\Cert\XMusic\xmusic-release.p12',
    [string]$CredentialPath = 'D:\AndroidDev\Cert\XMusic\xmusic-release-password.clixml',
    [string]$VersionName,
    [ValidateRange(1, 2100000000)]
    [int]$VersionCode,
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$keystore = (Get-Item -LiteralPath $KeystorePath).FullName
$credential = Import-Clixml -LiteralPath $CredentialPath
if ($credential -isnot [System.Management.Automation.PSCredential]) {
    throw '加密凭据必须包含签名别名和密钥库口令。'
}
if (-not $env:JAVA_HOME -or -not $env:ANDROID_HOME) {
    throw '请先配置 JAVA_HOME 和 ANDROID_HOME。'
}
$keytool = (Get-Item -LiteralPath (Join-Path $env:JAVA_HOME 'bin\keytool.exe')).FullName
$apkSigner = (Get-Item -LiteralPath (Join-Path $env:ANDROID_HOME 'build-tools\35.0.0\apksigner.bat')).FullName
$gradleArgs = @(
    'testDebugUnitTest', ':composeApp:assembleDebug', ':composeApp:assembleRelease',
    '--no-daemon', '--no-configuration-cache', '--console=plain'
)
if ($Offline) {
    $gradleArgs += '--offline'
}

$password = $credential.GetNetworkCredential().Password
$buildEnvironment = @{
    XMUSIC_RELEASE_KEYSTORE_PATH = $keystore
    ANDROID_KEYSTORE_PASSWORD = $password
    ANDROID_KEY_PASSWORD = $password
    ANDROID_KEY_ALIAS = $credential.UserName
}
if ($PSBoundParameters.ContainsKey('VersionName')) {
    $buildEnvironment.XMUSIC_RELEASE_VERSION_NAME = $VersionName
}
if ($PSBoundParameters.ContainsKey('VersionCode')) {
    $buildEnvironment.XMUSIC_RELEASE_VERSION_CODE = [string]$VersionCode
}

$originalEnvironment = @{}
Push-Location -LiteralPath $repoRoot
try {
    foreach ($name in $buildEnvironment.Keys) {
        $originalEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $buildEnvironment[$name], 'Process')
    }

    $keyInfo = & $keytool '-J-Duser.language=en' '-J-Duser.country=US' -list -v `
        -storetype PKCS12 -keystore $keystore -alias $credential.UserName '-storepass:env' ANDROID_KEYSTORE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw '无法读取指定的签名密钥库。' }
    $keyFingerprint = $keyInfo | Select-String '^\s*SHA256:\s*([A-F0-9:]+)\s*$' | Select-Object -First 1
    if (-not $keyFingerprint) { throw '无法读取密钥库证书的 SHA-256 指纹。' }
    $expectedFingerprint = $keyFingerprint.Matches[0].Groups[1].Value.Replace(':', '')

    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Gradle 构建失败，退出码 $LASTEXITCODE。" }
} finally {
    foreach ($name in $originalEnvironment.Keys) {
        if ($null -eq $originalEnvironment[$name]) {
            Remove-Item -LiteralPath "Env:$name" -ErrorAction SilentlyContinue
        } else {
            [Environment]::SetEnvironmentVariable($name, $originalEnvironment[$name], 'Process')
        }
    }
    Pop-Location
}

$apkDirectory = Join-Path $repoRoot 'composeApp\build\outputs\apk\release'
$apk = Join-Path $apkDirectory 'composeApp-release.apk'
$signatureInfo = & $apkSigner verify --print-certs $apk
if ($LASTEXITCODE -ne 0) { throw 'Release APK 验签失败。' }
$apkFingerprint = $signatureInfo | Select-String '^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$'
if (@($apkFingerprint).Count -ne 1 -or $apkFingerprint.Matches[0].Groups[1].Value -ne $expectedFingerprint) {
    throw 'APK 的签名证书与指定密钥库不一致。'
}

$metadata = Get-Content -LiteralPath (Join-Path $apkDirectory 'output-metadata.json') -Raw | ConvertFrom-Json
$release = $metadata.elements | Where-Object { $_.outputFile -eq 'composeApp-release.apk' }
if ($metadata.applicationId -ne 'com.xmusic.app' -or -not $release) {
    throw '无法确认 Release APK 的包名和版本。'
}
$version = $release.versionName -replace '[^a-zA-Z0-9._-]', '_'
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$destination = New-Item -ItemType Directory -Path (Join-Path $repoRoot '_reference\release') -Force
$output = Join-Path $destination.FullName "XMusic-$version-$timestamp-arm64-v8a.apk"
Copy-Item -LiteralPath $apk -Destination $output
Write-Host 'Release APK 签名验证通过。'
Write-Host "版本 $($release.versionName)，versionCode $($release.versionCode)"
Write-Host "签名证书 SHA-256 $expectedFingerprint"
Write-Host "APK SHA-256 $((Get-FileHash -LiteralPath $output -Algorithm SHA256).Hash)"
Write-Output $output
