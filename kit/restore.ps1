# M-o-nAr-c-h restore: puts the TV's key settings back the way a backup recorded them - the Home-button helper
# (accessibility), the screensaver and the Wireless debugging request. It shows each change and asks before making
# it. Nothing else is touched, and M-o-nAr-c-h stays installed (use uninstall.ps1 to remove it).
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\restore.ps1 -Device 192.168.1.50:5555
#   powershell -ExecutionPolicy Bypass -File .\restore.ps1 -Device 192.168.1.50:5555 -WhatIf
#   powershell -ExecutionPolicy Bypass -File .\restore.ps1 -Device 192.168.1.50:5555 -BackupDir "<backup folder>"
# Putting back a list without the Home-button helper also keeps the helper off after restarts, until
# setup.ps1 switches it on again.
# Options:
#   -BackupDir <folder>   which backup (default: this TV's newest verified backup, whatever its system version)
#   -WhatIf               only list what would change
#   -Yes                  make every listed change without asking (only after the TV's owner agrees)
#   -OtherTv              allow a backup that isn't from this TV (given with -BackupDir, on purpose)
# Every time, before anything is shown or changed, the backup is checked again (every file at its recorded
# SHA-256) and must be this TV's own; a settings file that looks cut short stops it, so a missing setting is
# only ever taken as "not set" from a complete file.
# Exit code: 0 = done (or nothing to do), 1 = stopped or a change didn't stick.
param([string]$Device, [string]$PairAddress, [string]$PairCode, [string]$BackupDir, [switch]$WhatIf, [switch]$Yes, [switch]$OtherTv, [switch]$InstallAdb)
. "$PSScriptRoot\common.ps1"

Write-Host "`nM-o-nAr-c-h: restore key settings from a backup`n"
if ($WhatIf -and $Yes) { Write-Fail "Use -WhatIf or -Yes, not both. Nothing was changed."; exit 1 }
Find-Adb -InstallAdb:$InstallAdb | Out-Null
Connect-Box $Device $PairAddress $PairCode | Out-Null
$id = Get-DeviceId

# Which backup
if ($BackupDir) {
    if (-not (Test-Path -LiteralPath $BackupDir)) { Write-Fail "Backup folder not found: $BackupDir. Nothing was changed."; exit 1 }
    $folder = (Resolve-Path -LiteralPath $BackupDir).Path
} else {
    # the newest backup from before M-o-nAr-c-h was installed (a later one would only give back M-o-nAr-c-h's own settings)
    $cands = @(Find-TvBackups $id | Where-Object { $_.verified -eq $true } | ForEach-Object {
        $line = Get-Content -LiteralPath (Join-Path $_.folder 'settings\secure.txt') -Encoding UTF8 -ErrorAction SilentlyContinue | Where-Object { $_ -like 'enabled_accessibility_services=*' } | Select-Object -First 1
        $a = if ($line) { ($line -split '=', 2)[1] } elseif (Test-Path -LiteralPath (Join-Path $_.folder 'settings\secure.txt')) { '' } else { $null }
        $_ | Add-Member -Force NoteProperty a11y $a -PassThru
    })
    $pick = Select-RestoreBackup $cands 'com.home.tvlauncher'
    if (-not $pick) { Write-Fail "No verified backup of this TV ($($id.manufacturer) $($id.model)) found. Give one with -BackupDir. Nothing was changed."; exit 1 }
    if (-not $pick.before) { Write-Warn "Every backup of this TV was made with M-o-nAr-c-h already on it, so this restores M-o-nAr-c-h's own settings. Give an older one with -BackupDir if you have it." }
    $folder = $pick.backup.folder
}
Write-Ok "Backup: $folder"

# The backup as it is now, not as it was when it was made: every file at its recorded hash (both ways of picking it)
if (-not (Test-Backup $folder)) { Write-Fail "That backup doesn't pass its check now, so it can't be trusted. Nothing was changed."; exit 1 }
# and this TV's own (a backup given with -BackupDir could be another TV's)
$report = $null
try { $report = Get-Content -LiteralPath (Join-Path $folder 'backup-report.json') -Raw -Encoding UTF8 -ErrorAction Stop | ConvertFrom-Json } catch {}
if (-not (Test-SameTv $report.device $id -AnyBuild)) {
    if (-not $OtherTv) {
        Write-Fail "That backup isn't from this TV, or doesn't say which TV it's from. Nothing was changed."
        Write-Host "         To use it anyway, on purpose: add -OtherTv."
        exit 1
    }
    Write-Warn "Using a backup that isn't from this TV (-OtherTv)."
}

# What the backup had, and what the TV has now
$backup = @{}
foreach ($ns in 'secure', 'global') {
    $f = Join-Path $folder "settings\$ns.txt"
    if (-not (Test-Path -LiteralPath $f)) { Write-Fail "The backup has no settings\$ns.txt. Nothing was changed."; exit 1 }
    $lines = @(Get-Content -LiteralPath $f -Encoding UTF8)
    # a setting missing from a cut-short file is unknown, not "not set": stop rather than delete it on the TV
    if (-not (Test-SettingsComplete $ns $lines)) { Write-Fail "The backup's settings\$ns.txt looks cut short. Nothing was changed."; exit 1 }
    $list = Read-SettingsList $lines
    foreach ($k in $script:RestoreKeys) { if ($k[0] -eq $ns -and $list.ContainsKey($k[1])) { $backup["$ns/$($k[1])"] = $list[$k[1]] } }
}
$now = @{}
foreach ($k in $script:RestoreKeys) { $v = Get-TvSetting $k[0] $k[1]; if ($null -ne $v) { $now["$($k[0])/$($k[1])"] = $v } }
$plan = @(Get-RestorePlan $script:RestoreKeys $backup $now)
if ($plan | Where-Object action -eq 'unknown') { Write-Fail "Couldn't read the TV's settings (connection lost?). Nothing was changed."; exit 1 }

# The helper off on the TV now (put back, or already as in the backup): keep it off after restarts too, until
# setup switches it on again. Without this mark M-o-nAr-c-h switches it back on when the TV starts.
function Test-HelperOffNow {
    $a11yNow = Get-TvSetting secure enabled_accessibility_services
    return ($null -ne $a11yNow -and $a11yNow -notmatch 'com\.home\.tvlauncher/')
}
function Set-HelperKeptOff {
    if (-not (Test-HelperOffNow)) { return $true }
    Invoke-Box shell settings put global monarch_helper_kept_off 1 | Out-Null
    $kept = Get-TvSetting global monarch_helper_kept_off
    if ($kept -ceq '1') { Write-Ok "The Home-button helper stays off after restarts too (setup.ps1 switches it on again)"; return $true }
    Write-Fail "Couldn't mark the Home-button helper to stay off (reads [$kept]); after a restart M-o-nAr-c-h may switch it on again."
    return $false
}

$todo = @($plan | Where-Object action -ne 'same')
foreach ($p in ($plan | Where-Object action -eq 'same')) { Write-Ok "$($p.name): already as in the backup" }
if (-not $todo -and -not $WhatIf -and -not $Yes -and (Test-NonInteractive) -and (Test-HelperOffNow)) {
    Write-Host "`nNothing else to change, but the Home-button helper is off: run again with -Yes to keep it off after"
    Write-Host "restarts too (M-o-nAr-c-h switches it back on when the TV starts). Nothing was changed.`n"
    exit 0
}
if (-not $todo -and -not $WhatIf) {
    $ok = Set-HelperKeptOff
    Write-Host "`nNothing to change.`n"
    if ($ok) { exit 0 } else { exit 1 }
}
if (-not $todo) { Write-Host "`nNothing to change.`n"; exit 0 }
if ($WhatIf) {
    foreach ($p in $todo) { Write-Host "  would change $($p.name): now [$($p.now)] -> backup [$(if ($p.action -eq 'delete') { 'not set' } else { $p.want })]" }
    Write-Host "`n-WhatIf: nothing was changed.`n"; exit 0
}
if (-not $Yes -and (Test-NonInteractive)) {
    foreach ($p in $todo) { Write-Host "  would change $($p.name): now [$($p.now)] -> backup [$(if ($p.action -eq 'delete') { 'not set' } else { $p.want })]" }
    Write-Fail "Nobody here to answer. Nothing was changed. Run again with -Yes once the TV's owner agrees to these changes."
    exit 1
}

$bad = 0
foreach ($p in $todo) {
    $to = if ($p.action -eq 'delete') { 'not set' } else { $p.want }
    Write-Host "`n  $($p.name)`n    now:    $($p.now)`n    backup: $to"
    if (-not $Yes) {
        $r = $null
        for ($i = 0; $i -lt 3 -and $null -eq $r; $i++) { $r = Resolve-YesNo (Read-Host "  Put it back? [y/N]") $false }
        if (-not $r) { Write-Host "  Left as it is."; continue }
    }
    if ($p.action -eq 'delete') { Invoke-Box shell "settings delete $(ConvertTo-ShellArg $p.ns) $(ConvertTo-ShellArg $p.name)" | Out-Null }
    else { Invoke-Box shell "settings put $(ConvertTo-ShellArg $p.ns) $(ConvertTo-ShellArg $p.name) $(ConvertTo-ShellArg $p.want)" | Out-Null }
    $check = Get-TvSetting $p.ns $p.name
    $wantRead = if ($p.action -eq 'delete') { 'null' } else { $p.want }
    if ($check -ceq $wantRead) { Write-Ok "$($p.name) put back" } else { Write-Fail "$($p.name) didn't stick (reads [$check])"; $bad++ }
}
if (-not (Set-HelperKeptOff)) { $bad++ }
Write-Host ""
if ($bad) { exit 1 }
Write-Host "Done. M-o-nAr-c-h itself is still installed; uninstall.ps1 removes it.`n"
exit 0
