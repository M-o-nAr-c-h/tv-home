# M-o-nAr-c-h uninstall: switches the Home redirect off, gives the screensaver back and removes the
# app (its wallpapers and settings go with it). The screensaver you had before is taken from this
# TV's backups (Documents\M-o-nAr-c-h backups) when there are any. If setup was asked to keep Wireless debugging on
# (-KeepWirelessDebugging), it is switched off as the very last step, which ends the PC's connection.
# It first copies M-o-nAr-c-h's settings, notes and to-dos to .\saved and stops, changing nothing, if a copy
# fails. -Force removes the app anyway (those files are then lost).
# Usage: powershell -ExecutionPolicy Bypass -File .\uninstall.ps1 -Device 192.168.1.50:5555
param([string]$Device, [string]$PairAddress, [string]$PairCode, [switch]$Force)
. "$PSScriptRoot\common.ps1"

$pkg = 'com.home.tvlauncher'
$svc = "$pkg/$pkg.HomeRedirectService"
Write-Host "`nM-o-nAr-c-h: uninstall`n"
Find-Adb | Out-Null
Connect-Box $Device $PairAddress $PairCode | Out-Null
$id = Get-DeviceId

# 0. Keep a copy of the settings, notes and to-dos on this PC: uninstalling deletes them from the TV
$data = '/sdcard/Android/data/com.home.tvlauncher/files'
$keep = Join-Path $PSScriptRoot ("saved\" + (Get-SavedFolderName $id.model (Get-Date)))
New-Item -ItemType Directory -Force $keep | Out-Null
$kept = @(); $failed = @()
$viaExport = Test-UsesExport $id.sdk "$(Invoke-Box shell dumpsys package $pkg 2>&1 | Select-String versionCode | Select-Object -First 1)"
foreach ($f in 'config.json', 'notes.json', 'todo.json') {
    $local = Join-Path $keep $f
    if ($viaExport -and $f -cne 'config.json') {
        # Android 9 and 10 keep notes and to-dos in M-o-nAr-c-h's private storage: read them through its export
        $tv = Save-ExportFile $pkg $f $local
    } else {
        # 'absent' only when the folder is readable and the file isn't there; anything else must be copied
        $qd = ConvertTo-ShellArg $data; $qf = ConvertTo-ShellArg "$data/$f"
        $tv = "$(Invoke-Box shell "if [ ! -d $qd ]; then echo absent; elif ! ls $qd >/dev/null 2>&1; then echo unreadable; elif [ -e $qf ]; then stat -c %s $qf; else echo absent; fi" 2>&1)".Trim()
        if ($tv -cne 'absent') { Invoke-Box pull "$data/$f" $local 2>&1 | Out-Null }
    }
    $size = if (Test-Path -LiteralPath $local) { (Get-Item -LiteralPath $local).Length } else { $null }
    switch (Test-SavedCopy $tv $size) {
        'ok'     { $kept += $f }
        'failed' { $failed += $f }
    }
}
if ($failed.Count) {
    if (-not $Force) {
        Write-Fail "Couldn't save $($failed -join ', ') from the TV to this PC. Nothing was changed."
        Write-Host "         Check the connection and run uninstall again. To remove M-o-nAr-c-h anyway (those files are lost): add -Force."
        if (-not (Get-ChildItem -LiteralPath $keep -Force -ErrorAction SilentlyContinue)) { Remove-Item -LiteralPath $keep -Force -ErrorAction SilentlyContinue }
        exit 1
    }
    Write-Warn "Couldn't save $($failed -join ', '). Removing anyway (-Force): those files are lost."
}
if ($kept.Count) { Write-Ok "Saved $($kept -join ', ') to $keep (push them back after a reinstall to keep them)" }
elseif (-not $failed.Count) { Remove-Item $keep -Recurse -Force; Write-Host "  Nothing to save (no settings, notes or to-dos on the TV)" }

# 1. Home-button service off (other accessibility services are kept)
$lost = "The connection to the TV was lost. Run uninstall again."
$cur = Get-TvSetting secure enabled_accessibility_services
if ($null -eq $cur) { Write-Fail "Couldn't read the TV's accessibility settings. Nothing was changed."; exit 1 }
$short = "$pkg/.HomeRedirectService"
$notOurs = { param($list) ($list -split ':' | Where-Object { $_ -and $_ -ne 'null' -and $_ -ne $svc -and $_ -ne $short }) -join ':' }
$rest = & $notOurs $cur
if ($rest) { Invoke-Box shell "settings put secure enabled_accessibility_services $(ConvertTo-ShellArg $rest)" | Out-Null }
else {
    Invoke-Box shell settings delete secure enabled_accessibility_services | Out-Null
    Invoke-Box shell settings put secure accessibility_enabled 0 | Out-Null
}
# read it back: only say it's done when the TV confirms it
$after = Get-TvSetting secure enabled_accessibility_services
$afterList = if ($null -ne $after) { ($after -split ':' | Where-Object { $_ -and $_ -ne 'null' }) -join ':' }
if ($null -eq $after -or $afterList -cne $rest) {
    Write-Fail "Couldn't confirm the Home button is back to normal. $lost"
    exit 1
}
Write-Ok "Home button back to normal"

# 1b. The -KeepWirelessDebugging opt-in goes too (Wireless debugging itself is switched off at the very end)
$savedCfg = Join-Path $keep 'config.json'
$cfgText = if (Test-Path $savedCfg) { Get-Content $savedCfg -Raw -Encoding UTF8 -ErrorAction SilentlyContinue } else { $null }
$keptWifi = Test-KeptWirelessDebugging "$(Invoke-Box shell settings get global monarch_keep_wireless_debugging)" $cfgText
Invoke-Box shell settings delete global monarch_keep_wireless_debugging | Out-Null
Invoke-Box shell settings delete global monarch_keep_wireless_debugging_until | Out-Null
Invoke-Box shell settings delete global monarch_helper_kept_off | Out-Null

# 2. Screensaver: restore what the backup recorded, otherwise the TV's default
$dream = Get-TvSetting secure screensaver_components
if ($null -eq $dream) { Write-Fail "Couldn't read the TV's screensaver setting. $lost"; exit 1 }
if ($dream -like "$pkg/*") {
    # newest backup first; a backup made while M-o-nAr-c-h's screensaver was on doesn't count
    $values = @(foreach ($b in (Find-TvBackups $id)) {
        $line = Get-Content (Join-Path $b.folder 'info\key-settings.txt') -ErrorAction SilentlyContinue | Where-Object { $_ -match '^screensaver_components=' } | Select-Object -First 1
        if ($line) { ($line -split '=', 2)[1] }
    })
    $before = Select-PriorScreensaver $values $pkg
    if ($before) { Invoke-Box shell "settings put secure screensaver_components $(ConvertTo-ShellArg $before)" | Out-Null }
    else { Invoke-Box shell settings delete secure screensaver_components | Out-Null }
    # read it back: the TV's default reads as 'null'
    $now = Get-TvSetting secure screensaver_components
    $want = if ($before) { $before } else { 'null' }
    if ($now -cne $want) { Write-Fail "Couldn't confirm the screensaver was given back. $lost"; exit 1 }
    if ($before) { Write-Ok "Screensaver restored to $before (from the backup)" }
    else {
        Write-Ok "Screensaver back to the TV's default"
        if (Test-OldUnmatchableBackups $id) {
            Write-Host "         This TV has no usable serial number, and backups made by older kits can't be matched to it."
            Write-Host "         So your old screensaver isn't known. Pick it again in the TV's Settings if you like."
        }
    }
}

# 3. Remove the app
$r = Invoke-Box uninstall $pkg 2>&1
$removed = "$r" -match 'Success'
if ($removed) { Write-Ok "M-o-nAr-c-h removed. The TV's normal home screen is back." }
else { Write-Warn "Removing the app failed: $r. The Home button and screensaver are already back to the TV's own; M-o-nAr-c-h is still installed. Try again, or on the TV: Settings > Apps > M-o-nAr-c-h > Uninstall." }

# 4. Last: Wireless debugging off, if setup was asked to keep it on (this ends the PC's connection to the TV)
if ($keptWifi) {
    if ($removed) {
        Write-Host "  Switching Wireless debugging off now (setup had kept it on). This ends the PC's connection to the TV."
        Invoke-Box shell settings put global adb_wifi_enabled 0 2>&1 | Out-Null
    } else {
        Write-Warn "Wireless debugging is left on, because removing the app didn't work. Switch it off in Developer options when you're done."
    }
}
if (-not $removed) { exit 1 }
exit 0
