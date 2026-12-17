# M-o-nAr-c-h, step 3: install and switch on. Run check.ps1 and backup.ps1 first.
# Refuses to change anything unless a verified backup of this TV exists (Documents\M-o-nAr-c-h backups)
# (made by backup.ps1), unless you pass -SkipBackup.
#
# Usage (from this folder, in PowerShell):
#   powershell -ExecutionPolicy Bypass -File .\setup.ps1 -Device 192.168.1.50:5555
#   powershell -ExecutionPolicy Bypass -File .\setup.ps1 -PairAddress 192.168.1.50:37123 -PairCode 482913 -Device 192.168.1.50:41234
# Options:
#   -City "London"           weather for a fixed city (default: the box's own location)
#   -KeepWirelessDebugging   turn Wireless debugging back on after restarts for the next 7 days (see README)
#   -NoWirelessDebugging     stop doing that (Wireless debugging then switches off at the next restart)
#   -NoScreensaver           keep the box's own screensaver instead of the M-o-nAr-c-h one
#   -Theme <look>            home screen look: appletv glass dock minimal spotlight sidebar big expressive slate
#                            (default: keep the current one, including a look picked on the TV)
#   -SkipBackup              install without a verified backup (not recommended)
#   -AllowUnofficialApk      install an APK that isn't an official release (your own build)
#   -InstallAdb              install Google's adb tool if it's missing (about 15 MB, via winget)
#   -Yes                     allow location (weather) and TV listings (Continue watching) without asking
#   -NoExtraPermissions      leave location and TV listings off without asking (without either switch, setup
#                            asks about each; Enter means no, and one allowed before is left as it is)
param(
    [string]$Device,
    [string]$PairAddress,
    [string]$PairCode,
    [string]$City,
    [switch]$KeepWirelessDebugging,
    [switch]$NoWirelessDebugging,
    [switch]$NoScreensaver,
    [ValidateSet('appletv', 'glass', 'dock', 'minimal', 'spotlight', 'sidebar', 'big', 'expressive', 'slate', 'oled')][string]$Theme,
    [switch]$SkipBackup,
    [switch]$AllowUnofficialApk,
    [switch]$InstallAdb,
    [switch]$Yes,
    [switch]$NoExtraPermissions
)
. "$PSScriptRoot\common.ps1"

$here = $PSScriptRoot
$pkg = 'com.home.tvlauncher'
$svc = "$pkg/$pkg.HomeRedirectService"
$files = "/sdcard/Android/data/$pkg/files"

Write-Host "`nM-o-nAr-c-h setup`n"
if ($KeepWirelessDebugging -and $NoWirelessDebugging) {
    Write-Fail "Use -KeepWirelessDebugging or -NoWirelessDebugging, not both. Nothing was changed."
    exit 1
}

if ($Yes -and $NoExtraPermissions) {
    Write-Fail "Use -Yes or -NoExtraPermissions, not both. Nothing was changed."
    exit 1
}
# Asked before anything changes, each on its own: location for the weather, TV listings for "Continue watching".
# Only a clear yes allows one (Enter, or no clear answer, leaves it off).
$extraLoc = Get-ExtraPermissionChoice $Yes $NoExtraPermissions (Test-NonInteractive) {
    Read-Host "  Let M-o-nAr-c-h use the TV's location (for the weather)? [y/N]"
}
$extraTv = if ($extraLoc -eq 'stop') { 'stop' } else {
    Get-ExtraPermissionChoice $Yes $NoExtraPermissions (Test-NonInteractive) {
        Read-Host "  Let M-o-nAr-c-h read TV listings (for Continue watching)? [y/N]"
    }
}
if ($extraLoc -eq 'stop' -or $extraTv -eq 'stop') {
    Write-Fail "Setup lets M-o-nAr-c-h use the TV's location (weather) and TV listings (Continue watching). Nothing was changed."
    Write-Host "         Run again with -Yes once the TV's owner agrees, or with -NoExtraPermissions to leave them off."
    exit 1
}

# 0. Backup gate, part 1: no verified backup at all -> stop before touching anything
if (-not $SkipBackup -and -not (Test-AnyVerifiedBackup)) {
    Write-Fail "No verified backup found in $($script:BackupRoot)."
    Write-Host "         Run backup.ps1 first (README, step 2). To install anyway, add -SkipBackup."
    exit 1
}

# Which APK, and is it an official release? Checked before connecting, so a wrong file changes nothing.
# newest by version number, not by name ("1.10" sorts before "1.9.1" as text)
$apk = Get-ChildItem "$here\M-o-nAr-c-h-*.apk" -ErrorAction SilentlyContinue |
    Sort-Object { try { [version]($_.BaseName -replace '^M-o-nAr-c-h-', '') } catch { [version]'0.0' } } | Select-Object -Last 1
if (-not $apk) { Write-Fail "M-o-nAr-c-h-*.apk is missing from the kit folder ($here). Nothing was changed."; exit 1 }
$apkHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $apk.FullName).Hash.ToLowerInvariant()
$hashFile = "$here\apk-sha256.txt"
$hashList = Read-ApkHashList @(if (Test-Path -LiteralPath $hashFile) { Get-Content -LiteralPath $hashFile })
$apkCheck = Test-ApkHash $apk.Name $apkHash $hashList { param($n) Get-GitHubApkDigest $n }
switch ($apkCheck) {
    'listed' { Write-Ok "$($apk.Name) is an official release (SHA-256 matches apk-sha256.txt)" }
    'github' { Write-Ok "$($apk.Name) is an official release (SHA-256 matches the one published on GitHub)" }
    default {
        $why = switch ($apkCheck) {
            'mismatch'        { "its SHA-256 isn't the one apk-sha256.txt lists for that name: the file is damaged, renamed or changed" }
            'github-mismatch' { "its SHA-256 isn't the one GitHub publishes for that release: the file is damaged, renamed or changed" }
            default           { "it isn't listed in apk-sha256.txt, and GitHub couldn't confirm it (no internet, no such release, or too many requests: try again in an hour)" }
        }
        if ($AllowUnofficialApk) {
            Write-Warn "$($apk.Name) is not a verified official release ($why). Installing it anyway (-AllowUnofficialApk)."
        } else {
            Write-Fail "$($apk.Name) is not a verified official release: $why. Nothing was changed."
            Write-Host "         SHA-256 of this file: $apkHash"
            Write-Host "         Download M-o-nAr-c-h-1.0.apk again from the releases page,"
            Write-Host "         or connect this PC to the internet. Your own build: add -AllowUnofficialApk."
            exit 1
        }
    }
}

# 1-3. adb, pairing, connect
Find-Adb -InstallAdb:$InstallAdb | Out-Null
Connect-Box $Device $PairAddress $PairCode | Out-Null
$Device = $script:Device
$adb = $script:Adb

# 4. Check the device
$id = Get-DeviceId
if ($id.sdk -lt 28) { Write-Fail "$($id.model) runs Android API $($id.sdk); M-o-nAr-c-h needs Android 9 (API 28) or newer."; exit 1 }
$homeLine = (Invoke-Box shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN) | Select-Object -Last 1
Write-Ok "$($id.manufacturer) $($id.model), Android API $($id.sdk), current home screen: $homeLine"
if ($homeLine -match 'amazon') { Write-Warn "This looks like a Fire TV. The Home button may keep opening Amazon's home screen." }

# Backup gate, part 2: there must be a verified backup of THIS TV
if ($SkipBackup) {
    Write-Warn "Installing without a verified backup (-SkipBackup)."
} else {
    $b = Find-VerifiedBackup $id
    if (-not $b) {
        Write-Fail "No verified backup of this TV ($($id.manufacturer) $($id.model)) on its current system version in $($script:BackupRoot). Nothing was changed."
        if (-not (Test-SameTv $id $id)) {
            # no usable serial number and no Android ID: a new backup wouldn't match either
            Write-Host "         This TV has no serial number or Android ID that tells it apart from other TVs of its model."
            Write-Host "         So no backup can be matched to it. Keep the backup you made, and add -SkipBackup to install."
            exit 1
        }
        if (Test-OldUnmatchableBackups $id) {
            Write-Host "         This TV has no usable serial number, and backups made by older kits can't be matched to it. Make a new one."
        }
        Write-Host "         Run: backup.ps1 -Device $Device   (or add -SkipBackup to install anyway)"
        exit 1
    }
    Write-Ok "Verified backup of this TV found: $(Split-Path $b.folder -Leaf) ($($b.finished))"
    # its files must still be there and unchanged now, not just when it was made
    Write-Host "  Checking the backup's files (this can take a few minutes)..."
    if (-not (Test-Backup $b.folder)) {
        if ($script:BackupTooDeep) { Write-Host "         Nothing was changed; the backup itself may be fine."; exit 1 }
        Write-Fail "That backup is damaged or incomplete now. Nothing was changed."
        Write-Host "         Make a new one: backup.ps1 -Device $Device"
        exit 1
    }
}

# 5. Settings file: read and changed here, before anything on the TV changes, so a bad file stops
# setup with the TV as it was. It is saved to the TV after the install (step 8).
$cfgPath = "$files/config.json"
$cfgAnswer = "$(Invoke-Box shell "if [ -f $(ConvertTo-ShellArg $cfgPath) ]; then echo found; else echo none; fi" 2>$null)".Trim()
if ($cfgAnswer -ne 'found' -and $cfgAnswer -ne 'none') {
    # no clear answer: guessing "none" would write the example settings over the TV's own
    Write-Fail "Couldn't check the TV for a settings file ($cfgAnswer). Nothing was changed. Run setup again."
    exit 1
}
$hasCfg = $cfgAnswer -eq 'found'
$tmp = Join-Path $env:TEMP ("tvhome-config-{0}.json" -f [guid]::NewGuid())
if ($hasCfg) { Invoke-Box pull $cfgPath $tmp 2>&1 | Out-Null } else { Copy-Item "$here\config.example.json" $tmp -Force }
$cfg = $null
# UTF-8: the app writes it without a BOM, and Windows PowerShell would otherwise read it as ANSI and garble a
# town or input name with accents when it writes the file back
try { $cfg = Get-Content $tmp -Raw -Encoding UTF8 -ErrorAction Stop | ConvertFrom-Json } catch {}
if (-not $cfg) {
    Remove-Item $tmp -ErrorAction SilentlyContinue
    Write-Fail "Couldn't read the settings file ($(if ($hasCfg) { 'on the TV' } else { 'config.example.json' })). Nothing was changed."
    Write-Host "         Run setup again. If it keeps happening, look at the file (or delete it on the TV to start fresh)."
    exit 1
}
if ($PSBoundParameters.ContainsKey('City')) {
    $cfg | Add-Member -Force NoteProperty city $City
    # a town set for a while from the phone ends on city_until: a town given here has no end
    if ($cfg.PSObject.Properties['city_until']) { $cfg.PSObject.Properties.Remove('city_until') }
}
if ($KeepWirelessDebugging) {
    # for 7 days from now on the TV's own clock; running setup with this switch again gives 7 more
    $tvNow = "$(Invoke-Box shell date +%s 2>$null)".Trim()
    $keepFrom = if ($tvNow -match '^\d+$') { [int64]$tvNow * 1000 } else { [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() }
    $keepUntil = Get-KeepWifiUntil $keepFrom
    $cfg | Add-Member -Force NoteProperty keep_wireless_debugging $true
    $cfg | Add-Member -Force NoteProperty keep_wireless_debugging_until $keepUntil
}
if ($NoWirelessDebugging) {
    $cfg | Add-Member -Force NoteProperty keep_wireless_debugging $false
    $cfg.PSObject.Properties.Remove('keep_wireless_debugging_until')
}
if ($Theme) {
    $cfg | Add-Member -Force NoteProperty theme $Theme
    # the TV's own clock, so a look picked on the TV after this setup still wins (and this -Theme beats older picks)
    $tvNow = "$(Invoke-Box shell date +%s 2>$null)".Trim()
    $setAt = if ($tvNow -match '^\d+$') { [int64]$tvNow * 1000 } else { [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() }
    $cfg | Add-Member -Force NoteProperty theme_set_at $setAt
}
$cfgText = $cfg | ConvertTo-Json -Depth 5
$walls = @(Get-ChildItem "$here\wallpapers\*" -Include *.jpg, *.jpeg, *.png, *.webp)

# 6. Install (the APK picked and checked above)
# the same bytes that were checked (the file could have been replaced while we connected)
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $apk.FullName).Hash.ToLowerInvariant() -ne $apkHash) {
    Write-Fail "$($apk.Name) changed after it was checked. Nothing was installed. Run setup again."
    Remove-Item $tmp -ErrorAction SilentlyContinue
    exit 1
}
$r = Invoke-Box install -r $apk.FullName 2>&1
if ("$r" -notmatch 'Success') { Write-Fail "Install failed: $r"; Remove-Item $tmp -ErrorAction SilentlyContinue; exit 1 }
Write-Ok "Installed $($apk.Name)"

# 7. Permissions (secure settings so M-o-nAr-c-h can keep itself switched on; location for weather and TV
# listings for "Continue watching" only with the yes asked for at the start)
$qpkg = ConvertTo-ShellArg $pkg
Invoke-Box shell "pm grant $qpkg android.permission.WRITE_SECURE_SETTINGS" 2>$null
if ($extraLoc -eq 'grant') { Invoke-Box shell "pm grant $qpkg android.permission.ACCESS_COARSE_LOCATION" 2>$null }
# "Continue watching" reads the Watch Next list apps publish on the TV
if ($extraTv -eq 'grant') { Invoke-Box shell "pm grant $qpkg android.permission.READ_TV_LISTINGS" 2>$null }
$granted = "$(Invoke-Box shell "dumpsys package $qpkg")"
if ($granted -match 'WRITE_SECURE_SETTINGS: granted=true') { Write-Ok "Permissions granted" }
else { Write-Warn "Could not grant secure-settings permission; the Home redirect won't repair itself." }
# what each extra really is now (an earlier install may have allowed one that was just answered no)
foreach ($p in @(@('Location (weather)', $extraLoc, 'ACCESS_COARSE_LOCATION'), @('TV listings (Continue watching)', $extraTv, 'READ_TV_LISTINGS'))) {
    $note = Get-ExtraPermissionNote $p[0] $p[1] ($granted -match "$($p[2]): granted=true")
    $kind, $text = $note -split '\|', 2
    if ($kind -eq 'ok') { Write-Ok $text } else { Write-Warn $text }
}
# Some TVs (e.g. TCL) block apps from starting background services unless "auto-start" is allowed;
# without it the Home-button service never runs. Only touches M-o-nAr-c-h, only where the TV has this switch.
$auto = "$(Invoke-Box shell "appops get $qpkg AUTO_START" 2>&1)"
if ($auto -match 'AUTO_START') {
    Invoke-Box shell "appops set $qpkg AUTO_START allow" 2>$null
    if ("$(Invoke-Box shell "appops get $qpkg AUTO_START")" -match 'AUTO_START: allow') { Write-Ok "Auto-start allowed for M-o-nAr-c-h (this TV blocks it by default)" }
    else { Write-Warn "Couldn't allow auto-start for M-o-nAr-c-h; the Home button may not switch over on this TV." }
}

# 8. Settings file (read and checked in step 5) + wallpapers
Invoke-Box shell "mkdir -p $(ConvertTo-ShellArg "$files/wallpapers")"
if ($KeepWirelessDebugging) {
    # also as a global setting, which only ADB can write (on Android 9 and 10 other apps could edit config.json)
    Invoke-Box shell settings put global monarch_keep_wireless_debugging 1 | Out-Null
    Invoke-Box shell settings put global monarch_keep_wireless_debugging_until $keepUntil | Out-Null
    Write-Ok "Wireless debugging is turned back on after restarts until $([DateTimeOffset]::FromUnixTimeMilliseconds($keepUntil).LocalDateTime.ToString('d MMM HH:mm')) (run setup with -KeepWirelessDebugging again for 7 more days)"
}
if ($NoWirelessDebugging) {
    # not switched off now: this setup may be connected through it
    Invoke-Box shell settings delete global monarch_keep_wireless_debugging | Out-Null
    Invoke-Box shell settings delete global monarch_keep_wireless_debugging_until | Out-Null
    Write-Ok "Wireless debugging is no longer kept on: it switches off at the next restart (or now, in Developer options)"
}
[IO.File]::WriteAllText($tmp, $cfgText, (New-Object Text.UTF8Encoding $false))
$pushOut = Invoke-Box push $tmp $cfgPath 2>&1
if ("$pushOut" -notmatch 'pushed') {
    Write-Fail "Couldn't save the settings file to the TV: $pushOut"
    Write-Host "         M-o-nAr-c-h is installed but not switched on yet. Run setup again."
    Remove-Item $tmp -ErrorAction SilentlyContinue
    exit 1
}
Remove-Item $tmp -ErrorAction SilentlyContinue
Write-Ok "Settings saved (city: $(if ($cfg.city) { $cfg.city } else { 'box location' }), keep wireless debugging: $($cfg.keep_wireless_debugging))"
foreach ($w in $walls) { Invoke-Box push $w.FullName "$files/wallpapers/$($w.Name)" 2>&1 | Out-Null }
# Folders made over adb belong to the debug user; let M-o-nAr-c-h read them (some TVs otherwise hide the photos).
Invoke-Box shell "chmod -R a+rX $(ConvertTo-ShellArg $files)" 2>$null
# each copy checked: the size on the TV must be the size on the PC
$want = @{}
foreach ($w in $walls) { $want[$w.Name] = $w.Length }
$sizes = @(Invoke-Box shell "stat -c '%s %n' $(ConvertTo-ShellArg "$files/wallpapers")/*" 2>$null)
$badWalls = @(Compare-CopiedSizes $want $sizes)
if ($badWalls.Count -eq 0) { Write-Ok "$($walls.Count) wallpapers copied" }
else { Write-Warn "$($walls.Count - $badWalls.Count) of $($walls.Count) wallpapers copied; not copied in full: $($badWalls -join ', '). Run setup again to retry." }

# 9. Home-button redirect (accessibility service)
$cur = Get-TvSetting secure enabled_accessibility_services
if ($null -eq $cur) {
    Write-Fail "Couldn't read the TV's accessibility settings. They weren't changed."
    Write-Host "         M-o-nAr-c-h is installed but not switched on yet. Run setup again."
    exit 1
}
$others = ($cur -split ':' | Where-Object { $_ -and $_ -ne 'null' -and $_ -ne $svc }) -join ':'
# Switch the service off and on again, so a new version's abilities (e.g. catching Home) are granted.
if ($others) { Invoke-Box shell "settings put secure enabled_accessibility_services $(ConvertTo-ShellArg $others)" }
else { Invoke-Box shell settings put secure enabled_accessibility_services null }
Start-Sleep -Seconds 2
$next = if ($others) { "${others}:${svc}" } else { $svc }
Invoke-Box shell "settings put secure enabled_accessibility_services $(ConvertTo-ShellArg $next)"
Invoke-Box shell settings put secure accessibility_enabled 1
Invoke-Box shell settings delete global monarch_helper_kept_off | Out-Null # restore.ps1 may have kept it off
Start-Sleep -Seconds 2
$nowA = "$(Invoke-Box shell settings get secure enabled_accessibility_services)".Trim()
$bound = "$(Invoke-Box shell dumpsys accessibility)" -match 'Bound services:\{[^}]*label=(M-o-nAr-c-h|TV Home)'
if ((":${nowA}:") -like "*:${svc}:*" -and $bound) { Write-Ok "Home button now opens M-o-nAr-c-h" }
else { Write-Fail "The Home-button service didn't switch on (setting: $nowA). Run setup again, or switch on Settings > System > Accessibility > M-o-nAr-c-h."; exit 1 }

# 9b. Screensaver
if (-not $NoScreensaver) {
    Invoke-Box shell "settings put secure screensaver_components $(ConvertTo-ShellArg "$pkg/$pkg.TvHomeDream")"
    if ("$(Invoke-Box shell settings get secure screensaver_components)".Trim() -eq "$pkg/$pkg.TvHomeDream") { Write-Ok "Screensaver set to M-o-nAr-c-h" }
    else { Write-Warn "Couldn't set the screensaver - choose M-o-nAr-c-h under Settings > System > Ambient mode / Screen saver." }
}

# 10. Show it
Invoke-Box shell "am start -n $(ConvertTo-ShellArg "$pkg/.HomeActivity")" | Out-Null
Start-Sleep -Seconds 3
$focus = "$(Invoke-Box shell dumpsys window | Select-String 'mCurrentFocus' | Select-Object -First 1)"
if ($focus -match 'com\.home\.tvlauncher') { Write-Ok "M-o-nAr-c-h is on screen" } else { Write-Warn "M-o-nAr-c-h didn't come to the front yet ($($focus.Trim())). Press Home on the remote." }
if (-not $cfg.keep_wireless_debugging) {
    Write-Host "  If you connected with Wireless debugging, it stays on until the TV restarts."
    Write-Host "  To switch it off now: Settings > System > Developer options > Wireless debugging."
}
Write-Host "`nDone. Press Home on the remote to check - also twice quickly, and from inside an app.`n"
exit 0
