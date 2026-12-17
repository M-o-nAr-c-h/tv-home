# Checks a published release's APK: signed with the official key only, listed in kit\apk-sha256.txt,
# the digest GitHub shows for it, the version in its name and tag, and not debuggable.
#   .\tests\release-check.ps1 -Tag v1.0            (needs gh, signed in or GH_TOKEN set)
#   .\tests\release-check.ps1 -Tag v1.0 -Apk x.apk (checks a file you already have instead of downloading)
# The APK hash list (kit\apk-sha256.txt) is read from the release's own tag (-ShaList gives another file), and this script and its
# pinned key are taken from where it is run, never from the release being checked.
param([Parameter(Mandatory)][string]$Tag, [string]$Apk, [string]$Repo = 'M-o-nAr-c-h/tv-home', [string]$ShaList)
$ErrorActionPreference = 'Stop'

# The official signing certificate (also in SECURITY.md). Pinned here on purpose: it must never follow the APK.
$official = '79b81429631bbfb5957f7629aba8459f0c1c4b78a8a8d6b891201f35d1986571'

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt = "$sdk\build-tools\34.0.0"
$root = Split-Path $PSScriptRoot -Parent
$bad = 0
function Fail($m) { Write-Host "FAIL: $m"; $script:bad++ }
function Pass($m) { Write-Host "ok:   $m" }

if ($Tag -notmatch '^v(\d+(\.\d+){1,3})$') { Write-Host "FAIL: tag '$Tag' isn't v<version> (2 to 4 numbers, as in v1.0)"; exit 1 }
$version = $Matches[1]
$name = "M-o-nAr-c-h-$version.apk"

$assets = gh api "repos/$Repo/releases/tags/$Tag" --jq '.assets[] | [.name, .digest] | @tsv'
if ($LASTEXITCODE -ne 0) { Write-Host "FAIL: can't read release $Tag"; exit 1 }
$apks = @($assets | Where-Object { $_ -match '\.apk\t' })
if ($apks.Count -ne 1) { Fail "the release has $($apks.Count) APKs, wants exactly 1" }
$row = $apks | Select-Object -First 1
$assetName, $digest = $row -split "`t"
if ($assetName -ceq $name) { Pass "APK named $name" } else { Fail "APK is named '$assetName', wants '$name'" }

if (-not $Apk) {
    $dir = Join-Path ([IO.Path]::GetTempPath()) ("release-check-" + [guid]::NewGuid())
    New-Item -ItemType Directory $dir | Out-Null
    gh release download $Tag --repo $Repo --pattern $assetName --dir $dir
    if ($LASTEXITCODE -ne 0) { Write-Host "FAIL: download failed"; exit 1 }
    $Apk = Join-Path $dir $assetName
}

$sha = (Get-FileHash $Apk -Algorithm SHA256).Hash.ToLowerInvariant()
if ($digest -ceq "sha256:$sha") { Pass "GitHub's digest matches ($sha)" } else { Fail "GitHub lists '$digest', the file is sha256:$sha" }

if ($ShaList) { $shaLines = Get-Content -LiteralPath $ShaList }
else {
    $shaLines = git -C $root show "refs/tags/${Tag}:kit/apk-sha256.txt"
    if ($LASTEXITCODE -ne 0) { Write-Host "FAIL: can't read kit/apk-sha256.txt at $Tag (fetch the tags first)"; exit 1 }
}
$listed = @($shaLines | Where-Object { $_ -match '^[0-9a-f]{64}  \S+$' })
if ($listed -ccontains "$sha  $name") { Pass "listed in kit\apk-sha256.txt at $Tag" } else { Fail "'$sha  $name' isn't in kit\apk-sha256.txt at $Tag" }

$certs = & "$bt\apksigner.bat" verify --print-certs $Apk 2>&1 | Out-String
if ($LASTEXITCODE -ne 0) { Fail "apksigner verify failed: $certs" }
$digests = @([regex]::Matches($certs, 'certificate SHA-256 digest: ([0-9a-f]{64})') | ForEach-Object { $_.Groups[1].Value })
if ($digests.Count -eq 1 -and $digests[0] -ceq $official) { Pass "signed only with the official key" }
else { Fail "signer digests: $($digests -join ', '); wants only $official" }

$badging = & "$bt\aapt2.exe" dump badging $Apk | Select-Object -First 1
if ($badging -match "^package: name='com\.home\.tvlauncher' versionCode='\d+' versionName='$([regex]::Escape($version))'") { Pass "version $version inside" }
else { Fail "badging says: $badging" }
if (& "$bt\aapt2.exe" dump badging $Apk | Select-String -SimpleMatch 'application-debuggable') { Fail "the APK is debuggable" } else { Pass "not debuggable" }

if ($bad) { Write-Host "$bad check(s) failed"; exit 1 }
Write-Host "release $Tag ok"
