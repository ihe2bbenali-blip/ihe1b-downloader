# Creates the release signing key once. Never overwrites. Password is random and is never printed.
$ErrorActionPreference = 'Stop'
$root  = Split-Path $PSScriptRoot -Parent
$cred  = Join-Path $root 'credentials'
$jks   = Join-Path $cred 'downloader-release.jks'
if (Test-Path $jks) { Write-Output "EXISTS: $jks - nothing changed."; exit 0 }
New-Item -ItemType Directory -Force $cred | Out-Null

$bytes = New-Object byte[] 24; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$pw = [Convert]::ToBase64String($bytes) -replace '[+/=]', 'x'
$keytool = 'C:\Users\ihe1b\Tools\jdk17\bin\keytool.exe'
$ErrorActionPreference = 'Continue' # keytool writes progress to stderr
& $keytool -genkeypair -keystore $jks -alias downloader -keyalg RSA -keysize 2048 -validity 10000 `
    -storepass $pw -keypass $pw -dname 'CN=IHE1B Downloader, O=IHE1B, C=FR' 2>$null | Out-Null
$ErrorActionPreference = 'Stop'
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jks)) { throw 'keytool failed' }

@"
storeFile=downloader-release.jks
storePassword=$pw
keyAlias=downloader
keyPassword=$pw
"@ | Set-Content -Encoding ascii (Join-Path $cred 'keystore.properties')
Write-Output "Created signing key in $cred (back this folder up privately)."
