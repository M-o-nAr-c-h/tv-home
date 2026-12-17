# M-o-nAr-c-h

An ad-free home screen for Android TV and Google TV boxes and TVs.

> **Final version: there may be no more updates.** 1.0 is the last release of M-o-nAr-c-h. No further versions,
> fixes or updates are planned, and this repository may never be updated again. The app keeps working as it is,
> and the app, the kit and this page stay available.

![M-o-nAr-c-h](screenshot.png)

Nine looks. Switch any time **on the TV**: press **Up** from your apps to the buttons at the top (twice if a
Continue watching row is showing),
open **Settings** (the gear), pick a look and press OK. (Or use `-Theme`, see *Customising*.)

**Top Shelf** (`appletv`, recommended)
- The top of the screen is a shelf that fills with the highlighted app's colour and its name
- Two rows of wide app tiles below; the highlighted tile grows, tilts toward your last press and
  a white sheen sweeps across it
- A small clock and the essentials in a frosted pill, top right

**Glass** (`glass`)
- Full-screen landscape photo that changes every 15 minutes (8 included)
- Clock, date and current weather in the top-left corner
- Frosted-glass dock of your apps along the bottom, as clean white logos

Six more, every app reachable with the remote in each:

| Look | Id | In short |
|---|---|---|
| **Dock** | `dock` | Your photo full screen, a big clock, all apps in one frosted dock at the bottom |
| **Minimal** | `minimal` | A huge thin clock over a darkened photo; apps as plain words |
| **Cinema** | `spotlight` | A cinema frame: black bars top and bottom, the day's wallpaper washed in the highlighted app's colour behind its name, and a row that turns like a carousel |
| **Sidebar** | `sidebar` | Clock, your sources and the app list in a frosted side panel, a big preview of the chosen app |
| **Big Tiles** | `big` | Your photo full screen, a big clock, one row of large app tiles and a "Consoles" row for HDMI inputs with something plugged in |
| **Expressive+** | `expressive` | Google's "Material 3 Expressive" style: colours taken from your photo, a big card for the highlighted app, and tiles that change shape when highlighted; the bar at the top opens into tabs (Home, Apps, Inputs) |
| **Slate** | `slate` | Dark slate with a terracotta accent: a glass card shows the highlighted app over your photo, with "Your apps" and "More apps" rows below |

The **Settings** button opens **M-o-nAr-c-h Settings**: the Themes screen, plus *Android settings* for the
TV's own settings.

All looks:
- The Home button on your remote opens M-o-nAr-c-h
- **Essentials:** Search, Inputs, All apps, Wi-Fi and Settings sit top right (in Minimal as a line of
  words; in Expressive+ as Home, Apps and Inputs tabs, then Search, Wi-Fi and Settings).
  One press of **Up** from your first row of apps reaches them (when a Continue watching row sits above
  your apps, Up goes to it first and a second Up reaches the buttons); **Down** or **Back** returns to
  where you came from. Search opens Google TV's search with its keyboard (left out on boxes that
  don't have it), and Wi-Fi shows an amber dot while the TV has no internet
- **Volume bar:** a slim bar on the right edge in the look's colour, instead of the TV's own
- **Sources:** the remote's Input button opens the look's own Inputs screen (each look has its own design;
  Settings > Sources can pick another): M-o-nAr-c-h, the TV tuner and every HDMI port (a green dot shows a device that's switched on; empty ports are dimmed)
- **Quick panel:** the remote's Settings button opens the app's own panel, with shortcuts to Picture,
  Sound, Sources, Wi-Fi, Remotes & Bluetooth, Game mode, Energy saving, Screensaver, the looks and all
  settings. Press Settings **again** for Google TV's own panel (notifications, account)
- **App menu:** hold **OK** on any app for **Uninstall**, **Hide from home** and **App info**.
  Uninstall always asks for your OK first (Android's own confirmation). Built-in apps that can't be
  removed can still be hidden (in Glass, hiding takes the app out of the dock). Hidden apps stay
  in **All apps** (the grid button among the essentials), where holding OK
  offers **Show on home**
- A matching screensaver: the same photos, slowly zooming and fading, with a large clock, date and
  weather kept well away from the screen edges (so TVs that crop the picture don't cut them off)
- It keeps itself switched on after restarts and app updates
- Small (under 1 MB), no account, no ads, no tracking

Nothing on the box is deleted. Your normal home screen stays installed underneath and comes back as
soon as M-o-nAr-c-h is switched off or uninstalled.

## M-o-nAr-c-h 1.0 (final version)

1.0 is the only release, and the last. Running `setup.ps1` with this kit over an earlier M-o-nAr-c-h updates it
in place and keeps your settings, look, notes, to-dos and wallpapers. No newer version is planned, so there may
never be another update.

## More features

- **Continue watching (every look but Minimal):** a row in each look's free space (in Big Tiles the last row,
  under Consoles) with the shows and films apps put on Android TV's "Watch Next" list, newest first, with the
  app's picture and how far you got. Only shows with a picture are listed: one whose app gave none, or whose
  picture won't load, is left out and the next show takes its place (a picture that failed is tried again after
  5 minutes, for about an hour, while the home screen is showing). OK carries on in that app. It needs Android's **TV listings** permission: the setup kit allows it,
  or choose **Continue watching** in Settings. It holds what apps still publish on the TV itself; some apps only
  tell Google's own home screen, so it can be shorter than Google's row. Minimal has no row.
- **Sources settings:** Settings > Sources lets you rename each input, pick its icon, set the order and hide
  the ones you don't use; the Inputs screen, the Sources widget and the Consoles row follow it.
  **Inputs screen style** there lets the Inputs screen use any look's design, or match the home look (the default).
- **Notes for the family:** Settings > Notes shows an address and a 6-digit code. Open it on a phone on the same
  Wi-Fi to write, edit or delete short notes, and the newest one shows on the home screen. The link only runs while
  that page is open (15 minutes at most, and it stops after 5 wrong codes; back on the page within 5
  minutes, it keeps the same code). Each look can switch the note off.
- **To-do list:** Settings > To-do works like Notes: add items from a phone (with an optional "for" name), tick
  them off on the phone or on the TV. The home card shows notes and to-dos together, in each look's own design;
  ticked items are crossed out and cleared the next day. The card only shows where it fits and hides itself if it
  would cover anything.
- **Settings from a phone:** the same page ("M-o-nAr-c-h on your phone") has a Settings tab. Pick one of the 9
  looks, set the weather town and Celsius or Fahrenheit, choose favourite apps and their order or hide apps, and
  rename, hide or reorder the TV's inputs. Each change is saved on the TV straight away; anything the TV doesn't
  recognise is refused and nothing changes.
- **Backup and restore from a phone:** the page's Backup tab saves one file with your M-o-nAr-c-h settings (look,
  apps, inputs, town), notes and to-dos, and can put them back on this or another TV. A file sent back from the phone is only checked; the TV then asks
  "Restore a backup from a phone?" with its date and counts, and puts it back only after a yes there. Photos
  aren't included, and push, remote-button and debugging settings stay as each TV has them. The TV keeps dated
  copies of what it had before a restore.
- **Push from anywhere (optional):** switch on **ntfy push** in Settings > Notes or To-do and subscribe to the
  address it shows in the free ntfy app. Send `todo: buy milk`, `done: milk`, or anything else for a note; the title
  is who it's from or for. A short notice shows on the home screen only, never over apps or video. Switching off and
  on again makes a new address. Anyone with the address can send, so share it only with the family.
- **Speak a note or to-do:** Settings > Notes and To-do have a **Speak** item that uses the TV's own Google voice
  input, so a note or item can be added without a phone. It only shows on TVs that have voice input.
- **Update check:** once a day M-o-nAr-c-h looks at the latest release on GitHub, and **Settings > Updates** shows
  your version and the newest one, with **Check now**. 1.0 is the final version, so it will show that you're up
  to date. (If a newer release ever appeared, installing it would check it is exactly the released file, the same
  app, newer and signed with the same key, and Android would ask you to confirm.)
- **Optional widget:** Expressive+ can show one app widget from another app on its hero card (config `widget`).
- **Start-up screen:** when the TV comes out of standby from the home screen, and once after a restart, a black screen shows
  "M-o-nAr-c-h" with a thin line in your look's colour. It stays at least 1.5 seconds, then fades out as soon as the
  home screen is ready (4 seconds at most), or goes at once if an input or app comes up. It also hides Google's
  home, which some TVs show for a second or two on switch-on. `"splash": false` in `config.json` gives a plain
  black screen instead (see *Customising*).
- **Home-button helper:** if you switch it off in Settings > System > Accessibility, it stays off until the TV
  restarts; M-o-nAr-c-h turns it back on only at start-up. To keep it off for good, run `restore.ps1` with a
  backup that had it off, or uninstall M-o-nAr-c-h.
- **A look that fails is tried again:** if your chosen look can't be drawn, Glass shows for now, but your choice is
  kept and tried again the next time M-o-nAr-c-h starts (or as soon as you pick a look).

## The order: check → back up → install

Setting up always goes in this order, and the scripts enforce it:

1. **`check.ps1`** - safety checks. Changes nothing.
2. **`backup.ps1`** - backs up the TV and verifies the backup. Changes nothing on the TV.
3. **`setup.ps1`** - installs M-o-nAr-c-h. **Refuses to run until a verified backup of that TV exists.**

**No PC?** `PHONE-SETUP.md` does the setup with an Android phone and the remote instead. It skips the
backup, so the PC way above is the safer one.

**Using an AI agent?** Give it `AGENT-SETUP.md` ("Read AGENT-SETUP.md and follow it"). It runs the
same three steps, stops for your OK after each one, and never uploads or deletes anything without asking.

## What's in this kit

| File | What it is |
|---|---|
| `M-o-nAr-c-h-<version>.apk` | The M-o-nAr-c-h app (home screen in nine looks + screensaver), for example `M-o-nAr-c-h-X.Y.Z.apk`, the version on the release page |
| `check.ps1` | Step 1: safety checks (network, TV model, Android version, free space, control of the TV) |
| `backup.ps1` | Step 2: backup into `Documents\M-o-nAr-c-h backups\`, verified file by file. `-Full` for everything; `-VerifyOnly` re-checks an old backup |
| `setup.ps1` | Step 3: installs M-o-nAr-c-h and switches everything on. Safe to run again any time |
| `uninstall.ps1` | Switches everything off, puts the previous screensaver back and removes M-o-nAr-c-h |
| `restore.ps1` | Puts the Home-button helper, screensaver and Wireless debugging request back as a backup recorded them, asking before each change (`-WhatIf` only lists). It re-checks the backup first and refuses another TV's unless run with `-OtherTv`. The check finds damaged or cut-short files, not a backup someone changed on purpose (there is no signature), so keep backups where only you can change them. `-Yes` skips the questions |
| `common.ps1` | Shared code the scripts use (not run on its own) |
| `apk-sha256.txt` | SHA-256 of the official APK (1.0); `setup.ps1` installs only an APK listed here (or on GitHub) |
| `AGENT-SETUP.md` | Step-by-step brief for an AI agent, with a pass/fail gate per step |
| `PHONE-SETUP.md` | Setting up with an Android phone instead of a PC (no backup step) |
| `config.example.json` | Starting settings (apps in the dock, weather, etc.) |
| `fonts-OFL.txt` | The licence (SIL Open Font License 1.1) for the three fonts built into the app |
| `wallpapers\` | 8 landscape pictures made for M-o-nAr-c-h + `CREDITS.txt` |
| `screenshot.png` | What it looks like |
| `social-preview.png` | A ready-made picture for sharing M-o-nAr-c-h (1280×640, the size GitHub and chat apps use for link previews) |
| `README.md` | This guide |

---

## What you need

- An **Android TV or Google TV** box, stick or TV running **Android 9 or newer**
  (Chromecast with Google TV, Xiaomi Mi Box / TV Box S, Nvidia Shield, Sony/TCL/Philips Google TV, etc.)
  Tested so far on a TCL Google TV (Android 14) and a Xiaomi TV Box S 3rd gen (Android 14); the others
  should work the same way but haven't been tried yet.
- A **Windows PC** (Windows 10 or 11) on the **same Wi-Fi** as the box. The scripts are PowerShell,
  so they don't run on a Mac or Linux as they are.
- A way to click on the TV: its remote, or the **Google TV app** on a phone as a remote
- About 10 minutes

> **Fire TV** (Amazon) is not supported: M-o-nAr-c-h installs and opens, but the Home button keeps going
> to Amazon's home screen.

## Before you start

- **Make sure you can control the TV** with its remote or the Google TV phone app. You'll need to
  answer popups on the TV. (On some boxes, turning on *USB debugging* stops a USB mouse working.)
- **Know your passwords** for your Google account and streaming apps. The backup can't save
  logins; you'd need them after a factory reset.
- **Turn on location** if you want the weather to follow the box: **Settings → Privacy → Location**
  (or **Settings → Location**) → on. Without it, use a fixed city (`-City`, see *Customising*).
- **Free space on the PC:** a backup is usually 1-3 GB.

---

## Step 0 - Turn on developer options on the box

1. On the TV: **Settings → System → About** (on some boxes: **Settings → Device Preferences → About**).
2. Scroll to **Android TV OS build** (or **Build**) and click it **7 times** until it says
   "You are now a developer".
3. Go back to **Settings → System → Developer options** (or **Device Preferences → Developer options**).
4. Turn on **Wireless debugging**. If you only see **USB debugging** / **Network debugging**, turn those on.
5. Open **Wireless debugging** and note the **IP address & port** it shows, e.g. `192.168.1.50:41234`.
   (Older boxes with *Network debugging* use port `5555`, e.g. `192.168.1.50:5555`.)

## Step 1 - Safety checks

1. Unzip this kit to a folder, e.g. your Desktop.
2. Open **PowerShell** in that folder (Shift + right-click inside the folder → *Open PowerShell window here*).
3. Run, with the address from Step 0:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\check.ps1 -Device 192.168.1.50:5555
   ```

   Don't know the address? Run it without `-Device` and it lists the Google/Android TVs on your Wi-Fi.
4. On the TV, approve the popups:
   - **"Allow wireless debugging on this network?"** (newer boxes, shown once per Wi-Fi network):
     tick **Always allow on this network** and choose **Allow**.
   - **"Allow debugging?"**: tick **Always allow from this computer** and choose **OK**.

It checks the PC (PowerShell, network, free space, `adb`), the connection, the TV (model, Android 9+,
not a Fire TV, free space, location) and warns about anything that could leave you unable to control
the TV. It changes nothing. Fix anything marked **FAIL** before going on.

If Google's `adb` tool isn't on the PC, it offers to install it (about 15 MB, from Google, via winget).
Add `-InstallAdb` to agree in advance (needed when an AI agent runs the scripts, since nobody can
answer the question there).

**"Pair device with pairing code" boxes** (most newer Google TV devices): if connecting fails, on the
TV open **Wireless debugging → Pair device with pairing code**. It shows a pairing address and a
6-digit code. Add them, with your own numbers (this works for all three scripts):

```powershell
powershell -ExecutionPolicy Bypass -File .\check.ps1 -PairAddress 192.168.1.50:37123 -PairCode 482913 -Device 192.168.1.50:41234
```

(`-Device` is the address on the main Wireless debugging screen, not the pairing one.)

## Step 2 - Back up the TV

```powershell
powershell -ExecutionPolicy Bypass -File .\backup.ps1 -Device 192.168.1.50:5555 -Zip
```

This saves into `Documents\M-o-nAr-c-h backups\<model>-<date>\` (and a `.zip` of it), outside the kit folder:

- system info and **all settings** (without the TV's serial number and Android ID),
- the **list of apps**,
- M-o-nAr-c-h's own files (settings, notes, wallpapers), if it is already installed,
- a **manifest** with every file's size and SHA-256 fingerprint.

Add `-Full` for the complete backup of earlier kits: also the install files of **every app** you installed or
updated, the TV's whole **shared storage** and a screenshot (often a gigabyte or more).

Then it **verifies** the backup against what the TV had. It ends with *"Backup saved and verified"* only
if every file arrived complete. A few protected app files usually can't be copied; they're listed in
the backup's `README.md`, and that's normal. Nothing on the TV is changed.

**Not in any backup:** app logins, watch history, Google account and Wi-Fi passwords. Android doesn't
let a computer copy these from a TV that isn't rooted.

**Keep a copy somewhere else** (your cloud drive or a USB stick): copy the `.zip`. With `-Zip` the zip
is checked against the backup too.

**The backups folder is private.** It holds your TV's settings and app list. Never share it. If OneDrive
backs up your Documents folder, the backup is copied to OneDrive too; move it elsewhere if you don't want that. Backups made by
older kits are in the kit's own `backups` folder; they still count, but don't pass on a kit folder that
has one: share only the kit's own files (or the original kit zip).

To re-check an old backup later (it fails if any file was changed or lost):

```powershell
powershell -ExecutionPolicy Bypass -File .\backup.ps1 -VerifyOnly -BackupDir "<backup folder>"
```

## Step 3 - Install M-o-nAr-c-h

```powershell
powershell -ExecutionPolicy Bypass -File .\setup.ps1 -Device 192.168.1.50:5555
```

It first asks, one at a time, whether M-o-nAr-c-h may use the TV's **location** (for the weather) and **TV listings**
(for Continue watching). Only a clear yes allows one: Enter, or no clear answer, leaves it off. One allowed by an
earlier install is left on, and setup says so. `-Yes` answers yes to both without asking, `-NoExtraPermissions` no.

Then it looks for a verified backup of **this** TV (matched by serial number, or by Android's
device ID when the serial can't be read; backups keep only a one-way fingerprint of each) and checks every file in it again. It stops, changing nothing, if
there isn't one or a file is missing or changed. (`-SkipBackup` installs anyway; not recommended.)

Then it checks that the APK is an official release before it connects to the TV: its SHA-256 must be the
one `apk-sha256.txt` lists for that file name (1.0), or the one GitHub publishes for that release (this
needs the internet). A damaged, renamed or changed file is refused and
nothing is changed. Your own build: add `-AllowUnofficialApk`. The list is only as trustworthy as where you
got the kit, so download the kit and the APK from the GitHub releases page or a person you trust.

When it says **Done**, M-o-nAr-c-h is on the TV. Press **Home** on the remote to check, also twice quickly
and from inside an app.

## Updating M-o-nAr-c-h

1.0 is the final version: there is nothing newer to install, and there may never be another update.

If the TV has an older M-o-nAr-c-h, bring it up to 1.0 with this kit: turn **Wireless
debugging** on (Step 0) if it's off, then run `setup.ps1` again with the same `-Device`. **Settings > Updates** on
the TV won't offer it: an older copy's number looks higher than 1.0, so it says it's up to date. Use the kit.

Your existing backup still counts as long as the TV's own system hasn't been updated since, so there's no
need to back up again. Settings, notes, to-dos and wallpapers are kept.

## After a system update

Big system (firmware) updates can switch things back to the box's normal home screen or screensaver.
M-o-nAr-c-h repairs most of this itself the next time the TV starts, but if the old home screen keeps coming back:

1. Turn **Wireless debugging** on again (Step 0). It is usually off after an update or restart.
2. Run the same three steps again: `check.ps1`, then `backup.ps1`, then `setup.ps1`. A backup from
   before the update doesn't count: `setup.ps1` wants one of the TV's current system version.
   `setup.ps1` reinstalls M-o-nAr-c-h only if needed, keeps your settings and wallpapers, and switches
   the Home button and screensaver back on.

---

## Customising

Run the setup again with options at any time - it keeps your existing settings and only changes what you ask:

| Option | What it does |
|---|---|
| `-City "London"` | Weather for a fixed city instead of the box's own location |
| `-City ""` | Back to the box's own location |
| `-KeepWirelessDebugging` | Turn Wireless debugging back on after restarts for the next 7 days; run it again for 7 more (see *Security* below) |
| `-Yes` / `-NoExtraPermissions` | Answer the location and TV listings question without being asked: allow both / leave both off |
| `-NoWirelessDebugging` | Stop doing that: Wireless debugging then switches off at the next restart. `uninstall.ps1` also switches it off, at the very end, if it was kept on |
| `-NoScreensaver` | Keep the box's own screensaver instead of the M-o-nAr-c-h one |
| `-AllowUnofficialApk` | Install an APK that isn't an official release (for example your own build), with a warning |
| `-Theme <id>` | Choose the look: `appletv`, `glass`, `dock`, `minimal`, `spotlight`, `sidebar`, `big`, `expressive` or `slate` (new installs use the one in `config.example.json`). Without `-Theme`, a look picked on the TV is kept. |

You can also switch screensavers on the TV: **Settings → System → Ambient mode / Screen saver**.

Other settings live in `config.json` on the box. Copying `config.example.json` over it replaces the
whole file: names and order of inputs, hidden apps, the ntfy push and anything else set on the TV or the
phone go back to the example's. To keep them, start from the TV's own file (save it as UTF-8, so a town
like Zürich keeps its letters):

```powershell
adb pull /sdcard/Android/data/com.home.tvlauncher/files/config.json .\config.json
notepad .\config.json
adb push .\config.json /sdcard/Android/data/com.home.tvlauncher/files/config.json
```

For the look, apps, inputs and weather town, the phone page's **Settings** tab is easier and changes only
what you touch.

| Setting | Meaning |
|---|---|
| `theme` | One of the nine look ids above. A look picked on the TV wins until this value is changed. |
| `apps` | Your favourite apps, in order, by package name; apps that aren't installed are skipped. **Glass:** these are the dock. **All other looks:** these come first, then every other app alphabetically. |
| `hide` | Apps to leave off the home screen, by package name (e.g. the TV maker's own apps). In Glass they're left out of the dock. Holding OK on an app and choosing **Hide from home** adds it here. Hidden apps stay installed, are still listed in **All apps** (hold OK there and choose **Show on home** to bring one back), and still open from Settings or the remote. |
| `city` | Empty = use the box's location. Otherwise a city name. |
| `city_until` | Optional date `YYYY-MM-DD`: use `city` until then, then go back to the box's location (handy for holidays). |
| `units` | `celsius` or `fahrenheit` |
| `wallpaper_minutes` | How often the background photo changes |
| `keep_wireless_debugging` | `true` / `false`, see *Security* |
| `custom_volume` | `false` = the TV's own volume bar instead of the app's own (default `true`) |
| `custom_sources` | `false` = the TV's own Input panel instead of the app's own Sources strip (default `true`) |
| `sources` | your input names, icons, order and hidden inputs, written by Settings > Sources (`order`, `names`, `icons`, `hidden`, keyed by the TV's input ids, and `style`: the look the Inputs screen uses, e.g. `"dock"`; empty = match the home look). Easiest to change on the TV |
| `notes_off` | looks where the home-screen note is hidden, e.g. `["slate"]`, written by Settings > Notes. The notes themselves stay in `notes.json` on the TV |
| `push` | ntfy push, written by Settings > Notes: `{"server": "https://ntfy.sh", "topic": "…"}`, optionally with `"token": "tk_…"` (an ntfy access token) (default off). Keep the topic private: anyone who knows it can send to the TV. To-dos stay in `todo.json` on the TV |
| `widget` | an app widget to show on Expressive+'s hero card, as `"package/.Provider"` (default none). Allow it once with `adb shell appwidget grantbind --package com.home.tvlauncher` |
| `custom_settings` | `false` = Google TV's panel on the Settings button instead of the app's own (default `true`) |
| `splash` | `false` = a plain black screen on switch-on instead of the start-up screen, and none after a restart (default `true`) |

Changes show next time the home screen opens (press Home).

**Your own wallpapers:** copy any landscape photos (ideally 1920×1080 JPG) into the `wallpapers`
folder and run the setup again, or push them directly:

```powershell
adb push .\my-photo.jpg /sdcard/Android/data/com.home.tvlauncher/files/wallpapers/
```

**Finding an app's package name:** on the PC run `adb shell pm list packages -3`, or look at the
app's Google Play web page: it's the `id=` part of the address.

---

## Removing M-o-nAr-c-h

```powershell
powershell -ExecutionPolicy Bypass -File .\uninstall.ps1 -Device 192.168.1.50:5555
```

The script first saves the TV's `config.json`, notes and to-dos to `saved\` in this folder, because
uninstalling deletes them from the TV. If a file is on the TV but can't be copied (or the copy has the wrong
size), it stops and changes nothing; `-Force` removes M-o-nAr-c-h anyway, losing that file. If the removal
itself fails, the script ends with an error. To keep them after a reinstall, push them back to
`/sdcard/Android/data/com.home.tvlauncher/files/`. On Android 9 and 10 the notes and to-dos are kept in
M-o-nAr-c-h's private storage (other apps can reach the shared folder there); the script reads them through
M-o-nAr-c-h's ADB-only export, and after a reinstall it takes pushed-back files in once. If you used `-KeepWirelessDebugging`, the script
switches Wireless debugging off as its very last step, so the PC's connection to the TV ends there.

Or on the TV: **Settings → Apps → M-o-nAr-c-h → Uninstall**. The normal home screen comes straight back.
This way your notes, to-dos and settings are deleted with the app, and the screensaver may need picking
again in **Settings → System → Ambient mode / Screen saver**.
You can also leave it installed and just switch it off: **Settings → System → Accessibility → M-o-nAr-c-h → Off**. That lasts
until the TV restarts: M-o-nAr-c-h then switches its Home-button helper back on. To keep it off after restarts too, run
`restore.ps1` with a backup from before M-o-nAr-c-h (it marks the helper to stay off until `setup.ps1` runs again), or uninstall.

---

## Not included: removing pre-installed apps ("debloating")

Many boxes come with pre-installed apps you may not want (ads, tracking, store apps). M-o-nAr-c-h does
**not** remove any of them, because the list is different for every brand and model, and removing
the wrong one can break the remote, Wi-Fi or updates. If you want to do it:

- Only remove apps you can name and are sure about, one at a time, checking the box after each.
- Use `adb shell pm uninstall --user 0 <package>`. This hides the app for your user only and can be
  undone with `adb shell cmd package install-existing <package>`, or by a factory reset.
- **Never** remove anything to do with the remote, Bluetooth, Wi-Fi, Google Play services, the
  keyboard, Settings, system UI, or updates.

---

## How it works (and why it needs these permissions)

Google TV doesn't let you pick a different home screen. M-o-nAr-c-h includes a small **accessibility
service** that catches the **Home** button and opens M-o-nAr-c-h instead. As a backup, if the box's own
home screen still comes to the front (for example at start-up), it switches straight back to M-o-nAr-c-h.
Android passes an accessibility service like this every key press and every "this window or item is now
in front" notice. M-o-nAr-c-h acts only on the Home, Settings, volume and Input keys and on *which window*
is in front (for example the TV's volume bar, Input panel or Google's Settings panel, so M-o-nAr-c-h can
show its own instead); every other key goes straight on, and nothing is recorded or kept. It cannot read
what is on screen (its setup asks Android not to give it window contents). The volume level comes from
Android's own volume notices. When the TV goes to standby on a home screen, it also puts a plain black
cover over the screen, so Google's home doesn't flash up when the TV is switched on again; the cover goes
as soon as M-o-nAr-c-h (or an input or app) is showing.

The setup grants three permissions that apps can't normally get:

- **Location (approximate)**: for the weather. The box works out its location from Wi-Fi; only
  coordinates rounded to about 1 km are sent to [Open-Meteo](https://open-meteo.com) (free, no account).
  With `-City` set, only the city name is sent and location isn't used.
- **TV listings**: so every look but Minimal can show "Continue watching" from the list apps publish on the TV.
  It only reads that list; nothing leaves the TV except fetching each item's picture from the address the app
  gave. If you'd rather not, turn it off under Android settings > Apps > M-o-nAr-c-h > Permissions.
- **Write secure settings**: so M-o-nAr-c-h can switch its Home-button service back on if Android
  turns it off (after restarts or updates). Without it, the Home button may stop opening M-o-nAr-c-h
  until you run the setup again. It is also what lets the `-KeepWirelessDebugging` opt-in switch
  Wireless debugging back on after a restart (only if you chose that, and only while Developer options
  is on).

Ordinary permissions granted by Android automatically: **run at startup**, so it can switch its Home-button
helper back on after a restart; **internet**, for the weather, the notes link to
your phone and (if you switch it on) ntfy push; **view network connections**, so the
Wi-Fi button can show a dot while the TV has no internet, and **ask to uninstall apps**, so the app menu
can open Android's own "uninstall this app?" screen. M-o-nAr-c-h can't remove anything by itself; you always
confirm on that screen. **Install apps** is off until you switch it on for M-o-nAr-c-h (Android asks the first
time you choose Settings > Updates > Install); it is used only to hand a checked M-o-nAr-c-h update to
Android, which then asks you to confirm.

## Security

- Leaving **Wireless debugging** on lets computers you have approved on the box control it over your
  Wi-Fi. That's useful for changes later, but it's an open door. By default M-o-nAr-c-h leaves it alone,
  so it switches itself off after restarts. Use `-KeepWirelessDebugging` only on a home network you
  trust; it lasts 7 days, then Wireless debugging is left to switch off again; `-NoWirelessDebugging` (or uninstalling) ends it again. To revoke approved computers: **Developer options → Revoke debugging authorisations**.
- When you're done setting up, you can turn **Developer options** off entirely. M-o-nAr-c-h keeps working.
- The **notes link** (Settings > Notes or To-do on the TV) is a small web page on your home Wi-Fi. It only
  runs while that Settings page is open (15 minutes at most), only answers devices on the same network,
  and needs the 6-digit code shown on the TV; five wrong codes close it (any device on the Wi-Fi
  can close it early that way; that reveals nothing, and you can open it again). It is plain `http`, so someone
  who can watch your Wi-Fi traffic could see the code and the notes while it's open: use it on your own
  home network only.
- A **backup file** from the notes link holds only your choices (look, apps, inputs, town, notes, to-dos).
  Restoring one never changes the TV's ntfy push, remote-button, widget or wireless-debugging settings, and
  the TV keeps dated copies of what it had before (the last three).
- The notes link's **Settings tab** can change only the look, the weather town and units, which apps come
  first or are hidden, and the inputs' names, order and hiding. It needs the same code, and the TV checks
  every value against what it really has (installed apps, known inputs) before saving.
- The **update check** asks GitHub once a day for the latest release; nothing about you or the TV is sent
  (GitHub sees the TV's internet address, as with any web request). An update installs only if it is exactly
  the file GitHub lists for the release, the same app, newer, and signed with the same key, and only after you
  confirm on Android's own screen.
- **ntfy push** (off unless you switch it on) uses the public server ntfy.sh. Anyone who knows your topic
  name can both send notes and to-dos to the TV **and read** what was sent, and ntfy.sh itself sees them.
  Keep the topic to your family, and don't send anything private through it. **New address** (Settings >
  Notes) makes a new topic at once; the old one stops working. With your own ntfy server, or a reserved topic,
  add an access token to `push` in config.json (`"token": "tk_..."`) so only its holders can read the topic.
  On Android 9 and 10 the push link moves into M-o-nAr-c-h's private storage the first time it starts, and a
  link added to config.json after that is ignored, so there a token can't be added later.
- `check.ps1` looks for TVs on your network: it pings every address in your PC's part of the network (the
  usual home layout of 254 addresses), asks each device that answers on the Cast port (8008) for its name,
  and checks whether the adb port (5555) is open. It only looks; it doesn't change anything. On a bigger or
  unusual network, give the TV's address with `-Device` instead.

## Troubleshooting

| Problem | Fix |
|---|---|
| "Could not connect" | Wireless debugging is off (it turns off after a restart) or the address/port changed. Check Step 0 again. Make sure the PC and box are on the same Wi-Fi, not a guest network. |
| Box not found at all | Some routers block devices from seeing each other ("AP/client isolation"). Turn that off in the router settings. |
| Home button still opens the old screen | Run the setup again. On Fire TV this can't work. Some TVs (e.g. TCL) block apps from starting in the background; setup allows "auto-start" for M-o-nAr-c-h where the TV has that switch. |
| The remote's Settings button panel flashes and closes | Run the setup again with this kit to update (an older version had this bug). |
| No photos, just a plain colour gradient | Run the setup again (it also fixes folder permissions so M-o-nAr-c-h can read its photos). |
| Too many of the TV maker's apps in the lower rows | Add their package names to `hide` in `config.json` (find them with `adb shell pm list packages <maker>`, e.g. `tcl`). |
| No weather | Location is off on the box (see *Before you start*), or no internet yet. Or use `-City "Your city"`. |
| Weather shows the wrong town | The box's Wi-Fi location can be off, e.g. when travelling with the box. Use `-City "Your city"`. |
| "running scripts is disabled on this system" | Start the script exactly as shown, with `powershell -ExecutionPolicy Bypass -File ...` |
| Edges of the picture are cut off (clock, buttons) | The TV is zooming ("overscan"). In the **TV's** picture settings set *Picture size / Aspect ratio* to **Just Scan**, **Screen Fit**, **Fit to screen** or **Full Pixel**. |
| setup.ps1 says "No verified backup" | Run `backup.ps1` for that TV first. If the backup check failed, run `backup.ps1` again. |
| Backup check failed | Usually a file the TV changed or refused mid-copy. Run `backup.ps1` again; protected files are listed and allowed. |
| A dock app is missing | It isn't installed on this box, or the package name in `config.json` is wrong. |

---

## Credits

- Wallpapers: made for M-o-nAr-c-h with AI image generation, and free to use under the same MIT licence
  as the rest of the kit (see `wallpapers\CREDITS.txt`).
- Top-bar icons: each look's set was drawn for M-o-nAr-c-h, under the same MIT licence.
- Weather: [Open-Meteo](https://open-meteo.com).
- App logos come from each app's own TV banner on your box. They belong to their owners.
