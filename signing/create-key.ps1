# Legt den eigenen Signaturschlüssel für Kalo an (einmalig).
# Das Passwort tippst du selbst ein; es landet nur in signing\keystore.properties auf diesem PC.
$ErrorActionPreference = 'Stop'

$dir = $PSScriptRoot
$jks = Join-Path $dir 'kalo-release.jks'
$props = Join-Path $dir 'keystore.properties'
if (Test-Path $jks) { throw "Es gibt schon einen Schlüssel: $jks - nicht überschreiben!" }

$keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
if (-not (Test-Path $keytool)) { $keytool = 'keytool' }

function Read-Secret([string]$prompt) {
    $s = Read-Host $prompt -AsSecureString
    [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
}

$pw = Read-Secret 'Neues Passwort für den Kalo-Schlüssel (mind. 8 Zeichen)'
$pw2 = Read-Secret 'Passwort wiederholen'
if ($pw -ne $pw2) { throw 'Die Passwörter stimmen nicht überein.' }
if ($pw.Length -lt 8) { throw 'Bitte mindestens 8 Zeichen verwenden.' }

& $keytool -genkeypair -keystore $jks -storetype PKCS12 -alias kalo `
    -keyalg RSA -keysize 4096 -validity 36500 `
    -dname 'CN=Kalo, C=DE' -storepass $pw -keypass $pw | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'keytool ist fehlgeschlagen.' }

# Backslashes müssen in .properties-Dateien verdoppelt werden.
$esc = $pw.Replace('\', '\\')
@"
storeFile=kalo-release.jks
storePassword=$esc
keyAlias=kalo
keyPassword=$esc
"@ | Set-Content -Path $props -Encoding utf8NoBOM

Write-Host ''
Write-Host 'Fertig. Angelegt wurden:' -ForegroundColor Green
Write-Host "  $jks"
Write-Host "  $props"
Write-Host ''
Write-Host 'Sichere beide Dateien (z. B. USB-Stick oder Passwort-Manager) und merk dir das Passwort.'
