# Checks for the kit's pure helpers in kit/common.ps1 (no TV needed).
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File .\tests\kit-tests.ps1
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\..\kit\common.ps1"
$script:run = 0; $script:failed = 0
function Eq($what, $want, $got) {
    $script:run++
    if ("$want" -ceq "$got" -and (($null -eq $want) -eq ($null -eq $got))) { return }
    $script:failed++
    Write-Host "FAIL $what`: wanted [$want] got [$got]"
}

# Every kit script parses (PowerShell 5.1) and is plain ASCII without a BOM
foreach ($k in Get-ChildItem "$PSScriptRoot\..\kit\*.ps1") {
    $tok = $null; $err = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile($k.FullName, [ref]$tok, [ref]$err)
    Eq "parses: $($k.Name)" 0 @($err).Count
    if (@($err).Count) { $err | Select-Object -First 3 | ForEach-Object { Write-Host "     $($_.Extent.StartLineNumber): $($_.Message)" } }
    $bytes = [IO.File]::ReadAllBytes($k.FullName)
    Eq "ASCII only: $($k.Name)" 0 @($bytes | Where-Object { $_ -gt 127 }).Count
}

$pkg = 'com.home.tvlauncher'
$ours = "$pkg/$pkg.TvHomeDream"
$theirs = 'com.google.android.backdrop/.Backdrop'

# Screensaver to give back on uninstall (newest backup first)
Eq 'newest backup used' $theirs (Select-PriorScreensaver @($theirs, 'com.other/.Old') $pkg)
Eq 'our own value skipped' $theirs (Select-PriorScreensaver @($ours, $theirs) $pkg)
Eq 'empty and null skipped' $theirs (Select-PriorScreensaver @('', '  ', 'null', $null, $theirs) $pkg)
Eq 'spaces trimmed' $theirs (Select-PriorScreensaver @("  $theirs  ") $pkg)
Eq 'only ours: none' $null (Select-PriorScreensaver @($ours, $ours) $pkg)
Eq 'no backups: none' $null (Select-PriorScreensaver @() $pkg)
Eq 'a similar package is not ours' 'com.home.tvlauncher2/.Dream' (Select-PriorScreensaver @('com.home.tvlauncher2/.Dream') $pkg)

# Was Wireless debugging kept on by setup?
Eq 'global flag on' $true (Test-KeptWirelessDebugging '1' $null)
Eq 'global flag with spaces' $true (Test-KeptWirelessDebugging " 1`n" $null)
Eq 'flag unset' $false (Test-KeptWirelessDebugging 'null' $null)
Eq 'flag read failed' $false (Test-KeptWirelessDebugging '' '')
Eq 'only in config.json' $true (Test-KeptWirelessDebugging 'null' '{"keep_wireless_debugging": true, "city": ""}')
Eq 'config says no' $false (Test-KeptWirelessDebugging 'null' '{"keep_wireless_debugging": false}')
Eq 'config text "TRUE" counts, as in the app' $true (Test-KeptWirelessDebugging 'null' '{"keep_wireless_debugging": "TRUE"}')
Eq 'config text "yes" does not' $false (Test-KeptWirelessDebugging 'null' '{"keep_wireless_debugging": "yes"}')
Eq 'config number 1 does not' $false (Test-KeptWirelessDebugging 'null' '{"keep_wireless_debugging": 1}')
Eq 'config unreadable' $false (Test-KeptWirelessDebugging 'null' '{not json')

# Saved-folder name: model and time only
$when = [datetime]::new(2026, 12, 15, 18, 5, 0)
Eq 'model and time' 'Smart_TV_Pro-2026-12-15-1805' (Get-SavedFolderName 'Smart TV Pro' $when)
Eq 'odd characters replaced' 'TV_Box_4K-2026-12-15-1805' (Get-SavedFolderName 'TV/Box:4K' $when)
Eq 'no model' 'TV-2026-12-15-1805' (Get-SavedFolderName '' $when)
Eq 'only odd characters' 'TV-2026-12-15-1805' (Get-SavedFolderName '***' $when)
Eq 'long model cut to 40' 40 ((Get-SavedFolderName ('x' * 100) $when) -replace '-2026-12-15-1805$', '').Length
Eq 'accented letters replaced' 'T_l_vision-2026-12-15-1805' (Get-SavedFolderName "T$([char]0xE9)l$([char]0xE9)vision" $when)
$name = Get-SavedFolderName ('@{serial=ABC123; model=X}' * 5) $when
Eq 'never over 60 characters' $true ($name.Length -le 60)
Eq 'safe characters only' $true ($name -match '^[A-Za-z0-9._-]+$')

# APK check: the hash list
$h22 = 'c6964bd5052a46d53c73732637fe5cf7f467a21815cee5e0e77413d9a2410e2b'
$h21 = 'f1432005795efd7535da6cd21ef2e52ada4f5619587bc89b4fd524c697a7bd39'
$l = Read-ApkHashList @('# comment', '', "  $h22  M-o-nAr-c-h-1.2.2.apk  ", "$($h21.ToUpper()) *M-o-nAr-c-h-1.2.1.apk",
    "$($h22.Substring(1))  M-o-nAr-c-h-9.apk", "$h22", "$h22  two words.apk", $null)
Eq 'list: good lines read' 2 $l.Count
Eq 'list: hash kept' $h22 $l['M-o-nAr-c-h-1.2.2.apk']
Eq 'list: upper case and * marker' $h21 $l['M-o-nAr-c-h-1.2.1.apk']
Eq 'list: short hash skipped' $false $l.ContainsKey('M-o-nAr-c-h-9.apk')
$kitList = Read-ApkHashList (Get-Content "$PSScriptRoot\..\kit\apk-sha256.txt")
$kitLines = @(Get-Content "$PSScriptRoot\..\kit\apk-sha256.txt" | Where-Object { $_.Trim() -and -not $_.Trim().StartsWith('#') })
Eq 'kit list: every release line read' $kitLines.Count $kitList.Count
Eq 'kit list: only the final release' 1 $kitList.Count
Eq 'kit list: 1.0' '99840187f62e63127e385f609aab223d3641fe7324971814e7da29ec2c65ab08' $kitList['M-o-nAr-c-h-1.0.apk']

# APK check: version from the file name
Eq 'version' '1.2.2' (Get-ApkVersion 'M-o-nAr-c-h-1.2.2.apk')
Eq 'two-part version' '1.10' (Get-ApkVersion 'M-o-nAr-c-h-1.10.apk')
Eq 'old name' $null (Get-ApkVersion 'TV-Home-1.0.apk')
Eq 'no version' $null (Get-ApkVersion 'M-o-nAr-c-h-.apk')
Eq 'extra ending' $null (Get-ApkVersion 'M-o-nAr-c-h-1.2.2.apk.exe')
Eq 'path characters' $null (Get-ApkVersion 'M-o-nAr-c-h-1.2/../x.apk')
Eq 'one-part version' $null (Get-ApkVersion 'M-o-nAr-c-h-1.apk')

# APK check: GitHub's published digest
$rel = [pscustomobject]@{ assets = @(
    [pscustomobject]@{ name = 'notes.txt'; digest = "sha256:$h21" },
    [pscustomobject]@{ name = 'M-o-nAr-c-h-1.2.2.apk'; digest = "sha256:$($h22.ToUpper())" }) }
Eq 'digest of the named asset' $h22 (Get-ReleaseDigest $rel 'M-o-nAr-c-h-1.2.2.apk')
Eq 'name must match exactly' $null (Get-ReleaseDigest $rel 'm-o-nar-c-h-1.2.2.apk')
Eq 'no such asset' $null (Get-ReleaseDigest $rel 'M-o-nAr-c-h-1.2.1.apk')
Eq 'not sha256' $null (Get-ReleaseDigest ([pscustomobject]@{ assets = @([pscustomobject]@{ name = 'a.apk'; digest = "sha1:$h22" }) }) 'a.apk')
Eq 'no digest' $null (Get-ReleaseDigest ([pscustomobject]@{ assets = @([pscustomobject]@{ name = 'a.apk' }) }) 'a.apk')
Eq 'no release' $null (Get-ReleaseDigest $null 'a.apk')

# APK check: the decision
$script:asked = 0
$gh = { param($n) $script:asked++; if ($n -eq 'M-o-nAr-c-h-1.3.apk') { $h21 } else { $null } }
Eq 'listed and equal' 'listed' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' $h22 $l $gh)
Eq 'upper-case hash given' 'listed' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' $h22.ToUpper() $l $gh)
Eq 'GitHub not asked for a listed name' 0 $script:asked
Eq 'listed, other hash' 'mismatch' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' ('0' + $h22.Substring(1)) $l $gh)
Eq '1.2.1 renamed to 1.2.2' 'mismatch' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' $h21 $l $gh)
Eq 'listed mismatch never asks GitHub' 0 $script:asked
Eq 'not a hash' 'mismatch' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' 'abc' $l $gh)
Eq 'newer, GitHub agrees' 'github' (Test-ApkHash 'M-o-nAr-c-h-1.3.apk' $h21 $l $gh)
Eq 'newer, GitHub differs' 'github-mismatch' (Test-ApkHash 'M-o-nAr-c-h-1.3.apk' $h22 $l $gh)
Eq 'newer, no answer' 'unknown' (Test-ApkHash 'M-o-nAr-c-h-1.4.apk' $h22 $l $gh)
Eq 'no list, GitHub agrees' 'github' (Test-ApkHash 'M-o-nAr-c-h-1.3.apk' $h21 $null $gh)
Eq 'GitHub answer in upper case' 'github' (Test-ApkHash 'M-o-nAr-c-h-1.3.apk' $h21 $l { param($n) $h21.ToUpper() })
Eq 'junk hash equal to junk answer' 'mismatch' (Test-ApkHash 'M-o-nAr-c-h-1.3.apk' 'abc' $l { param($n) 'abc' })
Eq 'no list, no GitHub' 'unknown' (Test-ApkHash 'M-o-nAr-c-h-1.2.2.apk' $h22 @{} $null)

# setup.ps1 refuses a changed APK before it connects to anything
$t = Join-Path ([IO.Path]::GetTempPath()) ("kit-apk-test-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $t | Out-Null
try {
    Copy-Item "$PSScriptRoot\..\kit\*.ps1", "$PSScriptRoot\..\kit\apk-sha256.txt" $t
    [IO.File]::WriteAllBytes("$t\M-o-nAr-c-h-1.2.2.apk", [byte[]](1, 2, 3))
    # nobody to answer the permissions question and no -Yes: stops before anything else (1.2.8)
    $out = & powershell -NoProfile -ExecutionPolicy Bypass -File "$t\setup.ps1" -SkipBackup -Device 127.0.0.1:9 2>&1 | Out-String
    Eq 'setup: no answer, no -Yes: exits 1' 1 $LASTEXITCODE
    Eq 'setup: no answer, no -Yes: says how to go on' $true ($out -match 'Run again with -Yes')
    Eq 'setup: no answer, no -Yes: stops before adb' $false ($out -match 'adb found|adb \(Google|Connecting to|Give the TV')
    $out = & powershell -NoProfile -ExecutionPolicy Bypass -File "$t\setup.ps1" -SkipBackup -Yes -Device 127.0.0.1:9 2>&1 | Out-String
    Eq 'setup: changed APK exits 1' 1 $LASTEXITCODE
    Eq 'setup: says why' $true ($out -match 'not a verified official release')
    Eq 'setup: stops before adb' $false ($out -match 'adb found|adb \(Google|Connecting to|Give the TV')
    # -AllowUnofficialApk goes on past the check (to adb, which can't reach 127.0.0.1:9)
    $out = & powershell -NoProfile -ExecutionPolicy Bypass -File "$t\setup.ps1" -SkipBackup -Yes -AllowUnofficialApk -Device 127.0.0.1:9 2>&1 | Out-String
    Eq 'setup: -AllowUnofficialApk warns' $true ($out -match 'Installing it anyway \(-AllowUnofficialApk\)')
    Eq 'setup: -AllowUnofficialApk goes on' $true ($out -match 'adb found|adb \(Google|Connecting to|Give the TV')
} finally { Remove-Item -Recurse -Force $t }

# Which TV a backup belongs to
$fp = 'brand/model/dev:14/AB1/1:user/release-keys'
$tvA = [pscustomobject]@{ serial = 'SER123'; model = 'Smart TV'; fingerprint = $fp; android_id = 'aaaa1111' }
Eq 'same serial and build' $true (Test-SameTv $tvA $tvA)
Eq 'other serial' $false (Test-SameTv ([pscustomobject]@{ serial = 'SER999'; model = 'Smart TV'; fingerprint = $fp; android_id = 'aaaa1111' }) $tvA)
Eq 'other build' $false (Test-SameTv ([pscustomobject]@{ serial = 'SER123'; fingerprint = 'x'; android_id = 'aaaa1111' }) $tvA)
Eq 'other build, any build allowed' $true (Test-SameTv ([pscustomobject]@{ serial = 'SER123'; fingerprint = 'x' }) $tvA -AnyBuild)
$noSer = [pscustomobject]@{ serial = ''; model = 'Smart TV'; fingerprint = $fp; android_id = 'aaaa1111' }
Eq 'no serial: same device ID' $true (Test-SameTv $noSer $noSer)
Eq 'no serial: model alone never' $false (Test-SameTv ([pscustomobject]@{ serial = ''; model = 'Smart TV'; fingerprint = $fp }) $noSer)
Eq 'no serial: other device ID' $false (Test-SameTv ([pscustomobject]@{ serial = ''; model = 'Smart TV'; fingerprint = $fp; android_id = 'bbbb2222' }) $noSer)
Eq 'no serial, no device ID' $false (Test-SameTv ([pscustomobject]@{ serial = ''; fingerprint = $fp; android_id = '' }) ([pscustomobject]@{ serial = ''; fingerprint = $fp; android_id = '' }))
Eq 'device ID "null" is none' $false (Test-SameTv ([pscustomobject]@{ fingerprint = $fp; android_id = 'null' }) ([pscustomobject]@{ fingerprint = $fp; android_id = 'null' }))
$ph = [pscustomobject]@{ serial = '0123456789ABCDEF'; fingerprint = $fp; android_id = 'aaaa1111' }
Eq 'placeholder serial: device ID decides' $false (Test-SameTv ([pscustomobject]@{ serial = '0123456789ABCDEF'; fingerprint = $fp; android_id = 'cccc' }) $ph)
Eq 'usable serial' 'SER123' (Get-UsableSerial ' SER123 ')
Eq 'unknown serial' '' (Get-UsableSerial 'unknown')
Eq 'all-zero serial' '' (Get-UsableSerial '0000000000')
Eq 'no backup device' $false (Test-SameTv $null $tvA)

# Uninstall: was each file copied?
Eq 'not on the TV' 'absent' (Test-SavedCopy 'absent' $null)
Eq 'copied, same size' 'ok' (Test-SavedCopy '120' 120)
Eq 'copied, other size' 'failed' (Test-SavedCopy '120' 64)
Eq 'on the TV, no copy' 'failed' (Test-SavedCopy '120' $null)
Eq 'TV answer unreadable' 'failed' (Test-SavedCopy 'stat: Permission denied' 120)
Eq 'no answer at all' 'failed' (Test-SavedCopy '' $null)
Eq 'empty file copied' 'ok' (Test-SavedCopy '0' 0)

# Uninstall on Android 9 and 10: notes and to-dos come through the app's ADB-only export
Eq 'export: none' 'absent' (ConvertFrom-ExportQuery 'No result found.' 'notes.json')
Eq 'export: size' '345' (ConvertFrom-ExportQuery "Row: 0 name=notes.json, size=345`r`n" 'notes.json')
Eq 'export: other name is no size' 'failed' (Test-SavedCopy (ConvertFrom-ExportQuery 'Row: 0 name=todo.json, size=345' 'notes.json') 345)
Eq 'export: error is failed' 'failed' (Test-SavedCopy (ConvertFrom-ExportQuery 'Error while accessing provider:com.home.tvlauncher.export' 'notes.json') $null)
Eq 'export: nothing back is failed' 'failed' (Test-SavedCopy (ConvertFrom-ExportQuery '' 'notes.json') $null)
Eq 'export: size and copy agree' 'ok' (Test-SavedCopy (ConvertFrom-ExportQuery 'Row: 0 name=todo.json, size=12' 'todo.json') 12)
Eq 'export used: Android 9, 1.2.3' $true (Test-UsesExport 28 '    versionCode=29 minSdk=28 targetSdk=34')
Eq 'export used: Android 10, later version' $true (Test-UsesExport 29 'versionCode=31 minSdk=28')
Eq 'export not used: Android 9, older app' $false (Test-UsesExport 28 'versionCode=28 minSdk=28')
Eq 'export not used: Android 11' $false (Test-UsesExport 30 'versionCode=29')
Eq 'export used: Android version unknown' $true (Test-UsesExport 0 'versionCode=29')
Eq 'export used: app version unknown' $true (Test-UsesExport 28 '')
Eq 'export not used: Android 14, app version unknown' $false (Test-UsesExport 34 '')

# Paths too long for Windows (a kit in a deep folder)
Eq 'path: short is fine' 0 @(Get-TooLong @('C:\M-o-nAr-c-h\backups\Box-1\sdcard\a.txt')).Count
Eq 'path: 259 characters is fine' 0 @(Get-TooLong @('C:\' + ('a' * 200) + '\' + ('b' * 55))).Count
Eq 'path: 260 characters is too long' 1 @(Get-TooLong @('C:\' + ('a' * 200) + '\' + ('b' * 56))).Count
Eq 'path: folder of 248 is too long' 1 @(Get-TooLong @('C:\' + ('a' * 245) + '\b.txt')).Count
Eq 'path: folder of 247 is fine' 0 @(Get-TooLong @('C:\' + ('a' * 244) + '\b.txt')).Count
Eq 'path: only the long ones' 1 @(Get-TooLong @('C:\a\b.txt', ('C:\' + ('a' * 300)), 'C:\c.txt')).Count

# The backup re-check setup runs (same as backup.ps1 -VerifyOnly)
$bk = Join-Path ([IO.Path]::GetTempPath()) ("kit-backup-test-" + [guid]::NewGuid().ToString('N'))
try {
    $files = 'settings/system.txt', 'settings/secure.txt', 'settings/global.txt', 'info/getprop.txt', 'info/packages-all.txt', 'info/dumpsys-package.txt', 'sdcard/Movies/a.txt'
    $saved = foreach ($f in $files) {
        $p = Join-Path $bk ($f -replace '/', '\'); New-Item -ItemType Directory -Force (Split-Path $p) | Out-Null
        [IO.File]::WriteAllText($p, "content of $f, long enough")
        [pscustomobject]@{ path = $f; size = (Get-Item $p).Length; sha256 = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower() }
    }
    $m = [pscustomobject]@{ expected = @($saved | Select-Object path, size); saved = @($saved); not_copied = @(); apps = @([pscustomobject]@{ package = 'a.b'; apk_count = 1 }) }
    [IO.File]::WriteAllText("$bk\manifest.json", ($m | ConvertTo-Json -Depth 5))
    Eq 'backup intact' $true (Test-Backup $bk 6>$null)
    # a kit in a deep folder: one clear message, not a 'gone' line per file
    $deep = 'sdcard/Android/data/' + ('d' * 240) + '/cache.bin'
    $m2 = [pscustomobject]@{ expected = @($m.expected) + [pscustomobject]@{ path = $deep; size = 3 }
        saved = @($m.saved) + [pscustomobject]@{ path = $deep; size = 3; sha256 = 'x' }; not_copied = @(); apps = $m.apps }
    [IO.File]::WriteAllText("$bk\manifest.json", ($m2 | ConvertTo-Json -Depth 5))
    $said = (Test-Backup $bk 6>&1 | Out-String)
    Eq 'too deep: check fails' $true ($said -match 'False\s*$')
    Eq 'too deep: says so' $true ($said -match 'too deep for Windows')
    Eq 'too deep: no gone lines' $false ($said -match 'file gone')
    Eq 'too deep: flagged for setup' $true $script:BackupTooDeep
    [IO.File]::WriteAllText("$bk\manifest.json", ($m | ConvertTo-Json -Depth 5))
    Eq 'backup intact again' $true (Test-Backup $bk 6>$null)
    Eq 'intact: not flagged too deep' $false $script:BackupTooDeep
    $movie = "$bk\sdcard\Movies\a.txt"
    [IO.File]::WriteAllText($movie, "content of sdcard/Movies/a.txt, long enougX")
    Eq 'one byte changed' $false (Test-Backup $bk 6>$null)
    Remove-Item $movie
    Eq 'file deleted' $false (Test-Backup $bk 6>$null)
    Remove-Item "$bk\manifest.json"
    Eq 'manifest deleted' $false (Test-Backup $bk 6>$null)
} finally { Remove-Item -Recurse -Force $bk -ErrorAction SilentlyContinue }

# A not-copied path excuses only the exact same path (Android paths are case-sensitive)
$bk = Join-Path ([IO.Path]::GetTempPath()) ("kit-case-test-" + [guid]::NewGuid().ToString('N'))
try {
    $files = 'settings/system.txt', 'settings/secure.txt', 'settings/global.txt', 'info/getprop.txt', 'info/packages-all.txt', 'info/dumpsys-package.txt'
    $saved = foreach ($f in $files) {
        $p = Join-Path $bk ($f -replace '/', '\'); New-Item -ItemType Directory -Force (Split-Path $p) | Out-Null
        [IO.File]::WriteAllText($p, "content of $f, long enough")
        [pscustomobject]@{ path = $f; size = (Get-Item $p).Length; sha256 = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower() }
    }
    $exp = @($saved | Select-Object path, size) + [pscustomobject]@{ path = 'sdcard/Movies/a.txt'; size = 5 }
    $m = [pscustomobject]@{ expected = $exp; saved = @($saved); apps = @([pscustomobject]@{ package = 'a.b'; apk_count = 1 })
        not_copied = @([pscustomobject]@{ path = 'sdcard/movies/a.txt'; reason_code = 'permission_denied' }) }
    [IO.File]::WriteAllText("$bk\manifest.json", ($m | ConvertTo-Json -Depth 5))
    Eq 'not-copied in other case does not excuse' $false (Test-Backup $bk 6>$null)
    $m.not_copied[0].path = 'sdcard/Movies/a.txt'
    [IO.File]::WriteAllText("$bk\manifest.json", ($m | ConvertTo-Json -Depth 5))
    Eq 'not-copied same path excuses' $true (Test-Backup $bk 6>$null)
} finally { Remove-Item -Recurse -Force $bk -ErrorAction SilentlyContinue }

# More cases of which TV a backup belongs to
$withSer = [pscustomobject]@{ serial = 'SER123'; fingerprint = $fp; android_id = 'aaaa1111' }
Eq 'TV has serial, backup has none' $false (Test-SameTv ([pscustomobject]@{ serial = ''; fingerprint = $fp; android_id = 'aaaa1111' }) $withSer)
$ones = [pscustomobject]@{ serial = '11111111'; fingerprint = $fp; android_id = 'aaaa1111' }
Eq 'same-character serial, same device ID' $true (Test-SameTv $ones $ones)
Eq 'same-character serial, backup without serial, same device ID' $true (Test-SameTv ([pscustomobject]@{ serial = ''; fingerprint = $fp; android_id = 'aaaa1111' }) $ones)

# Reading a TV setting: an empty answer means the read failed
# Wallpaper copies checked by size
$want = @{ 'a.jpg' = 100; 'b c.jpg' = 200; 'd.png' = 5 }
Eq 'copies: all there' 0 @(Compare-CopiedSizes $want @('100 /sdcard/w/a.jpg', '200 /sdcard/w/b c.jpg', '5 /sdcard/w/d.png')).Count
Eq 'copies: short one named' 'b c.jpg' ((Compare-CopiedSizes $want @('100 /sdcard/w/a.jpg', '199 /sdcard/w/b c.jpg', '5 /sdcard/w/d.png')) -join ',')
Eq 'copies: missing one named' 'd.png' ((Compare-CopiedSizes $want @('100 /sdcard/w/a.jpg', '200 /sdcard/w/b c.jpg')) -join ',')
Eq 'copies: no answer, all named' 3 @(Compare-CopiedSizes $want @()).Count
Eq 'copies: error text is no size' 'a.jpg' ((Compare-CopiedSizes @{ 'a.jpg' = 100 } @('stat: /sdcard/w/a.jpg: No such file')) -join ',')
Eq 'copies: extra file on the TV is fine' 0 @(Compare-CopiedSizes @{ 'a.jpg' = 100 } @('100 /sdcard/w/a.jpg', '7 /sdcard/w/old.jpg')).Count

# Setup reads the settings file before it installs anything
$setupText = Get-Content -Raw "$PSScriptRoot\..\kit\setup.ps1"
$readAt = $setupText.IndexOf('ConvertFrom-Json'); $installAt = $setupText.IndexOf('install -r')
Eq 'setup: settings read before the install' $true ($readAt -gt 0 -and $installAt -gt 0 -and $readAt -lt $installAt)
Eq 'setup: settings not saved before the install' $true ($setupText.IndexOf('push $tmp') -gt $installAt)
# nothing that changes the TV comes before the install
$firstChange = [regex]::Match($setupText, 'settings put|settings delete|pm grant|appops set|Invoke-Box push|mkdir -p|install -r')
Eq 'setup: the install is the first change to the TV' 'install -r' $firstChange.Value

function Invoke-Box { $script:lastBox = @($args); $script:fakeAnswer }
$script:fakeAnswer = ''
Eq 'setting: empty answer is a failure' $null (Get-TvSetting secure enabled_accessibility_services)
$script:fakeAnswer = "  `r`n"
Eq 'setting: blank answer is a failure' $null (Get-TvSetting secure enabled_accessibility_services)
$script:fakeAnswer = 'null'
Eq 'setting: unset reads as null' 'null' (Get-TvSetting secure enabled_accessibility_services)
$script:fakeAnswer = " a/.B:c/.D`r`n"
Eq 'setting: value trimmed' 'a/.B:c/.D' (Get-TvSetting secure enabled_accessibility_services)
Eq 'setting: names quoted for the TV shell' "shell|settings get 'secure' 'enabled_accessibility_services'" ($script:lastBox -join '|')

# Finding this TV's backup among the folders in .\backups
$realRoot = $script:BackupRoot; $realLegacy = $script:LegacyBackupRoot
$fr = Join-Path ([IO.Path]::GetTempPath()) ("kit-find-test-" + [guid]::NewGuid().ToString('N'))
function New-FakeBackup($name, $device, [bool]$verified, [bool]$manifest, $finished) {
    $d = Join-Path $fr $name; New-Item -ItemType Directory -Force $d | Out-Null
    $r = [pscustomobject]@{ device = $device; finished = $finished; verified = $verified }
    [IO.File]::WriteAllText("$d\backup-report.json", ($r | ConvertTo-Json -Depth 5))
    if ($manifest) { [IO.File]::WriteAllText("$d\manifest.json", '{}') }
}
try {
    $script:BackupRoot = $fr; $script:LegacyBackupRoot = Join-Path $fr 'no-such-folder'
    $tv = [pscustomobject]@{ serial = ''; model = 'Box'; fingerprint = $fp; android_id = 'aid1' }
    $usable = [pscustomobject]@{ serial = 'SER123'; model = 'Box'; fingerprint = $fp; android_id = 'aid1' }
    New-FakeBackup 'old' ([pscustomobject]@{ serial = ''; model = 'Box'; fingerprint = $fp }) $true $true '2026-01-01T10:00:00'
    Eq 'find: old report, no serial: no match' $null (Find-VerifiedBackup $tv)
    Eq 'find: old report, any build: no match' 0 @(Find-TvBackups $tv).Count
    Eq 'old backups noticed' $true (Test-OldUnmatchableBackups $tv)
    Eq 'old backups: no matter with a usable serial' $false (Test-OldUnmatchableBackups $usable)
    New-FakeBackup 'unverified' $tv $false $true '2026-01-02T10:00:00'
    Eq 'find: verified=false is no match' $null (Find-VerifiedBackup $tv)
    New-FakeBackup 'nomanifest' $tv $true $false '2026-01-03T10:00:00'
    Eq 'find: missing manifest is no match' $null (Find-VerifiedBackup $tv)
    Eq 'find any build: both of this TV listed' 2 @(Find-TvBackups $tv).Count
    New-FakeBackup 'good' $tv $true $true '2026-01-01T09:00:00'
    $hit = Find-VerifiedBackup $tv
    Eq 'find: same device ID matches' 'good' $(if ($hit) { Split-Path $hit.folder -Leaf })
    Eq 'find: other device ID no match' $null (Find-VerifiedBackup ([pscustomobject]@{ serial = ''; model = 'Box'; fingerprint = $fp; android_id = 'aid2' }))
    # 1.2.8: a backup keeps fingerprints, not the numbers, and still matches its TV
    New-FakeBackup 'light' (Get-BackupDevice $usable) $true $true '2026-01-05T10:00:00'
    $rep = Get-Content -Raw (Join-Path $fr 'light\backup-report.json')
    Eq 'light: the serial number is not in the report' $false ($rep.Contains('SER123'))
    Eq 'light: the Android ID is not in the report' $false ($rep.Contains('aid1'))
    $hit = Find-VerifiedBackup $usable
    Eq 'light: a fingerprinted backup matches its TV' 'light' $(if ($hit) { Split-Path $hit.folder -Leaf })
    Eq 'light: another serial does not match' $null (Find-VerifiedBackup ([pscustomobject]@{ serial = 'SER999'; model = 'Box'; fingerprint = $fp; android_id = 'aid9' }))
    # older kits' backups in the kit's own folder still count
    $script:LegacyBackupRoot = Join-Path $fr 'legacy'
    $saveFr = $fr; $fr = $script:LegacyBackupRoot
    New-FakeBackup 'kitfolder' $usable $true $true '2026-01-06T10:00:00'
    $fr = $saveFr
    $hit = Find-VerifiedBackup $usable
    Eq 'legacy: a backup in the kit folder still counts' 'kitfolder' $(if ($hit) { Split-Path $hit.folder -Leaf })
} finally { $script:BackupRoot = $realRoot; $script:LegacyBackupRoot = $realLegacy; Remove-Item -Recurse -Force $fr -ErrorAction SilentlyContinue }

# 1.2.8: fingerprints and the light backup
Eq 'id key: nothing is empty' '' (Get-IdKey '')
Eq 'id key: null is empty' '' (Get-IdKey 'null')
Eq 'id key: one-way and stable' (Get-IdKey 'SER123') (Get-IdKey ' SER123 ')
Eq 'id key: has no number in it' $false ((Get-IdKey 'SER123').Contains('SER123'))
Eq 'id match: fingerprint' $true (Test-IdMatch (Get-IdKey 'SER123') 'SER123')
Eq 'id match: other number' $false (Test-IdMatch (Get-IdKey 'SER123') 'SER124')
Eq 'id match: old plain record' $true (Test-IdMatch 'SER123' 'SER123')
Eq 'id match: empty never' $false (Test-IdMatch '' '')
$lines = @('[ro.serialno]: [ABC]', '[ro.boot.serialno]: [ABC]', '[ro.product.model]: [Box]', '[ro.vendor.serial_number]: [ABC]', 'android_id=123', 'adb_enabled=1')
Eq 'scrub: serials and Android ID gone' '[ro.product.model]: [Box]|adb_enabled=1' ((Remove-IdLines $lines) -join '|')
$lines2 = @('[persist.sys.wifimac]: [aa:bb]', '[ro.boot.btmacaddr]: [cc:dd]', '[ro.boot.wifimacaddr]: [ee]', '[ro.boot.mac_addr]: [ff]', 'bluetooth_address=11:22', 'bluetooth_name=Living room', '[ro.product.brand]: [TCL]', 'wifi_on=1')
Eq 'scrub: MAC and Bluetooth addresses gone' '[ro.product.brand]: [TCL]|wifi_on=1' ((Remove-IdLines $lines2) -join '|')
# restore's default backup: the newest one from before M-o-nAr-c-h was on the TV
$rb = @([pscustomobject]@{ n = 'new'; a11y = 'com.home.tvlauncher/com.home.tvlauncher.HomeRedirectService' }, [pscustomobject]@{ n = 'mid'; a11y = $null }, [pscustomobject]@{ n = 'old'; a11y = 'com.other/x' }, [pscustomobject]@{ n = 'oldest'; a11y = '' })
Eq 'restore pick: newest without M-o-nAr-c-h' 'old|True' ((Select-RestoreBackup $rb 'com.home.tvlauncher') | ForEach-Object { "$($_.backup.n)|$($_.before)" })
Eq 'restore pick: empty list means before' 'oldest|True' ((Select-RestoreBackup @($rb[0], $rb[3]) 'com.home.tvlauncher') | ForEach-Object { "$($_.backup.n)|$($_.before)" })
Eq 'restore pick: all after, newest with a warning' 'new|False' ((Select-RestoreBackup @($rb[0], $rb[1]) 'com.home.tvlauncher') | ForEach-Object { "$($_.backup.n)|$($_.before)" })
Eq 'restore pick: none' $true ($null -eq (Select-RestoreBackup @() 'com.home.tvlauncher'))
Eq 'helper kept off: restore sets it, setup and uninstall clear it' '1|1|1' (@((Select-String -Path "$PSScriptRoot\..\kit\restore.ps1" -Pattern 'put global monarch_helper_kept_off 1' -SimpleMatch).Count, (Select-String -Path "$PSScriptRoot\..\kit\setup.ps1" -Pattern 'delete global monarch_helper_kept_off' -SimpleMatch).Count, (Select-String -Path "$PSScriptRoot\..\kit\uninstall.ps1" -Pattern 'delete global monarch_helper_kept_off' -SimpleMatch).Count) -join '|')
Eq 'helper kept off: same name in the app' 1 ((Select-String -Path "$PSScriptRoot\..\src\com\home\tvlauncher\Lock.java" -Pattern '"monarch_helper_kept_off"' -SimpleMatch).Count)
Eq 'backup: default is light, -Full keeps the old backup' 1 ([regex]::Matches((Get-Content -Raw "$PSScriptRoot\..\kit\backup.ps1"), "\`$mode = if \(\`$Full\) \{ 'full' \} else \{ 'light' \}").Count)
# a light backup (no app install files, nothing from the TV's storage) passes the check; the same without
# the light mark does not
$lb = Join-Path ([IO.Path]::GetTempPath()) ("kit-light-" + [guid]::NewGuid().ToString('N'))
try {
    $saved = @()
    foreach ($f in 'settings/system.txt', 'settings/secure.txt', 'settings/global.txt', 'info/getprop.txt', 'info/packages-all.txt', 'info/dumpsys-package.txt') {
        $p = Get-LocalPath $lb $f; New-Item -ItemType Directory -Force (Split-Path $p) | Out-Null
        [IO.File]::WriteAllText($p, "some content for $f")
        $saved += [pscustomobject]@{ path = $f; size = (Get-Item $p).Length; sha256 = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower() }
    }
    $mf = [pscustomobject]@{ mode = 'light'; expected = @(); saved = $saved; not_copied = @(); apps = @() }
    [IO.File]::WriteAllText("$lb\manifest.json", ($mf | ConvertTo-Json -Depth 5))
    Eq 'light backup: passes the check' $true (Test-Backup $lb 6>$null)
    $mf.mode = 'full'
    [IO.File]::WriteAllText("$lb\manifest.json", ($mf | ConvertTo-Json -Depth 5))
    Eq 'full backup without apps: fails the check' $false (Test-Backup $lb 6>$null)
} finally { Remove-Item -Recurse -Force $lb -ErrorAction SilentlyContinue }
Eq 'backup: saved outside the kit folder' $true ($script:BackupRoot.StartsWith([Environment]::GetFolderPath('MyDocuments')))

# Wireless debugging is kept on for 7 days after setup (1.2.8)
Eq 'wifi adb: 7 days after setup' 604801000 (Get-KeepWifiUntil 1000)
Eq 'wifi adb: the app uses the same 7 days' 1 ([regex]::Matches((Get-Content -Raw "$PSScriptRoot\..\src\com\home\tvlauncher\Lock.java"), 'KEEP_WIFI_ADB_MS = 7L \* 24 \* 60 \* 60 \* 1000;').Count)
# restore.ps1: key settings back from a backup (1.2.8)
$sl = Read-SettingsList @('a=1', "b=x=y`r", 'junk', '=nothing', 'c=')
Eq 'settings list: values with =' 'x=y' $sl['b']
Eq 'settings list: empty value' '' $sl['c']
Eq 'settings list: junk skipped' 3 $sl.Count
$keys = @(@('secure', 'one'), @('secure', 'two'), @('global', 'three'), @('global', 'four'), @('secure', 'five'))
$bk = @{ 'secure/one' = 'A'; 'secure/two' = 'B' }
$nw = @{ 'secure/one' = 'A'; 'secure/two' = 'C'; 'global/three' = 'null'; 'global/four' = '1' }
$plan = @(Get-RestorePlan $keys $bk $nw)
Eq 'restore plan: same value left' 'same' $plan[0].action
Eq 'restore plan: other value put back' 'put' $plan[1].action
Eq 'restore plan: put back to the backup value' 'B' $plan[1].want
Eq 'restore plan: not set in either' 'same' $plan[2].action
Eq 'restore plan: set now, not in the backup: deleted' 'delete' $plan[3].action
Eq 'restore plan: unreadable now: unknown' 'unknown' $plan[4].action
Eq 'restore: covers the helper, screensaver and debugging request' 'enabled_accessibility_services,accessibility_enabled,screensaver_components,monarch_keep_wireless_debugging,monarch_keep_wireless_debugging_until' (($script:RestoreKeys | ForEach-Object { $_[1] }) -join ',')

# Setup's one question about location and TV listings (1.2.8)
Eq 'yes/no: Enter takes the default' $true (Resolve-YesNo '' $true)
Eq 'yes/no: n' $false (Resolve-YesNo ' N ' $true)
Eq 'yes/no: yes' $true (Resolve-YesNo 'yes' $false)
Eq 'yes/no: unclear asks again' $null (Resolve-YesNo 'maybe' $true)
Eq 'extras: -NoExtraPermissions skips' 'skip' (Get-ExtraPermissionChoice $false $true $false { 'y' })
Eq 'extras: -Yes grants without asking' 'grant' (Get-ExtraPermissionChoice $true $false $true { throw 'asked' })
Eq 'extras: nobody to ask and no switch stops' 'stop' (Get-ExtraPermissionChoice $false $false $true { 'y' })
Eq 'extras: Enter leaves it off (1.3.3)' 'skip' (Get-ExtraPermissionChoice $false $false $false { '' })
Eq 'extras: yes grants' 'grant' (Get-ExtraPermissionChoice $false $false $false { 'y' })
Eq 'extras: three unclear answers leave it off (1.3.3)' 'skip' (Get-ExtraPermissionChoice $false $false $false { 'what' })
Eq 'extras: no skips' 'skip' (Get-ExtraPermissionChoice $false $false $false { 'n' })
$script:asks = @('what', 'no')
Eq 'extras: an unclear answer is asked again' 'skip' (Get-ExtraPermissionChoice $false $false $false { $a = $script:asks[0]; $script:asks = @($script:asks | Select-Object -Skip 1); $a })
$setupText = Get-Content -Raw "$PSScriptRoot\..\kit\setup.ps1"
Eq 'extras: location granted only with its own yes' 1 ([regex]::Matches($setupText, "if \(\`$extraLoc -eq 'grant'\) \{ Invoke-Box shell `"pm grant \`$qpkg android.permission.ACCESS_COARSE_LOCATION`"").Count)
Eq 'extras: TV listings granted only with its own yes' 1 ([regex]::Matches($setupText, "if \(\`$extraTv -eq 'grant'\) \{ Invoke-Box shell `"pm grant \`$qpkg android.permission.READ_TV_LISTINGS`"").Count)
Eq 'extras: no other grant of them' 2 ([regex]::Matches($setupText, 'pm grant \$qpkg android\.permission\.(ACCESS_COARSE_LOCATION|READ_TV_LISTINGS)').Count)
Eq 'extras: asked one at a time, [y/N]' 2 ([regex]::Matches($setupText, '\? \[y/N\]"').Count)
Eq 'extras note: allowed' 'ok|Location allowed' (Get-ExtraPermissionNote 'Location' 'grant' $true)
Eq 'extras note: allowing failed' "warn|Couldn't allow Location" (Get-ExtraPermissionNote 'Location' 'grant' $false)
Eq 'extras note: no, but allowed before, is said' 'warn|Location was already allowed before and is left on (switch it off in the TV''s app settings if you want)' (Get-ExtraPermissionNote 'Location' 'skip' $true)
Eq 'extras note: no' 'ok|Location left off' (Get-ExtraPermissionNote 'Location' 'skip' $false)

# restore.ps1 trusts no backup blindly (1.3.3)
Eq 'restore: complete secure list' $true (Test-SettingsComplete 'secure' @('screensaver_components=x', 'user_setup_complete=1', 'zen_duration=0'))
Eq 'restore: secure list cut short' $false (Test-SettingsComplete 'secure' @('screensaver_components=x'))
Eq 'restore: complete global list' $true (Test-SettingsComplete 'global' @('device_provisioned=1', 'monarch_keep_wireless_debugging=1', 'zen_mode=0'))
Eq 'restore: global list cut short' $false (Test-SettingsComplete 'global' @())
# Android lists names in order: a global list cut off between d and m still has device_provisioned (review 1.3.3)
Eq 'restore: global list cut before monarch_*' $false (Test-SettingsComplete 'global' @('adb_enabled=1', 'device_provisioned=1'))
Eq 'restore: global list ending at monarch_* itself' $false (Test-SettingsComplete 'global' @('device_provisioned=1', 'monarch_keep_wireless_debugging_until=5'))
Eq 'restore: global list without monarch_* but with later names' $true (Test-SettingsComplete 'global' @('device_provisioned=1', 'wifi_on=1'))
$restoreText = Get-Content -Raw "$PSScriptRoot\..\kit\restore.ps1"
Eq 'restore: re-checks the backup''s hashes before anything' 1 ([regex]::Matches($restoreText, "if \(-not \(Test-Backup \`$folder\)\) \{ Write-Fail [^\n]*; exit 1 \}").Count)
Eq 'restore: the check comes before the plan' $true ($restoreText.IndexOf('Test-Backup $folder') -gt 0 -and $restoreText.IndexOf('Test-Backup $folder') -lt $restoreText.IndexOf('Get-RestorePlan'))
Eq 'restore: same TV, or -OtherTv on purpose' 1 ([regex]::Matches($restoreText, "if \(-not \(Test-SameTv \`$report\.device \`$id -AnyBuild\)\) \{\s+if \(-not \`$OtherTv\) \{[^}]*exit 1").Count)
Eq 'restore: a cut-short settings file stops it' 1 ([regex]::Matches($restoreText, "if \(-not \(Test-SettingsComplete \`$ns \`$lines\)\) \{[^}]*exit 1 \}").Count)
Eq 'restore: the helper-off marker is read back' 1 ([regex]::Matches($restoreText, "\`$kept = Get-TvSetting global monarch_helper_kept_off\s+if \(\`$kept -ceq '1'\)").Count)

# backup.ps1 saves notes and to-dos that Android 9 and 10 keep privately (1.3.3)
$backupText = Get-Content -Raw "$PSScriptRoot\..\kit\backup.ps1"
Eq 'backup: reads them through the export' 1 ([regex]::Matches($backupText, "Save-ExportFile 'com\.home\.tvlauncher' \`$f \`$local").Count)
Eq 'backup: only where the export is used' 1 ([regex]::Matches($backupText, "Test-UsesExport \`$id\.sdk \`$appVer").Count)
Eq 'backup: a failed export is not excused' $false ('export_failed' -in $excused)
Eq 'backup: an exported file is checked like the others' 1 ([regex]::Matches($backupText, "\[void\]\`$expected\.Add\(\[pscustomobject\]@\{ path = \`$path; size = \[long\]\`$tv; kind = 'export' \}\)").Count)
Eq 'uninstall: the same export code' 1 ([regex]::Matches((Get-Content -Raw "$PSScriptRoot\..\kit\uninstall.ps1"), 'Save-ExportFile \$pkg \$f \$local').Count)
$cs = @(Get-ContentSummary @('sdcard/Android/data/com.home.tvlauncher/files/config.json', 'app-private/notes.json', 'sdcard/Android/data/com.home.tvlauncher/files/wallpapers/a.jpg') @([pscustomobject]@{ path = 'app-private/todo.json'; reason_code = 'export_failed' }))
Eq 'content: settings in shared storage' 'settings=shared storage' "$($cs[0].content)=$($cs[0].where)"
Eq 'content: notes from the export' 'notes=app export' "$($cs[1].content)=$($cs[1].where)"
Eq 'content: to-dos not saved, with the reason' 'to-dos=not saved: export_failed' "$($cs[2].content)=$($cs[2].where)"
Eq 'content: wallpapers counted' 'wallpapers=shared storage (1)' "$($cs[3].content)=$($cs[3].where)"
$cs = @(Get-ContentSummary @() @())
Eq 'content: nothing there' 'not on the TV,not on the TV,not on the TV,not on the TV' (($cs | ForEach-Object { $_.where }) -join ',')

# One version: version.properties (read by build.ps1) and the kit's backup record agree. The docs' example APK
# names carry no version (X.Y.Z), so a guide never names a build that isn't released yet
$root = Split-Path $PSScriptRoot
$vname = ((Get-Content "$root\version.properties") -match '^name=' -replace '^name=', '').Trim()
Eq 'version: backup.ps1 records the same kit version' "kit_version = '$vname'" ([regex]::Match((Get-Content -Raw "$root\kit\backup.ps1"), "kit_version = '[^']*'").Value)
foreach ($doc in 'README.md', 'kit\README.md', 'kit\PHONE-SETUP.md') {
    $names = @([regex]::Matches((Get-Content -Raw -Encoding UTF8 "$root\$doc"), 'M-o-nAr-c-h-(\d+(\.\d+)+)\.apk') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
    Eq "version: no versioned example APK names in $doc" '' ($names -join ',')
    Eq "version: the version-free example name in $doc" $true ((Get-Content -Raw -Encoding UTF8 "$root\$doc").Contains('M-o-nAr-c-h-X.Y.Z.apk'))
}

# 1.3.4 (review): JSON read as UTF-8, restore keeps the helper off with nothing to change, -City has no end
$town = 'Krak' + [char]0x00F3 + 'w'
$tf = Join-Path $env:TEMP ("kit-utf8-{0}.json" -f [guid]::NewGuid())
[IO.File]::WriteAllText($tf, "{`"city`":`"$town`"}", (New-Object Text.UTF8Encoding $false))
Eq 'utf8: a BOM-less UTF-8 file reads right with -Encoding UTF8' $town ((Get-Content $tf -Raw -Encoding UTF8 | ConvertFrom-Json).city)
Eq 'utf8: without it Windows PowerShell garbles it (why the fix is needed)' $false ($town -ceq (Get-Content $tf -Raw | ConvertFrom-Json).city)
Remove-Item $tf -ErrorAction SilentlyContinue
$jsonReads = @(Get-ChildItem "$root\kit\*.ps1" | Select-String -Pattern 'Get-Content .*-Raw' | Where-Object { $_.Line -notmatch '-Encoding UTF8' } | ForEach-Object { "$($_.Filename):$($_.LineNumber)" })
Eq 'utf8: every whole-file read in the kit says UTF-8' '' ($jsonReads -join ', ')
$restoreSrc = Get-Content -Raw "$root\kit\restore.ps1"
Eq 'restore: nothing to change still keeps the helper off' 1 ([regex]::Matches($restoreSrc, "if \(-not \`$todo -and -not \`$WhatIf\) \{\s+\`$ok = Set-HelperKeptOff\s+Write-Host [^\n]*Nothing to change[^\n]*\s+if \(\`$ok\) \{ exit 0 \} else \{ exit 1 \}").Count)
Eq 'restore: -WhatIf changes nothing, the helper mark included' $true ($restoreSrc.IndexOf('if (-not $todo -and -not $WhatIf)') -lt $restoreSrc.IndexOf('if ($WhatIf) {'))
Eq 'restore: nobody to answer and no -Yes: the mark is not written' 1 ([regex]::Matches($restoreSrc, "if \(-not \`$todo -and -not \`$WhatIf -and -not \`$Yes -and \(Test-NonInteractive\) -and \(Test-HelperOffNow\)\) \{[^}]*Nothing was changed[^}]*exit 0\s*\}").Count)
Eq 'restore: that check comes before the mark' $true ($restoreSrc.IndexOf('-and -not $Yes -and (Test-NonInteractive)') -lt $restoreSrc.IndexOf('    $ok = Set-HelperKeptOff'))
Eq 'restore: after changes the helper is kept off too' 1 ([regex]::Matches($restoreSrc, 'if \(-not \(Set-HelperKeptOff\)\) \{ \$bad\+\+ \}').Count)
$setupSrc = Get-Content -Raw "$root\kit\setup.ps1"
Eq 'setup: -City drops the end date of a town set for a while' 1 ([regex]::Matches($setupSrc, "ContainsKey\('City'\)\) \{\s+\`$cfg \| Add-Member -Force NoteProperty city \`$City\s+#[^\n]*\s+if \(\`$cfg\.PSObject\.Properties\['city_until'\]\) \{ \`$cfg\.PSObject\.Properties\.Remove\('city_until'\) \}").Count)
$c = '{"city":"Oslo","city_until":"2026-01-01"}' | ConvertFrom-Json
if ($c.PSObject.Properties['city_until']) { $c.PSObject.Properties.Remove('city_until') }
Eq 'setup: removing city_until leaves the rest' '{"city":"Oslo"}' ($c | ConvertTo-Json -Compress)

Write-Host "$script:run kit checks, $script:failed failed"
if ($script:failed) { exit 1 } else { Write-Host 'KIT TESTS PASSED'; exit 0 }
