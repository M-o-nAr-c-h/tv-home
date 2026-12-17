# Builds build\M-o-nAr-c-h.apk with the plain Android SDK tools (no Gradle).
# -NewKey makes a new signing key when there is none (a first build, or CI). Without it a missing key or
# password stops the build, so a release can never be signed with a different key by accident.
param([switch]$NewKey)
$here = $PSScriptRoot
# JDK 17: $env:JAVA_HOME if it is set, else the newest Microsoft OpenJDK 17 install
if (-not ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\javac.exe"))) {
    $env:JAVA_HOME = Get-ChildItem "C:\Program Files\Microsoft" -Directory -ErrorAction SilentlyContinue |
        Where-Object Name -match '^jdk-17' | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $env:JAVA_HOME) { Write-Host "FAILED: no JDK 17 found. Install Microsoft OpenJDK 17 or set JAVA_HOME."; exit 1 }
$jbin = "$env:JAVA_HOME\bin"
$env:PATH = "$jbin;$env:PATH"
# Android SDK: $env:ANDROID_HOME if it is set, else the usual place; build-tools 34.0.0 and platform 34
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt = "$sdk\build-tools\34.0.0"
$jar = "$sdk\platforms\android-34\android.jar"
$out = "$here\build"
foreach ($need in "$bt\aapt2.exe", "$bt\d8.bat", $jar) {
    if (-not (Test-Path $need)) { Write-Host "FAILED: $need not found (need build-tools 34.0.0 and platform android-34)"; exit 1 }
}
Write-Host "JDK: $env:JAVA_HOME | SDK: $sdk (build-tools 34.0.0, android-34)"

function Assert-Step($name) { if ($LASTEXITCODE -ne 0) { Write-Host "FAILED: $name"; exit 1 } }

Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
# a file left behind (locked by another program) could slip old code into the APK
if (Test-Path $out) { Write-Host "FAILED: couldn't clear $out (is a file in it open in another program?)"; exit 1 }
New-Item -ItemType Directory -Force "$out\gen", "$out\classes", "$out\d8" | Out-Null

# the version lives in version.properties only (tests\kit-tests.ps1 checks the kit and the docs agree)
$ver = @{}
foreach ($line in Get-Content "$here\version.properties") { if ($line -match '^\s*(code|name)\s*=\s*(\S+)\s*$') { $ver[$Matches[1]] = $Matches[2] } }
if (-not ($ver.code -match '^\d+$' -and $ver.name -match '^\d+(\.\d+)+$')) { Write-Host "FAILED: version.properties needs code=<number> and name=<x.y.z>"; exit 1 }
Write-Host "Version $($ver.name) (code $($ver.code))"

& "$bt\aapt2.exe" compile --dir "$here\res" -o "$out\res.zip"; Assert-Step "aapt2 compile"
& "$bt\aapt2.exe" link -o "$out\unsigned.apk" -I $jar --manifest "$here\AndroidManifest.xml" `
    --java "$out\gen" --min-sdk-version 28 --target-sdk-version 34 `
    --version-code $ver.code --version-name $ver.name "$out\res.zip"; Assert-Step "aapt2 link"

$srcs = Get-ChildItem -Recurse "$here\src", "$out\gen" -Filter *.java | ForEach-Object FullName
& "$jbin\javac.exe" -encoding UTF-8 --release 8 -classpath $jar -d "$out\classes" $srcs; Assert-Step "javac"

# one jar instead of every .class file on the command line (Windows limits its length)
& "$jbin\jar.exe" cf "$out\classes.jar" -C "$out\classes" .; Assert-Step "jar"
& "$bt\d8.bat" --release --min-api 28 --lib $jar --output "$out\d8" "$out\classes.jar"; Assert-Step "d8"

Add-Type -AssemblyName System.IO.Compression.FileSystem
try {
    $zip = [IO.Compression.ZipFile]::Open("$out\unsigned.apk", 'Update')
    $codeFiles = @(Get-ChildItem "$out\d8" -File)
    # the APK holds exactly one classes.dex; a second one would be left out and the app would crash
    if ($codeFiles.Count -ne 1 -or $codeFiles[0].Name -ne 'classes.dex') { $zip.Dispose(); Write-Host "FAILED: d8 made $($codeFiles.Count) files ($($codeFiles.Name -join ', ')), expected only classes.dex"; exit 1 }
    $code = $codeFiles[0]
    [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $code.FullName, $code.Name)
    $zip.Dispose()
} catch { Write-Host "FAILED: adding the compiled code to the APK: $_"; exit 1 }

& "$bt\zipalign.exe" -f -p 4 "$out\unsigned.apk" "$out\aligned.apk"; Assert-Step "zipalign"

$ks = "$here\debug.keystore"
# Signing password, never on a command line: $env:MONARCH_KEY_PASS, else the one-line file
# %USERPROFILE%\.monarch\signing.pass, else signing.pass next to this script (all kept out of git).
# Change it with keytool -storepasswd (PKCS12: one password for store and key); the signature stays the same.
$passFile = @("$env:USERPROFILE\.monarch\signing.pass", "$here\signing.pass") | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -First 1
$ksPass = if ($env:MONARCH_KEY_PASS) { 'env:MONARCH_KEY_PASS' } elseif ($passFile) { "file:$passFile" } else { $null }
if (-not $env:MONARCH_KEY_PASS -and $passFile) {
    $line = @([IO.File]::ReadAllLines($passFile))[0]
    # the tools take the first line exactly: a stray space or tab would become part of the password
    if (-not $line -or $line -ne $line.Trim()) { Write-Host "FAILED: the first line of $passFile is empty or has spaces around the password."; exit 1 }
    Remove-Variable line
}
if (-not $ksPass) { Write-Host "FAILED: no signing password (set MONARCH_KEY_PASS or create %USERPROFILE%\.monarch\signing.pass)."; exit 1 }
if (-not (Test-Path $ks)) {
    if (-not $NewKey) { Write-Host "FAILED: no signing key ($ks). Restore your key, or run with -NewKey to make a new one (installed copies then can't be updated)."; exit 1 }
    $ktPass = if ($ksPass -like 'env:*') { '-storepass:env', 'MONARCH_KEY_PASS' } else { '-storepass:file', $passFile }
    & "$jbin\keytool.exe" -genkeypair -keystore $ks -storetype PKCS12 @ktPass -alias tvhome `
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=M-o-nAr-c-h" 2>$null; Assert-Step "keytool"
} elseif ($NewKey) { Write-Host "FAILED: -NewKey, but a signing key already exists ($ks). Nothing was changed."; exit 1 }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass $ksPass `
    --out "$out\M-o-nAr-c-h.apk" "$out\aligned.apk"; Assert-Step "apksigner"

Write-Host ("BUILT {0} ({1:N0} KB)" -f "$out\M-o-nAr-c-h.apk", ((Get-Item "$out\M-o-nAr-c-h.apk").Length / 1KB))
