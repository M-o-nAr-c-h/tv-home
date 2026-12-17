# M-o-nAr-c-h: shared helpers for check.ps1, backup.ps1, setup.ps1 and uninstall.ps1.
# Not meant to be run on its own.

$script:KitDir = $PSScriptRoot
# Backups go to Documents\M-o-nAr-c-h backups, outside the kit folder, so a copy of the kit never takes them along.
# Backups made by older kits in the kit's own backups folder still count.
$script:BackupRoot = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'M-o-nAr-c-h backups'
$script:LegacyBackupRoot = Join-Path $PSScriptRoot 'backups'
# adb prints UTF-8; without this, file names with accents come out garbled in PowerShell 5.1
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}

function Write-Ok($t)   { Write-Host "  [ OK ] $t" -ForegroundColor Green }
function Write-Warn($t) { Write-Host "  [ !! ] $t" -ForegroundColor Yellow }
function Write-Fail($t) { Write-Host "  [FAIL] $t" -ForegroundColor Red }
function Write-Step($t) { Write-Host "`n$t" -ForegroundColor Cyan }

# True when nobody can answer a question (e.g. an AI agent's shell). Prompts must not hang there.
function Test-NonInteractive {
    try { return ([Console]::IsInputRedirected -or -not [Environment]::UserInteractive) } catch { return $true }
}

# Until when (ms since 1970) setup -KeepWirelessDebugging asks the app to turn Wireless debugging back on:
# 7 days from $fromMs (tested; the app's Lock.KEEP_WIFI_ADB_MS is the same 7 days).
function Get-KeepWifiUntil([int64]$fromMs) { return $fromMs + 7L * 24 * 60 * 60 * 1000 }

# --- restore.ps1: key TV settings back from a backup ---
# The settings setup and M-o-nAr-c-h change, and so the ones restore.ps1 puts back (namespace, name).
$script:RestoreKeys = @(
    @('secure', 'enabled_accessibility_services'), @('secure', 'accessibility_enabled'),
    @('secure', 'screensaver_components'),
    @('global', 'monarch_keep_wireless_debugging'), @('global', 'monarch_keep_wireless_debugging_until'))

# 'name=value' lines of 'settings list' into a name -> value table (a value may hold '='; tested).
function Read-SettingsList([string[]]$lines) {
    $t = New-Object 'System.Collections.Generic.Dictionary[string,string]' ([StringComparer]::Ordinal)
    foreach ($l in $lines) {
        $line = "$l".TrimEnd("`r")
        $k = $line.IndexOf('=')
        if ($k -gt 0) { $t[$line.Substring(0, $k)] = $line.Substring($k + 1) }
    }
    return $t
}

# Whether a saved 'settings list' looks whole. Android lists settings in name order, so a file cut short loses
# its last names first: it must have a setting every Android TV has in that namespace, and at least one name
# after every name restore puts back (else "not set" and "cut off" look the same), or restore stops (tested).
$script:AlwaysSet = @{ secure = 'user_setup_complete'; global = 'device_provisioned' }
function Test-SettingsComplete([string]$ns, [string[]]$lines) {
    $need = $script:AlwaysSet[$ns]
    if (-not $need) { return $true }
    $have = Read-SettingsList $lines
    if (-not $have.ContainsKey($need)) { return $false }
    $last = $null
    foreach ($r in $script:RestoreKeys) { if ($r[0] -ceq $ns -and ($null -eq $last -or [string]::CompareOrdinal($r[1], $last) -gt 0)) { $last = $r[1] } }
    if ($null -eq $last) { return $true }
    foreach ($k in $have.Keys) { if ([string]::CompareOrdinal($k, $last) -gt 0) { return $true } }
    return $false
}

# What restore would do for each key: 'same', 'put' (to the backup's value) or 'delete' (the backup had no
# such setting). $backup maps 'ns/name' to its value (missing = not set); $now the same for the TV now, where
# a setting that isn't set reads 'null'. A key the TV's value couldn't be read for is 'unknown' (tested).
function Get-RestorePlan($keys, $backup, $now) {
    foreach ($k in $keys) {
        $key = "$($k[0])/$($k[1])"
        $want = if ($backup.ContainsKey($key)) { $backup[$key] } else { $null }
        $cur = if ($now.ContainsKey($key)) { $now[$key] } else { $null }
        $action = if ($null -eq $cur) { 'unknown' }
            elseif ($null -eq $want) { if ($cur -eq 'null') { 'same' } else { 'delete' } }
            elseif ($cur -ceq $want) { 'same' } else { 'put' }
        [pscustomobject]@{ ns = $k[0]; name = $k[1]; now = $cur; want = $want; action = $action }
    }
}

# A yes/no answer typed at a prompt: '' means the default; anything else unclear gives $null (ask again).
function Resolve-YesNo([string]$answer, [bool]$default) {
    $a = "$answer".Trim().ToLowerInvariant()
    if ($a -eq '') { return $default }
    if ($a -eq 'y' -or $a -eq 'yes') { return $true }
    if ($a -eq 'n' -or $a -eq 'no') { return $false }
    return $null
}

# Whether setup lets M-o-nAr-c-h use one extra permission (asked separately for location and TV listings):
# 'grant', 'skip', or 'stop' (nobody to ask and no switch given). Asks at most 3 times; Enter means no, and
# so do three unclear answers: nothing extra is allowed without a clear yes (tested).
function Get-ExtraPermissionChoice([bool]$yes, [bool]$no, [bool]$nonInteractive, [scriptblock]$ask) {
    if ($no) { return 'skip' }
    if ($yes) { return 'grant' }
    if ($nonInteractive) { return 'stop' }
    for ($i = 0; $i -lt 3; $i++) {
        $r = Resolve-YesNo (& $ask) $false
        if ($null -ne $r) { if ($r) { return 'grant' } else { return 'skip' } }
    }
    return 'skip'
}

# What setup says about one extra permission after its grant step (tested): $choice is 'grant' or 'skip',
# $granted whether the TV reports it granted now. A 'skip' never takes back what was allowed before.
function Get-ExtraPermissionNote([string]$what, [string]$choice, [bool]$granted) {
    if ($choice -eq 'grant') { if ($granted) { return "ok|$what allowed" } else { return "warn|Couldn't allow $what" } }
    if ($granted) { return "warn|$what was already allowed before and is left on (switch it off in the TV's app settings if you want)" }
    return "ok|$what left off"
}

# Finds adb (Google's platform-tools). Installs it with winget only with a yes: -InstallAdb, or an
# answer at the prompt when someone is at the keyboard.
function Find-Adb([switch]$InstallAdb) {
    $a = (Get-Command adb -ErrorAction SilentlyContinue).Source
    if (-not $a) {
        $a = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools*\platform-tools\adb.exe" -ErrorAction SilentlyContinue |
            Select-Object -First 1 -ExpandProperty FullName
    }
    if (-not $a) {
        Write-Warn "adb (Google's Android platform-tools) is not installed."
        $yes = $InstallAdb
        if (-not $yes) {
            if (Test-NonInteractive) { Write-Fail "Run again with -InstallAdb to install it (about 15 MB from Google via winget), after the person agrees."; exit 1 }
            $yes = (Read-Host "  Install it now with winget (about 15 MB from Google)? [y/N]") -match '^[yY]'
        }
        if (-not $yes) { Write-Fail "adb is required. See README, 'What you need'."; exit 1 }
        winget install --id Google.PlatformTools -e --accept-source-agreements --accept-package-agreements
        $a = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools*\platform-tools\adb.exe" -ErrorAction SilentlyContinue |
            Select-Object -First 1 -ExpandProperty FullName
        if (-not $a) { Write-Fail "adb install failed. Install platform-tools manually."; exit 1 }
    }
    $script:Adb = $a
    Write-Ok "adb found"
    return $a
}

# Pairs (if asked), connects and waits for the TV to allow debugging. Returns the device address.
# Note: pairing/approving stores this PC's key on the TV (that's what "Always allow" means).
function Connect-Box([string]$Device, [string]$PairAddress, [string]$PairCode) {
    if ($PairAddress -and $PairCode) {
        $out = & $script:Adb pair $PairAddress $PairCode 2>&1
        if ("$out" -match 'Successfully paired') { Write-Ok "Paired with $PairAddress" }
        else { Write-Fail "Pairing failed: $out"; exit 1 }
    }
    if (-not $Device) {
        if (Test-NonInteractive) { Write-Fail "Give the TV's address with -Device <ip:port>."; exit 1 }
        $Device = Read-Host "  TV address shown under Wireless debugging (e.g. 192.168.1.50:5555)"
    }
    if ($Device -notmatch ':\d+$') { $Device = "$($Device):5555" }
    & $script:Adb connect $Device 2>&1 | Out-Null
    Write-Host "  Connecting to $Device - if the TV asks 'Allow debugging?', tick 'Always allow' and choose OK."
    $state = ''
    for ($i = 0; $i -lt 45; $i++) {
        $state = (& $script:Adb -s $Device get-state 2>$null)
        if ($state -eq 'device') { break }
        Start-Sleep -Seconds 2
        & $script:Adb connect $Device 2>&1 | Out-Null
    }
    if ($state -ne 'device') {
        $why = if ("$(& $script:Adb devices)" -match [regex]::Escape($Device) + '\s+unauthorized') { "the TV hasn't allowed this computer yet (approve the popup on the TV)" }
               else { "Wireless debugging is off, the address/port is wrong, or the router keeps devices apart" }
        Write-Fail "Could not connect to $Device - $why. See README, Troubleshooting."
        exit 1
    }
    $script:Device = $Device
    Write-Ok "Connected to $Device"
    return $Device
}

function Invoke-Box { & $script:Adb -s $script:Device @args }

# Quotes a value for the TV's shell, so characters like $ or spaces arrive unchanged.
function ConvertTo-ShellArg([string]$s) { "'" + ($s -replace "'", "'\''") + "'" }

# Reads one of the TV's settings. A setting that isn't set reads as 'null'; an empty answer means
# the read itself failed (connection lost), and then this returns $null.
function Get-TvSetting([string]$ns, [string]$name) {
    $v = "$(Invoke-Box shell "settings get $(ConvertTo-ShellArg $ns) $(ConvertTo-ShellArg $name)" 2>$null)".Trim()
    if (-not $v) { return $null }
    return $v
}

# A stable identity for the TV, used to match a backup to the TV it came from.
function Get-DeviceId {
    $serial = "$(Invoke-Box shell getprop ro.serialno)".Trim()
    if (-not $serial) { $serial = "$(Invoke-Box shell getprop ro.boot.serialno)".Trim() }
    [pscustomobject]@{
        serial       = $serial
        manufacturer = "$(Invoke-Box shell getprop ro.product.manufacturer)".Trim()
        model        = "$(Invoke-Box shell getprop ro.product.model)".Trim()
        fingerprint  = "$(Invoke-Box shell getprop ro.build.fingerprint)".Trim()
        sdk          = [int]"$(Invoke-Box shell getprop ro.build.version.sdk)".Trim()
        android      = "$(Invoke-Box shell getprop ro.build.version.release)".Trim()
        android_id   = "$(Invoke-Box shell settings get secure android_id)".Trim()
    }
}

# All backups (Documents\M-o-nAr-c-h backups, and the kit's old backups folder) with a readable report, newest first.
function Get-Backups {
    $roots = @($script:BackupRoot, $script:LegacyBackupRoot) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -Unique
    $all = foreach ($root in $roots) {
        Get-ChildItem $root -Directory | ForEach-Object {
            $f = Join-Path $_.FullName 'backup-report.json'
            if (Test-Path $f) { try { $r = Get-Content $f -Raw -Encoding UTF8 | ConvertFrom-Json; $r | Add-Member -Force NoteProperty folder $_.FullName; $r } catch {} }
        }
    }
    @($all) | Where-Object { $_ } | Sort-Object { $_.finished } -Descending
}

# A one-way fingerprint of a serial number or Android ID, so a backup can be matched to its TV without
# keeping the number itself. '' for nothing.
function Get-IdKey([string]$value) {
    $v = "$value".Trim()
    if (-not $v -or $v -eq 'null') { return '' }
    $sha = [Security.Cryptography.SHA256]::Create()
    try { $b = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes("M-o-nAr-c-h:$v")) } finally { $sha.Dispose() }
    return 'sha256:' + (($b | ForEach-Object { $_.ToString('x2') }) -join '')
}

# Whether a number recorded in a backup (a fingerprint from kit 1.2.8 on, the number itself before) is $raw.
function Test-IdMatch([string]$stored, [string]$raw) {
    $st = "$stored".Trim(); $r = "$raw".Trim()
    if (-not $st -or -not $r) { return $false }
    if ($st.StartsWith('sha256:')) { return $st -ceq (Get-IdKey $r) }
    return $st -ceq $r
}

# The device record a backup keeps: the TV's identity with its serial number and Android ID as fingerprints.
function Get-BackupDevice($id) {
    $d = $id | Select-Object *
    $d.serial = Get-IdKey (Get-UsableSerial $id.serial)
    $d.android_id = Get-IdKey $id.android_id
    return $d
}

# A serial number that identifies one TV: '' for none, 'unknown', or the placeholders cheap boxes share.
function Get-UsableSerial([string]$serial) {
    $s = "$serial".Trim()
    if (-not $s -or $s -ieq 'unknown' -or $s -match '^(.)\1*$' -or $s -ieq '0123456789ABCDEF') { return '' }
    return $s
}

# Whether a backup's recorded device is this TV: same serial, or (no usable serial) the same Android
# device ID. A model name alone never counts. Unless -AnyBuild, also the same system build.
function Test-SameTv($dev, $id, [switch]$AnyBuild) {
    if (-not $dev -or -not $id) { return $false }
    if (-not $AnyBuild -and "$($dev.fingerprint)" -cne "$($id.fingerprint)") { return $false }
    $s = Get-UsableSerial $id.serial
    if ($s) { return (Test-IdMatch (Get-UsableSerial $dev.serial) $s) }
    $a = "$($id.android_id)".Trim()
    return [bool]($a -and $a -ne 'null' -and (Test-IdMatch $dev.android_id $a))
}

# Whether this TV has no usable serial number and there are backups of its model made before kit
# 1.2.3 (they have no Android ID), which can't be matched to it.
function Test-OldUnmatchableBackups($id) {
    if (Get-UsableSerial $id.serial) { return $false }
    return [bool](@(Get-Backups | Where-Object { $_.device.model -eq $id.model -and -not $_.device.android_id }).Count)
}

# Newest verified backup of THIS TV on its CURRENT system build (a backup from before a system
# update doesn't count). The backup's manifest must still be there. setup.ps1 re-checks its files too.
function Find-VerifiedBackup($id) {
    Get-Backups | Where-Object {
        $_.verified -eq $true -and
        (Test-Path (Join-Path $_.folder 'manifest.json')) -and
        (Test-SameTv $_.device $id)
    } | Select-Object -First 1
}


# Every backup of this TV whatever its build, newest first.
function Find-TvBackups($id) {
    @(Get-Backups | Where-Object { Test-SameTv $_.device $id -AnyBuild })
}

# The screensaver the person had before M-o-nAr-c-h: the first value (newest backup first) that isn't
# empty and isn't M-o-nAr-c-h's own. $null when no backup recorded one.
function Select-PriorScreensaver([string[]]$values, [string]$pkg) {
    foreach ($v in $values) {
        if ($null -eq $v) { continue }
        $t = $v.Trim()
        if ($t -and $t -ne 'null' -and $t -notlike "$pkg/*") { return $t }
    }
    return $null
}

# Whether setup was asked to keep Wireless debugging on: the TV's global flag ("1"), or
# keep_wireless_debugging in its config.json (which the app also honours on Android 11 and newer).
function Test-KeptWirelessDebugging([string]$flag, [string]$configText) {
    if ("$flag".Trim() -eq '1') { return $true }
    if (-not $configText) { return $false }
    # as the app reads it (org.json optBoolean): true, or the text "true" in any case
    try { $v = (ConvertFrom-Json $configText).keep_wireless_debugging } catch { return $false }
    return (($v -is [bool]) -and $v) -or (($v -is [string]) -and $v.Trim() -ieq 'true')
}

# A folder name for a TV's saved files: its model and the time only (no serial), safe as a file name.
function Get-SavedFolderName([string]$model, [datetime]$when) {
    $m = ("$model" -replace '[^A-Za-z0-9.-]', '_').Trim('_', '.')
    if (-not $m) { $m = 'TV' }
    if ($m.Length -gt 40) { $m = $m.Substring(0, 40) }
    "$m-" + $when.ToString('yyyy-MM-dd-HHmm', [Globalization.CultureInfo]::InvariantCulture)
}

# True if any verified backup exists at all (used to refuse before even connecting).
function Test-AnyVerifiedBackup { return [bool](Get-Backups | Where-Object { $_.verified -eq $true } | Select-Object -First 1) }

# --- Checking the APK before it is installed ---
# apk-sha256.txt lists the official releases, one per line: "<sha256>  M-o-nAr-c-h-<version>.apk"
# (the sha256sum format). Lines starting with # and blank lines are skipped, and so are lines that
# don't have that shape. Returns name -> lower-case hash.
function Read-ApkHashList([string[]]$lines) {
    $list = @{}
    foreach ($l in $lines) {
        if ($null -eq $l) { continue }
        $t = $l.Trim()
        if (-not $t -or $t.StartsWith('#')) { continue }
        if ($t -match '^([0-9A-Fa-f]{64})\s+\*?(\S+)$') { $list[$Matches[2]] = $Matches[1].ToLowerInvariant() }
    }
    return $list
}

# The version in an APK file name ("M-o-nAr-c-h-1.2.2.apk" -> "1.2.2"), or $null. Releases have 2 to 4 parts.
function Get-ApkVersion([string]$name) {
    if ("$name" -match '^M-o-nAr-c-h-(\d+(\.\d+){1,3})\.apk$') { return $Matches[1] }
    return $null
}

# The SHA-256 GitHub publishes for the asset called $name in a release (as returned by the
# GitHub API), lower case, or $null when the release has no such asset or no digest.
function Get-ReleaseDigest($release, [string]$name) {
    if (-not $release -or -not $name) { return $null }
    foreach ($a in @($release.assets)) {
        if ($a -and "$($a.name)" -ceq $name -and "$($a.digest)" -match '^sha256:([0-9a-fA-F]{64})$') {
            return $Matches[1].ToLowerInvariant()
        }
    }
    return $null
}

# Asks GitHub for the published digest of an official APK (release v<version>). $null when the
# name has no version, or GitHub can't be reached in time.
function Get-GitHubApkDigest([string]$name) {
    $v = Get-ApkVersion $name
    if (-not $v) { return $null }
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $r = Invoke-RestMethod -Uri "https://api.github.com/repos/M-o-nAr-c-h/tv-home/releases/tags/v$v" `
            -UserAgent 'M-o-nAr-c-h-kit' -Headers @{ 'Accept' = 'application/vnd.github+json' } -TimeoutSec 15
        return Get-ReleaseDigest $r $name
    } catch { return $null }
}

# Decides whether an APK is an official release. $list comes from Read-ApkHashList; $online is a
# script block that takes the file name and returns GitHub's digest or $null (asked only when the
# name isn't in the list). Returns one of:
#   listed          - in the list with this hash (OK)
#   github          - not in the list, but GitHub publishes this hash for it (OK)
#   mismatch        - in the list with a different hash (refuse)
#   github-mismatch - GitHub publishes a different hash for it (refuse)
#   unknown         - not in the list and GitHub had no answer (refuse)
function Test-ApkHash([string]$name, [string]$hash, $list, [scriptblock]$online) {
    $h = "$hash".Trim().ToLowerInvariant()
    if ($h -notmatch '^[0-9a-f]{64}$') { return 'mismatch' }
    if ($list -and $list.ContainsKey($name)) {
        if ($list[$name] -ceq $h) { return 'listed' } else { return 'mismatch' }
    }
    $d = $null
    if ($online) { $d = & $online $name }
    if (-not $d) { return 'unknown' }
    if ("$d".ToLowerInvariant() -ceq $h) { return 'github' }
    return 'github-mismatch'
}

# --- Checking a backup's files (backup.ps1 -VerifyOnly and setup.ps1) ---
function Get-LocalPath($root, $rel) { Join-Path $root ($rel -replace '/', '\') }
# Windows (and adb on it) can't use a file path over 259 characters or a folder path over 247, so a kit in a
# deep folder can't save or check some of the TV's files. Returns the paths that are too long (tested).
function Get-TooLong([string[]]$paths) {
    @($paths | Where-Object { $_.Length -gt 259 -or (Split-Path $_).Length -gt 247 })
}
function Write-TooDeep([string[]]$tooLong) {
    $longest = ($tooLong | Measure-Object Length -Maximum).Maximum
    Write-Fail "The kit's folder is too deep for Windows: $(@($tooLong).Count) file(s) need a path of up to $longest characters (Windows allows 259)."
    Write-Host "         Move the kit folder somewhere short, for example C:\M-o-nAr-c-h, and run it again from there."
}
# A light backup keeps no serial number or Android ID: drops the lines of getprop output or a settings list
# that hold them (tested).
function Remove-IdLines([string[]]$lines) {
    # any property or setting named like a serial number, a MAC or Bluetooth address, or the Android ID
    @($lines | Where-Object { $_ -notmatch '^\[[^\]]*(serial|macaddr|mac_addr|wifimac|wlan\.mac|btmac|bt\.mac|bdaddr|bt_addr|bluetooth\.address)[^\]]*\]|^(android_id|bluetooth_address|bluetooth_name)=' })
}

# The backup restore.ps1 uses by default: the newest that was made before M-o-nAr-c-h was on the TV (its
# accessibility list doesn't name it), else the newest; and whether it found such a one (tested).
# $backups: newest first, each with .a11y (that backup's enabled_accessibility_services, or $null).
function Select-RestoreBackup($backups, [string]$pkg) {
    $list = @($backups)
    foreach ($b in $list) { if ($null -ne $b.a11y -and "$($b.a11y)" -notmatch [regex]::Escape("$pkg/")) { return [pscustomobject]@{ backup = $b; before = $true } } }
    if ($list.Count) { return [pscustomobject]@{ backup = $list[0]; before = $false } }
    return $null
}

# Reasons a file may be missing from a verified backup. Anything else (offline, copy errors) fails.
$excused = 'permission_denied', 'bad_name', 'name_collision'

function Test-Backup($dir) {
    Write-Step "Verifying $dir"
    $script:BackupTooDeep = $false # set when the kit's folder, not the backup, is the problem
    $mf = Join-Path $dir 'manifest.json'
    $m = $null
    try { $m = Get-Content $mf -Raw -Encoding UTF8 -ErrorAction Stop | ConvertFrom-Json } catch {}
    # a light backup (the default from kit 1.2.8) has no app install files and may have no files from the TV's storage
    $light = "$($m.mode)" -eq 'light'
    if (-not $m -or @($m.saved).Count -eq 0 -or (-not $light -and (@($m.expected).Count -eq 0 -or @($m.apps).Count -eq 0))) {
        Write-Fail "manifest.json is missing, unreadable or empty - this is not a complete backup."; return $false
    }
    $problems = @()
    # 1. every file the TV had: saved at the same size, or excused with a reason
    # Android paths are case-sensitive, so both lookups are too
    $skipped = New-Object 'System.Collections.Generic.Dictionary[string,object]' ([StringComparer]::Ordinal)
    foreach ($s in $m.not_copied) { $skipped[$s.path] = $s.reason_code }
    $saved = New-Object 'System.Collections.Generic.Dictionary[string,object]' ([StringComparer]::Ordinal)
    foreach ($f in $m.saved) { $saved[$f.path] = $f }
    foreach ($e in $m.expected) {
        if ($skipped.ContainsKey($e.path)) {
            if ($skipped[$e.path] -notin $excused) { $problems += "not copied ($($skipped[$e.path])): $($e.path)" }
            continue
        }
        $s = $null
        if (-not $saved.TryGetValue($e.path, [ref]$s)) { $problems += "missing: $($e.path)"; continue }
        if ($s.size -ne $e.size) { $problems += "size differs (TV $($e.size), backup $($s.size)): $($e.path)" }
    }
    foreach ($s in $m.not_copied) { if ($s.reason_code -notin $excused -and -not ($m.expected | Where-Object { $_.path -ceq $s.path })) { $problems += "not copied ($($s.reason_code)): $($s.path)" } }
    # 2. every saved file still matches its recorded hash; info/settings files must not be empty
    # (paths too long for Windows can't be read from here: one clear problem instead of a 'gone' line for each)
    $tooLong = Get-TooLong @($m.saved | ForEach-Object { Get-LocalPath $dir $_.path })
    if ($tooLong) { Write-TooDeep $tooLong; $script:BackupTooDeep = $true; return $false }
    foreach ($f in $m.saved) {
        $p = Get-LocalPath $dir $f.path
        if (-not (Test-Path -LiteralPath $p)) { $problems += "file gone from backup: $($f.path)"; continue }
        $h = (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash.ToLower()
        if ($h -ne $f.sha256) { $problems += "changed/corrupt: $($f.path)" }
    }
    # these always have content on a working TV (lists like disabled apps may legitimately be empty)
    foreach ($need in 'settings/system.txt', 'settings/secure.txt', 'settings/global.txt', 'info/getprop.txt', 'info/packages-all.txt', 'info/dumpsys-package.txt') {
        $s = $null
        if (-not $saved.TryGetValue($need, [ref]$s)) { $problems += "missing system file: $need" }
        elseif ($s.size -lt 10) { $problems += "empty system file: $need" }
    }
    # 3. every app has at least one install file
    if (-not $light) { foreach ($a in $m.apps) { if ($a.apk_count -lt 1) { $problems += "no install file for app: $($a.package)" } } }
    if ($problems) {
        Write-Fail "Backup check FAILED ($($problems.Count) problem(s)):"
        $problems | Select-Object -First 20 | ForEach-Object { Write-Host "         $_" }
        if ($problems.Count -gt 20) { Write-Host "         ... and $($problems.Count - 20) more" }
        return $false
    }
    Write-Ok ("Backup check passed: {0} files saved and hash-checked, {1} apps with install files, {2} file(s) not copyable (reasons in the report)." -f @($m.saved).Count, @($m.apps).Count, @($m.not_copied).Count)
    return $true
}

# --- uninstall: was each file copied to the PC? ---
# $tvAnswer is what the TV said for the file: 'absent', or its size in bytes. $localSize is the size of the
# copy on the PC ($null when there is none). Returns 'absent' (nothing to save), 'ok' or 'failed'.
# Whether uninstall reads notes and to-dos through M-o-nAr-c-h's ADB-only export (Android 9 and 10 with
# M-o-nAr-c-h 1.2.3, version code 29, or newer). Only a known Android 11+ or a known older app uses the shared
# folder; when either can't be read the export is used, and if it isn't there the copy fails and uninstall
# stops, instead of finding no file in the shared folder and losing the notes.
function Test-UsesExport([int]$sdk, [string]$dumpsysPackage) {
    if ($sdk -ge 30) { return $false }
    $m = [regex]::Match("$dumpsysPackage", 'versionCode=(\d+)')
    return -not ($m.Success -and [int64]$m.Groups[1].Value -lt 29)
}

# The size from 'content query' on M-o-nAr-c-h's export (Android 9 and 10, where notes and to-dos are private):
# 'absent' when it has no row, the size for one row with that name, anything else unchanged (so it counts as failed).
function ConvertFrom-ExportQuery([string]$answer, [string]$name) {
    $t = "$answer".Trim()
    if ($t -ceq 'No result found.') { return 'absent' }
    if ($t -cmatch ('^Row: 0 name=' + [regex]::Escape($name) + ', size=(\d+)$')) { return $Matches[1] }
    return $t
}

# Copies one of M-o-nAr-c-h's private files (notes.json, todo.json) to $local through its export, which only the
# ADB shell may open, via a private temporary file (exact bytes). Returns the TV's answer for Test-SavedCopy:
# 'absent', the size in bytes, or what went wrong.
function Save-ExportFile([string]$pkg, [string]$name, [string]$local) {
    $uri = ConvertTo-ShellArg "content://$pkg.export/$name"
    $tv = ConvertFrom-ExportQuery "$(Invoke-Box shell "content query --uri $uri" 2>&1)" $name
    if ($tv -cne 'absent') {
        $tmpTv = "/data/local/tmp/monarch-$([guid]::NewGuid().ToString('N')).json"
        $qt = ConvertTo-ShellArg $tmpTv
        Invoke-Box shell "umask 077; content read --uri $uri > $qt" 2>&1 | Out-Null
        Invoke-Box pull $tmpTv $local 2>&1 | Out-Null
        Invoke-Box shell "rm -f $qt" 2>&1 | Out-Null
    }
    return $tv
}

# Where each kind of M-o-nAr-c-h content is in a backup (tested): settings, notes, to-dos and wallpapers, each
# 'shared storage', 'app export' (Android 9 and 10), 'not saved: <reason>' or 'not on the TV'.
# $saved: the backup's saved paths; $notCopied: its not_copied entries (path, reason_code).
function Get-ContentSummary($saved, $notCopied) {
    $files = 'sdcard/Android/data/com.home.tvlauncher/files'
    $paths = @($saved)
    foreach ($c in @(@('settings', 'config.json'), @('notes', 'notes.json'), @('to-dos', 'todo.json'))) {
        $shared = "$files/$($c[1])"; $export = "app-private/$($c[1])"
        $miss = @($notCopied | Where-Object { $_.path -ceq $shared -or $_.path -ceq $export }) | Select-Object -First 1
        $where = if ($paths -ccontains $shared) { 'shared storage' } elseif ($paths -ccontains $export) { 'app export' }
            elseif ($miss) { "not saved: $($miss.reason_code)" } else { 'not on the TV' }
        [pscustomobject]@{ content = $c[0]; where = $where }
    }
    $walls = @($paths | Where-Object { $_ -like "$files/wallpapers/*" }).Count
    [pscustomobject]@{ content = 'wallpapers'; where = $(if ($walls) { "shared storage ($walls)" } else { 'not on the TV' }) }
}

function Test-SavedCopy([string]$tvAnswer, $localSize) {
    $t = "$tvAnswer".Trim()
    if ($t -ceq 'absent') { return 'absent' }
    if ($t -match '^\d+$' -and $null -ne $localSize -and [int64]$localSize -eq [int64]$t) { return 'ok' }
    return 'failed'
}

# Which copied files didn't arrive in full: $want maps a file name to its size on the PC; $statLines are
# 'stat -c "%s %n"' lines from the TV ("<size> <path>"). Names missing on the TV or with another size come back.
function Compare-CopiedSizes([hashtable]$want, $statLines) {
    $got = @{}
    foreach ($l in @($statLines)) {
        if ("$l" -match '^\s*(\d+) (.+)$') { $got[($Matches[2].Trim() -split '/')[-1]] = [int64]$Matches[1] }
    }
    $bad = @()
    foreach ($n in ($want.Keys | Sort-Object)) {
        if (-not $got.ContainsKey($n) -or $got[$n] -ne [int64]$want[$n]) { $bad += $n }
    }
    return $bad
}
