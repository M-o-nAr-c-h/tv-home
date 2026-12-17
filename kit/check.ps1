# M-o-nAr-c-h, step 1: safety checks. Changes nothing on the TV or the PC (except installing adb if you agree).
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\check.ps1 -Device 192.168.1.50:5555
#   powershell -ExecutionPolicy Bypass -File .\check.ps1            (finds TVs on the Wi-Fi first)
# Exit code: 0 = all checks passed (warnings allowed), 1 = a check failed - fix it before going on.
param(
    [string]$Device,
    [string]$PairAddress,
    [string]$PairCode,
    [switch]$InstallAdb
)
. "$PSScriptRoot\common.ps1"
$fails = 0
Write-Host "`nM-o-nAr-c-h: safety checks (nothing is changed)"

# 1. PC side
Write-Step "1. This PC"
if ($PSVersionTable.PSVersion.Major -lt 5) { Write-Fail "PowerShell $($PSVersionTable.PSVersion) is too old (need 5.1+)."; $fails++ } else { Write-Ok "PowerShell $($PSVersionTable.PSVersion)" }
$cfg = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway } | Select-Object -First 1
if (-not $cfg) { Write-Fail "This PC has no network connection."; exit 1 }
$pcIp = $cfg.IPv4Address.IPAddress
Write-Ok "On network '$((Get-NetConnectionProfile -InterfaceIndex $cfg.InterfaceIndex).Name)' as $pcIp"
$kitDrive = (Get-Item $PSScriptRoot).PSDrive
$freeGB = [math]::Round($kitDrive.Free / 1GB, 1)
if ($freeGB -lt 5) { Write-Fail "Only $freeGB GB free on drive $($kitDrive.Name): - a backup needs room (usually 1-3 GB)."; $fails++ } else { Write-Ok "$freeGB GB free on drive $($kitDrive.Name): for the backup" }
Find-Adb -InstallAdb:$InstallAdb | Out-Null

# 2. Find the TV if no address was given
if (-not $Device -and -not $PairAddress) {
    Write-Step "2. Looking for TVs on this Wi-Fi (no -Device given)"
    $net = $pcIp -replace '\.\d+$', ''
    $pings = 1..254 | ForEach-Object { (New-Object System.Net.NetworkInformation.Ping).SendPingAsync("$net.$_", 800) }
    try { [void][System.Threading.Tasks.Task]::WaitAll($pings) } catch {}
    $hosts = Get-NetNeighbor -AddressFamily IPv4 | Where-Object { $_.IPAddress -like "$net.*" -and $_.State -in 'Reachable','Stale','Delay','Probe' } | ForEach-Object IPAddress
    $found = @()
    foreach ($h in $hosts) {
        $c = New-Object Net.Sockets.TcpClient
        try { if ($c.ConnectAsync($h, 8008).Wait(500) -and $c.Connected) {
            $info = try { Invoke-RestMethod -TimeoutSec 3 "http://$($h):8008/ssdp/device-desc.xml" } catch { $null }
            $name = if ($info) { "$($info.root.device.friendlyName) ($($info.root.device.manufacturer) $($info.root.device.modelName))" } else { 'Cast device' }
            $adbOpen = $false; $c2 = New-Object Net.Sockets.TcpClient
            try { $adbOpen = $c2.ConnectAsync($h, 5555).Wait(500) -and $c2.Connected } catch {} finally { $c2.Close() }
            $found += [pscustomobject]@{ ip = $h; name = $name; adb5555 = $adbOpen }
        } } catch {} finally { $c.Close() }
    }
    if (-not $found) {
        Write-Fail "No Android/Google TV found. Check the TV is on and on the same Wi-Fi (not a guest network). If the PC can see only the router, the router is keeping devices apart ('AP/client isolation')."
        exit 1
    }
    foreach ($f in $found) { Write-Ok ("{0,-15} {1}  network debugging on port 5555: {2}" -f $f.ip, $f.name, $(if ($f.adb5555) { 'yes' } else { 'no - use the address from Wireless debugging' })) }
    Write-Host "`n  Run again with -Device <address from the TV's Wireless debugging screen>."
    exit 0
}

# 3. Connect (this shows the 'Allow debugging?' popup on the TV the first time)
Write-Step "2. Connection"
Connect-Box $Device $PairAddress $PairCode | Out-Null
$id = Get-DeviceId

# 4. The TV
Write-Step "3. The TV"
Write-Ok "$($id.manufacturer) $($id.model), Android $($id.android) (API $($id.sdk))"
if ($id.sdk -lt 28) { Write-Fail "M-o-nAr-c-h needs Android 9 (API 28) or newer."; $fails++ }
$aid = "$($id.android_id)".Trim()
if (Get-UsableSerial $id.serial) { Write-Ok "Serial number readable (used to match the backup to this TV)" }
elseif ($aid -and $aid -ne 'null') { Write-Warn "No usable serial number. The backup will be matched by this TV's Android ID instead." }
else { Write-Warn "No usable serial number or Android ID. Setup can't match a backup to this TV, so it will need -SkipBackup." }
$homeLine = "$((Invoke-Box shell cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN) | Select-Object -Last 1)".Trim()
if ($homeLine -match 'amazon') { Write-Fail "Fire TV detected ($homeLine). M-o-nAr-c-h can't take over the Home button there."; $fails++ }
else { Write-Ok "Home screen now: $homeLine" }
$size = "$(Invoke-Box shell wm size)" -replace '\s+', ' '
Write-Ok "Display: $size"
$df = (Invoke-Box shell df /data) | Select-Object -Last 1
$availKB = [long](($df -split '\s+')[3])
if ($availKB -lt 200MB / 1KB) { Write-Fail "Less than 200 MB free on the TV."; $fails++ } else { Write-Ok ("{0:N1} GB free on the TV" -f ($availKB / 1MB)) }
$a11y = "$(Invoke-Box shell settings get secure enabled_accessibility_services)".Trim()
if ($a11y -and $a11y -ne 'null' -and $a11y -notmatch 'com.home.tvlauncher') { Write-Warn "Other accessibility services are on ($a11y). They're kept; just be aware." }
$loc = "$(Invoke-Box shell settings get secure location_mode)".Trim()
if ($loc -eq '0') { Write-Warn "Location is off on the TV - weather will need a fixed city (-City)." } else { Write-Ok "Location is on (weather can follow the TV)" }
$tvHome = "$(Invoke-Box shell pm list packages com.home.tvlauncher)"
if ($tvHome -match 'com.home.tvlauncher') { Write-Ok "M-o-nAr-c-h is already installed (setup will update it)" }

# 5. Control of the TV (things that went wrong for others)
Write-Step "4. Keeping control of the TV"
$usbAdb = "$(Invoke-Box shell settings get global adb_enabled)".Trim()
if ($usbAdb -eq '1') {
    Write-Warn "USB debugging is ON. On some boxes this switches the USB port away from mice/keyboards. If you control the TV with a USB mouse, keep a remote or phone remote at hand."
}
Write-Warn "Have a working remote (TV remote or the Google TV phone app) before changing anything. Without one you can't answer popups on the TV."
$backup = Find-VerifiedBackup $id
if ($backup) { Write-Ok "A verified backup of this TV already exists: $($backup.folder)" } else { Write-Warn "No backup of this TV yet - run backup.ps1 next." }

Write-Host ""
if ($fails) { Write-Fail "$fails check(s) failed. Fix them before backing up or installing."; exit 1 }
Write-Ok "All checks passed. Next: backup.ps1 -Device $($script:Device)"
exit 0
