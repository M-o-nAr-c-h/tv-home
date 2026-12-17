# M-o-nAr-c-h, step 2: back up the TV, then verify the backup. Changes nothing on the TV.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\backup.ps1 -Device 192.168.1.50:5555
#   powershell -ExecutionPolicy Bypass -File .\backup.ps1 -Device 192.168.1.50:5555 -Full -Zip
#   powershell -ExecutionPolicy Bypass -File .\backup.ps1 -VerifyOnly -BackupDir "<folder>"
#
# Saves to Documents\M-o-nAr-c-h backups\<model>-<yyyyMMdd-HHmmss>\ :
#   info\, settings\       system properties, app lists, all settings (serial number and Android ID left out)
#   sdcard\Android\data\com.home.tvlauncher\   M-o-nAr-c-h's own files (settings, notes, wallpapers), if installed
#   manifest.json          every file the TV had and every file saved, with sizes and SHA-256
#   backup-report.json     summary; "verified": true only if the check below passed
#   README.md              what is and isn't in it, and how to restore
# With -Full (the backup of older kits), also:
#   apks\<package>\        install files of every installed or updated app
#   sdcard\                the TV's whole shared storage, and a screenshot
#
# The backups folder is yours: never share it.
#
# Verification (also run on its own with -VerifyOnly) fails if: the manifest is missing or empty;
# any file the TV had is missing, empty or a different size in the backup - except files Android
# refused to hand over, names Windows can't store, or names that differ only in upper/lower case
# (all three listed with the reason); any saved file's SHA-256 no longer matches; any info or
# settings file is empty; any app has no install file. With -Zip the zip is checked against the
# backup too. setup.ps1 refuses to install until a verified backup of the TV exists.
# Exit code: 0 = backup verified, 1 = failed.
param(
    [string]$Device,
    [string]$PairAddress,
    [string]$PairCode,
    [switch]$Zip,
    [switch]$Full,
    [switch]$VerifyOnly,
    [string]$BackupDir,
    [switch]$InstallAdb
)
. "$PSScriptRoot\common.ps1"
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem

$badName = '[<>:"\\|?*]'

function Test-Zip($dir, $zip) {
    $m = Get-Content (Join-Path $dir 'manifest.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    $z = [IO.Compression.ZipFile]::OpenRead($zip)
    try {
        $entries = @{}; foreach ($e in $z.Entries) { if ($e.Name) { $entries[$e.FullName -replace '\\', '/'] = $e.Length } }
        $bad = @($m.saved | Where-Object { -not $entries.ContainsKey($_.path) -or $entries[$_.path] -ne $_.size })
        if ($bad.Count) { Write-Fail "Zip is incomplete: $($bad.Count) file(s) missing or wrong size (e.g. $($bad[0].path))."; return $false }
        Write-Ok ("Zip checked: all {0} files present at the right size" -f @($m.saved).Count)
        return $true
    } finally { $z.Dispose() }
}

function Set-Report($dir, [bool]$ok) {
    $rf = Join-Path $dir 'backup-report.json'
    $r = Get-Content $rf -Raw -Encoding UTF8 | ConvertFrom-Json
    $r.verified = $ok
    $r | Add-Member -Force NoteProperty verified_at (Get-Date -Format s)
    [IO.File]::WriteAllText($rf, ($r | ConvertTo-Json -Depth 6), (New-Object Text.UTF8Encoding $false))
}

# ---------- verify only ----------
if ($VerifyOnly) {
    if (-not $BackupDir -or -not (Test-Path $BackupDir)) { Write-Fail "Give -BackupDir <existing backup folder>."; exit 1 }
    $BackupDir = (Resolve-Path $BackupDir).Path
    $ok = Test-Backup $BackupDir
    if (Test-Path (Join-Path $BackupDir 'backup-report.json')) { Set-Report $BackupDir $ok }
    exit $(if ($ok) { 0 } else { 1 })
}

# ---------- backup ----------
Write-Host "`nM-o-nAr-c-h: backup (nothing on the TV is changed)"
Find-Adb -InstallAdb:$InstallAdb | Out-Null
Connect-Box $Device $PairAddress $PairCode | Out-Null
$id = Get-DeviceId
if (-not $id.model -or -not $id.fingerprint) { Write-Fail "Couldn't read the TV's model/build - is it still connected?"; exit 1 }
$started = Get-Date
$safeModel = ($id.model -replace '[^A-Za-z0-9]+', '-').Trim('-')
$mode = if ($Full) { 'full' } else { 'light' }
$dir = Join-Path $script:BackupRoot ("{0}-{1}" -f $safeModel, $started.ToString('yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force "$dir\info", "$dir\settings", "$dir\sdcard" | Out-Null
if ($Full) { New-Item -ItemType Directory -Force "$dir\apks" | Out-Null }
Write-Ok "$($id.manufacturer) $($id.model), Android $($id.android) -> $dir"
$notCopied = New-Object System.Collections.ArrayList
function Add-NotCopied($path, $code, $detail) { [void]$notCopied.Add([pscustomobject]@{ path = $path; reason_code = $code; reason = $detail }) }

# What the TV has (shared storage files with sizes; app install files with sizes)
Write-Step "1. Listing what's on the TV"
$expected = New-Object System.Collections.ArrayList
# a light backup lists only M-o-nAr-c-h's own folder (none yet before the first setup)
$where = if ($Full) { '.' } else { './Android/data/com.home.tvlauncher' }
$listing = @(Invoke-Box shell "cd /sdcard && { [ -e $where ] && find $where -type f -exec stat -c '%s|%n' {} + 2>&1; true; }; echo __END__" | ForEach-Object { "$_".TrimEnd("`r") })
if (-not ($listing -contains '__END__')) { Write-Fail "Listing the TV's storage didn't finish (connection lost?)."; exit 1 }
foreach ($line in $listing) {
    if ($line -match '^(\d+)\|\./(.+)$') { [void]$expected.Add([pscustomobject]@{ path = "sdcard/$($Matches[2])"; size = [long]$Matches[1]; kind = 'sdcard' }) }
    elseif ($line -match "find: '\./(.+)': Permission denied") { Add-NotCopied "sdcard/$($Matches[1])/" 'permission_denied' 'folder Android would not open' }
}
# names that differ only in upper/lower case can't both exist on Windows
$expected | Group-Object { $_.path.ToLowerInvariant() } | Where-Object Count -gt 1 | ForEach-Object {
    foreach ($e in $_.Group) { Add-NotCopied $e.path 'name_collision' 'another file has the same name in different upper/lower case' }
}
$apps = @()
$pkgs = Invoke-Box shell pm list packages -f | Where-Object { $_ -match '^package:/data/app/' } | ForEach-Object { ($_ -split '=')[-1].Trim() } | Sort-Object -Unique
if (-not $pkgs) { Write-Fail "Couldn't list the TV's apps (connection lost?)."; exit 1 }
foreach ($p in @(if ($Full) { $pkgs })) {
    $paths = Invoke-Box shell pm path (ConvertTo-ShellArg $p) | ForEach-Object { ($_ -replace '^package:', '').Trim() } | Where-Object { $_ }
    foreach ($ap in $paths) {
        $sz = -1
        $raw = "$(Invoke-Box shell stat -c %s (ConvertTo-ShellArg $ap))".Trim()
        if ($raw -match '^\d+$') { $sz = [long]$raw }
        [void]$expected.Add([pscustomobject]@{ path = "apks/$p/$(Split-Path $ap -Leaf)"; size = $sz; kind = 'apk'; remote = $ap })
    }
}
# a kit in a deep folder: stop before copying anything rather than lose files to Windows' path limit
$tooLong = Get-TooLong @($expected | ForEach-Object { Get-LocalPath $dir $_.path })
if ($tooLong) {
    Write-TooDeep $tooLong
    if (-not (Get-ChildItem -Recurse -File $dir)) { Remove-Item -Recurse -Force $dir }
    exit 1
}
$needBytes = ($expected | Where-Object size -gt 0 | Measure-Object size -Sum).Sum
$free = (Get-Item $dir).PSDrive.Free
Write-Ok ("{0} shared-storage files, {1} apps ({2} install files), {3:N0} MB in total" -f @($expected | Where-Object kind -eq 'sdcard').Count, $pkgs.Count, @($expected | Where-Object kind -eq 'apk').Count, ($needBytes / 1MB))
if ($free -lt $needBytes * 1.3) { Write-Fail ("Not enough free space: need about {0:N0} MB, have {1:N0} MB." -f ($needBytes * 1.3 / 1MB), ($free / 1MB)); exit 1 }

# System info + settings
Write-Step "2. System info and settings"
# a light backup keeps no serial number or Android ID (the report keeps fingerprints to match the TV)
$props = @(Invoke-Box shell getprop)
if (-not $Full) { $props = Remove-IdLines $props }
$props | Out-File -Encoding utf8 "$dir\info\getprop.txt"
Invoke-Box shell dumpsys package | Out-File -Encoding utf8 "$dir\info\dumpsys-package.txt"
Invoke-Box shell pm list packages -f -i -U --show-versioncode | Out-File -Encoding utf8 "$dir\info\packages-all.txt"
Invoke-Box shell pm list packages -3 | Out-File -Encoding utf8 "$dir\info\packages-thirdparty.txt"
Invoke-Box shell pm list packages -d | Out-File -Encoding utf8 "$dir\info\packages-disabled.txt"
Invoke-Box shell pm list packages --user 0 | Sort-Object | Out-File -Encoding utf8 "$dir\info\packages-user0.txt"
Invoke-Box shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN | Out-File -Encoding utf8 "$dir\info\home-activity.txt"
@(Invoke-Box shell wm size) + @(Invoke-Box shell wm density) | Out-File -Encoding utf8 "$dir\info\display.txt"
Invoke-Box shell df -h /data | Out-File -Encoding utf8 "$dir\info\storage.txt"
@('enabled_accessibility_services', 'accessibility_enabled', 'screensaver_components', 'location_mode') |
    ForEach-Object { "$_=" + "$(Invoke-Box shell settings get secure $_)".Trim() } | Out-File -Encoding utf8 "$dir\info\key-settings.txt"
foreach ($ns in 'system', 'secure', 'global') {
    $list = @(Invoke-Box shell settings list $ns)
    if (-not $Full) { $list = Remove-IdLines $list }
    $list | Out-File -Encoding utf8 "$dir\settings\$ns.txt"
}
Write-Ok "$((Get-ChildItem -Recurse -File "$dir\info", "$dir\settings").Count) files"

# App install files
Write-Step "3. App install files"
$apkFail = 0
foreach ($e in ($expected | Where-Object kind -eq 'apk')) {
    $dest = Get-LocalPath $dir $e.path
    New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
    if ($e.size -lt 0) { Add-NotCopied $e.path 'size_unreadable' 'could not read its size on the TV'; $apkFail++; continue }
    $out = Invoke-Box pull $e.remote $dest 2>&1
    $got = if (Test-Path -LiteralPath $dest) { (Get-Item -LiteralPath $dest).Length } else { -1 }
    if ($got -ne $e.size) {
        if ($got -ge 0) { Remove-Item -LiteralPath $dest -Force }
        Add-NotCopied $e.path 'copy_failed' ("$out" -replace '\s+', ' ')
        $apkFail++
    }
}
if ($Full) { Write-Ok "$(@($expected | Where-Object kind -eq 'apk').Count - $apkFail) install files saved$(if ($apkFail) { ", $apkFail FAILED" })" }
else { Write-Ok "Left out of a light backup (add -Full to include them)" }

# Shared storage: bulk copy first, then file by file for anything not exactly right (a bulk copy
# stops silently at the first file Android refuses, and can leave empty or partial files behind).
Write-Step "4. Shared storage"
if ($Full) { Invoke-Box pull -a /sdcard/. "$dir\sdcard" 2>&1 | Out-Null }
$skip = @{}; foreach ($n in $notCopied) { $skip[$n.path] = 1 }
$retried = 0
foreach ($e in ($expected | Where-Object kind -eq 'sdcard')) {
    if ($skip.ContainsKey($e.path)) { $d0 = Get-LocalPath $dir $e.path; if (Test-Path -LiteralPath $d0) { Remove-Item -LiteralPath $d0 -Force }; continue }
    $rel = $e.path.Substring(7)
    if ($rel -match $badName) { Add-NotCopied $e.path 'bad_name' 'file name not allowed on Windows'; continue }
    $dest = Get-LocalPath $dir $e.path
    $got = if (Test-Path -LiteralPath $dest) { (Get-Item -LiteralPath $dest).Length } else { -1 }
    if ($got -eq $e.size) { continue }
    $retried++
    New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
    if ($got -ge 0) { Remove-Item -LiteralPath $dest -Force }
    $out = Invoke-Box pull -a "/sdcard/$rel" $dest 2>&1
    $got = if (Test-Path -LiteralPath $dest) { (Get-Item -LiteralPath $dest).Length } else { -1 }
    if ($got -eq $e.size) { continue }
    if ("$out" -match 'Permission denied') {
        if ($got -ge 0) { Remove-Item -LiteralPath $dest -Force }
        Add-NotCopied $e.path 'permission_denied' 'Android refused access (protected app file)'
        continue
    }
    # Size still differs: did the app change the file while we copied? Accept only if the TV's
    # current size equals our copy; record the new size.
    $now = "$(Invoke-Box shell stat -c %s (ConvertTo-ShellArg "/sdcard/$rel"))".Trim()
    if ($got -ge 0 -and $now -match '^\d+$' -and [long]$now -eq $got) { $e.size = $got; $e | Add-Member -Force NoteProperty note 'changed on the TV during backup; copy matches its newer size'; continue }
    if ($got -ge 0) { Remove-Item -LiteralPath $dest -Force }
    Add-NotCopied $e.path 'copy_failed' ("$out" -replace '\s+', ' ')
}
$sdTotal = @($expected | Where-Object kind -eq 'sdcard').Count
$sdSkipped = @($notCopied | Where-Object { $_.path -like 'sdcard/*' -and $_.path -notlike '*/' }).Count
Write-Ok "$($sdTotal - $sdSkipped) of $sdTotal files saved ($retried copied again one by one, $sdSkipped not copied)"

# Notes and to-dos on Android 9 and 10: M-o-nAr-c-h keeps them in its private storage, which shared storage
# doesn't show. They are read through its ADB-only export (as uninstall does) and checked like every other file;
# one the TV has but that can't be read fails the backup instead of leaving it out unnoticed.
Write-Step "4b. Notes and to-dos kept privately (Android 9 and 10)"
$monarch = "$(Invoke-Box shell pm path com.home.tvlauncher 2>$null)".Trim()
$appVer = "$(Invoke-Box shell dumpsys package com.home.tvlauncher 2>&1 | Select-String versionCode | Select-Object -First 1)"
if ($monarch -like 'package:*' -and (Test-UsesExport $id.sdk $appVer)) {
    New-Item -ItemType Directory -Force "$dir\app-private" | Out-Null
    foreach ($f in 'notes.json', 'todo.json') {
        $path = "app-private/$f"; $local = Get-LocalPath $dir $path
        $tv = Save-ExportFile 'com.home.tvlauncher' $f $local
        if ($tv -ceq 'absent') { continue }
        if ($tv -match '^\d+$') { [void]$expected.Add([pscustomobject]@{ path = $path; size = [long]$tv; kind = 'export' }) }
        $got = if (Test-Path -LiteralPath $local) { (Get-Item -LiteralPath $local).Length } else { $null }
        if ((Test-SavedCopy $tv $got) -ne 'ok') {
            if (Test-Path -LiteralPath $local) { Remove-Item -LiteralPath $local -Force }
            Add-NotCopied $path 'export_failed' "M-o-nAr-c-h's export didn't hand it over in full ($tv)"
        }
    }
    if (-not (Get-ChildItem -LiteralPath "$dir\app-private" -Force)) { Remove-Item -LiteralPath "$dir\app-private" -Force }
    Write-Ok "Read through M-o-nAr-c-h's export"
} else { Write-Ok "Not needed here (Android 11 or newer keeps them in shared storage, or M-o-nAr-c-h isn't installed)" }

# Screenshot (full backups only: it can show personal things on the home screen)
if ($Full) { cmd /c "`"$($script:Adb)`" -s $($script:Device) exec-out screencap -p > `"$dir\screenshot.png`"" 2>$null }

# Manifest with hashes of everything saved
Write-Step "5. Recording hashes"
$saved = Get-ChildItem -Recurse -File $dir | Where-Object { $_.Name -notin 'manifest.json', 'backup-report.json', 'README.md' } | ForEach-Object {
    [pscustomobject]@{
        path   = $_.FullName.Substring($dir.Length + 1) -replace '\\', '/'
        size   = $_.Length
        sha256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLower()
    }
}
$appList = foreach ($p in @(if ($Full) { $pkgs })) { [pscustomobject]@{ package = $p; apk_count = @(Get-ChildItem "$dir\apks\$p" -Filter *.apk -ErrorAction SilentlyContinue).Count } }
$content = @(Get-ContentSummary @($saved | ForEach-Object { $_.path }) @($notCopied))
foreach ($c in $content) { Write-Host ("  {0,-11} {1}" -f $c.content, $c.where) }
$manifest = [pscustomobject]@{ mode = $mode; expected = @($expected | Select-Object path, size, kind, note); saved = @($saved); not_copied = @($notCopied); apps = @($appList); content = $content }
[IO.File]::WriteAllText("$dir\manifest.json", ($manifest | ConvertTo-Json -Depth 5), (New-Object Text.UTF8Encoding $false))
$report = [pscustomobject]@{
    device = (Get-BackupDevice $id); mode = $mode; started = $started.ToString('s'); finished = (Get-Date -Format s); kit_version = '1.0'
    files_saved = @($saved).Count; apps = $pkgs.Count; not_copied = @($notCopied); content = $content; verified = $false
    bytes = ($saved | Measure-Object size -Sum).Sum
}
[IO.File]::WriteAllText("$dir\backup-report.json", ($report | ConvertTo-Json -Depth 6), (New-Object Text.UTF8Encoding $false))

# README for the backup folder
$nc = if ($notCopied.Count) { ($notCopied | ForEach-Object { "- ``$($_.path)`` - $($_.reason_code): $($_.reason)" }) -join "`n" } else { '- (none)' }
@"
# Backup of $($id.manufacturer) $($id.model) - $($started.ToString('yyyy-MM-dd HH:mm'))

Android $($id.android) (API $($id.sdk)), build ``$($id.fingerprint)``. Taken with the M-o-nAr-c-h kit before
any change. ``backup-report.json`` says whether the backup check passed.

**Private: never share this folder or its zip.** It holds this TV's settings and app list, and M-o-nAr-c-h's
``config.json`` may hold the access token of your push feed.

| Folder | What |
|---|---|
| ``info\`` | System properties, app lists, home screen, display, storage, key settings |
| ``settings\`` | All system / secure / global settings |
$(if ($Full) { "| ``apks\<package>\`` | Install files of the $($pkgs.Count) installed or updated apps |`n| ``sdcard\`` | The TV's shared storage |`n| ``screenshot.png`` | The home screen at backup time |" } else { "| ``sdcard\Android\data\com.home.tvlauncher\`` | M-o-nAr-c-h's own files (settings, notes, wallpapers), if it was installed |" })
$(if (Test-Path -LiteralPath "$dir\app-private") { "| ``app-private\`` | M-o-nAr-c-h's notes and to-dos, which Android 9 and 10 keep privately |`n" })| ``manifest.json`` | Every file the TV had and every file saved, with sizes and SHA-256; ``content`` says where the settings, notes, to-dos and wallpapers are |

## Not in this backup
$(if (-not $Full) { "- This is a light backup: no app install files, none of the TV's other storage, no screenshot, and no`n  serial number or Android ID. Run backup.ps1 -Full for those.`n" })- App logins, watch history and in-app settings, Google account and Wi-Fi passwords: Android does
  not let a computer copy these from a TV that isn't rooted. After a factory reset you sign in again.
- Stock apps that were never updated (a factory reset brings them back).
- Files and folders the TV wouldn't release:
$nc

## Restore
- One app: ``adb install-multiple (Get-ChildItem .\apks\<package>\*.apk)``
- Shared storage: ``adb push .\sdcard\. /sdcard/``
- A setting: ``adb shell settings put <system|secure|global> <name> <value>`` (don't bulk-restore).
- Check this backup is intact: ``powershell -ExecutionPolicy Bypass -File <kit>\backup.ps1 -VerifyOnly -BackupDir "<this folder>"``
"@ | Out-File -Encoding utf8 "$dir\README.md"

# Verify (and the zip, if asked for)
$ok = Test-Backup $dir
if ($ok -and $Zip) {
    $z = "$dir.zip"
    if (Test-Path $z) { Remove-Item $z -Force }
    try { [IO.Compression.ZipFile]::CreateFromDirectory($dir, $z) } catch { Write-Fail "Zipping failed: $($_.Exception.Message)" }
    if (-not (Test-Path $z) -or -not (Test-Zip $dir $z)) { $ok = $false }
    else { Write-Ok ("Zipped: {0} ({1:N0} MB)" -f $z, ((Get-Item $z).Length / 1MB)) }
}
Set-Report $dir $ok
Write-Host ""
# a TV with no usable serial number and no Android ID can't be matched to its own backup
if (-not (Test-SameTv $id $id)) {
    Write-Warn "This TV has no serial number or Android ID that tells it apart from other TVs of its model."
    Write-Host "         So setup can't match this backup to it. Keep the backup, and add -SkipBackup when you run setup."
}
if ($ok) { Write-Ok "Backup saved and verified: $dir`n         Keep a private copy somewhere other than this PC (your cloud drive, a USB drive). Next: setup.ps1 -Device $($script:Device)"; exit 0 }
Write-Fail "Backup is NOT verified. Don't install until this passes - run backup.ps1 again."
exit 1
