# Runs unit tests and builds the signed release APK into dist\IHE1B-Downloader.apk
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$env:JAVA_HOME = 'C:\Users\ihe1b\Tools\jdk17'
$env:ANDROID_HOME = 'C:\Users\ihe1b\Tools\android-sdk'
$gradle = 'C:\Users\ihe1b\Tools\gradle-8.7\bin\gradle.bat'

"sdk.dir=$($env:ANDROID_HOME -replace '\\', '/')" | Set-Content -Encoding ascii (Join-Path $root 'local.properties')
if (-not (Test-Path (Join-Path $root 'credentials\keystore.properties'))) { & (Join-Path $PSScriptRoot 'create-keystore.ps1') }

Push-Location $root
try {
    $ErrorActionPreference = 'Continue' # Gradle writes warnings to stderr
    & $gradle --no-daemon --console=plain :app:testReleaseUnitTest :app:assembleRelease
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($code -ne 0) { throw "Gradle failed ($code)" }
} finally { Pop-Location }

$out = Join-Path $root 'dist'
New-Item -ItemType Directory -Force $out | Out-Null
Copy-Item (Join-Path $root 'app\build\outputs\apk\release\app-release.apk') (Join-Path $out 'IHE1B-Downloader.apk') -Force
Write-Output ("APK: {0} ({1:N1} MB)" -f (Join-Path $out 'IHE1B-Downloader.apk'), ((Get-Item (Join-Path $out 'IHE1B-Downloader.apk')).Length / 1MB))
