# Testing M-o-nAr-c-h

> M-o-nAr-c-h 1.0 is the final version and this repository may never be updated again; this page records how
> it was tested.

Two kinds of checks: automatic ones that run on every push, and a hands-on list for a real TV.

## Automatic

`build.ps1` then `tests\run-tests.ps1` (GitHub Actions runs both on every push and pull request, see
`.github/workflows/build.yml`). The logic checks run on a plain Java VM, so no TV or emulator is needed.
They cover:

- text cleaning for notes and to-dos (control and hidden characters, blank lines, length caps by character)
- "5 min ago" style times
- ticking a to-do by name from a phone ("done: milk"): exact match first, never a guess between several
- look names: every look has a name and a notes/to-do card setting, old names still work
- the phone link's code rules, the weather retry wait, size-limited line reading for the push feed, and the
  location provider per Android version
- a restore from the phone waits for a yes on the TV (the question expires, only one waits, only the TV's
  answer puts it back), Continue watching redraws on a new picture or link, and the push token is left out of
  backups and never sent on through a redirect

`tests\kit-tests.ps1` checks the kit in Windows PowerShell 5.1 (GitHub Actions runs it too): every kit script
parses and is plain ASCII, TV matching for backups, backup integrity, the APK hash check, reading TV
settings, `restore.ps1`'s re-check and same-TV rule, the Android 9/10 notes export in backups, and the
one-at-a-time permission questions in setup. It needs no TV; one check waits about 90 seconds for a connection that never comes.

The workflow also checks the built APK: `apksigner verify`, and that its version matches `version.properties`.

After a release is published, `.github/workflows/release-check.yml` runs `tests\release-check.ps1` (from `main`)
on its APK: signed only with the official key (its fingerprint is pinned in the script), listed in
`kit\apk-sha256.txt` at the release's tag, equal to the digest GitHub shows, the right version, and not
debuggable. It can also be run by hand for any release tag. It checks after publishing, so a bad release is
flagged, not stopped.

A second workflow, `.github/workflows/codeql.yml`, scans the Java code with CodeQL on every push and pull request to
`main` and once a week. The actions both workflows use are pinned to exact commits (not updated any more, as 1.0 is the
final version). Android Lint isn't run: it needs a Gradle project.

To be sure the checks can fail, break one on purpose (for example change `parts == 1` to `parts >= 1` in
`TodoStore.match`), run them, see the failure, and put it back.

Anything that draws on screen or talks to Android needs the TV list below.

## On a TV

Before: note the TV model and Android version, and back up `config.json`
(`/sdcard/Android/data/com.home.tvlauncher/files/`). Put it back afterwards.

### Every look

Do this for each look (Top Shelf, Glass, Dock, Minimal, Cinema, Sidebar, Big Tiles, Expressive+, Slate):

| Check | Pass when |
|---|---|
| Home button | M-o-nAr-c-h opens, not the TV's own home |
| Move around | every tile and button can be reached and shows clear focus |
| Long names | app names that are too long end in "..." and don't spill |
| App opens | picking a tile opens the app; Back returns home |
| Notes card | shows notes; can be switched off per look |
| To-do card | shows open items; ticking one works |
| Clock and weather | right time format (12/24 h as set) and town |
| Look picked on the phone's Settings tab | home switches to that look (TCL: Glass and Big Tiles checked) |

### Once per TV

| Check | Pass when |
|---|---|
| Switch-on after a long standby (30 min or more) | no flash of the TV's own home; the start-up screen, then M-o-nAr-c-h |
| Start-up screen | on switch-on and once after a restart: "M-o-nAr-c-h" with a line in the look's colour, at least 1.5 s, fades out when home is drawn (4 s at most), gone at once for an input or app; `"splash": false` gives plain black |
| Quick switch-off and on | M-o-nAr-c-h within about a second |
| Accessibility switched off in the TV's Settings | stays off after Home and after 15 minutes; back on after the TV restarts |
| Volume, Input and Settings buttons | M-o-nAr-c-h's own panels show (where the remote sends them) |
| Inputs screen | each source opens; renamed sources keep their names |
| Notes link from a phone | code works once; link stops after 15 minutes |
| Notes link after Speak or the screensaver | back on Notes within 5 minutes: the same code, and a connected phone carries on |
| Backup tab on the phone page | file saves; restoring a changed copy asks on the phone, then the TV asks ("Don't restore" focused); only Restore on the TV puts it back and it shows on Home; Don't restore, Back or 2 minutes without an answer change nothing; a non-backup file changes nothing |
| Notes link card | shows "Only on your own home Wi-Fi" under the code |
| Settings tab: town and units | new town and Celsius/Fahrenheit show in the weather (TCL: saved correctly; weather card not checked) |
| Settings tab: apps | favourites, their order (Up/Down) and hidden apps show on Home (TCL: checked) |
| Settings tab: inputs | renamed, hidden and reordered inputs show on the Inputs screen (TCL: saved correctly, a hidden right-to-left mark removed; Inputs screen not checked) |
| Settings tab: refusals | an unknown look, app, input or action gets an error and nothing changes (TCL: 6 refusals, file unchanged) |
| Look changes and memory | after several look changes (with a note on the card) and a forced clean-up, `dumpsys meminfo` shows Activities: 1 (TCL, debuggable copy: 8 changes, 1 left, native heap 36 MB; before the fix 6 after 4 changes) |
| Glass and screensaver photos | a look change or phone push shows Glass with its picture at once; screensaver photos fade without a stutter |
| Glass rebuild | with Glass on screen, a change from the phone shows without leaving Home (TCL: checked) |
| Continue watching (every look but Minimal) | with TV listings allowed: each look but Minimal shows the row in its own free space (Big Tiles: last, under Consoles), filled in the background without moving anything; pictures and progress; only shows with a picture; OK carries on in the app; moving down keeps every row on screen; without the permission there's no row and Settings offers "Continue watching" (TCL: checked) |
| Phone setup (kit/PHONE-SETUP.md) | without WRITE_SECURE_SETTINGS, opening M-o-nAr-c-h leaves the Home-button helper off; after the guide's step 5 lines it switches itself on, no crashed services (TCL: checked; fresh TV and Bugjaeger free: not checked) |
| Update check | Settings > Updates: Check now shows the newest release; "Update available" in the Settings menu only when newer; nothing on Home (TCL: checked) |
| Update install | Install asks to allow installing apps the first time, then Android asks to confirm; Cancel leaves the old version; Update installs and comes back to Home with the Home button still caught (TCL: checked with test releases) |
| Update refusals | a file that doesn't match the release, or is signed with another key, is not installed (TCL: checked with test releases) |
| ntfy push (if set up) | "todo: x" adds, "done: x" ticks, other text becomes a note |
| Speak (if the remote has a mic) | the spoken note appears |
| Broken config.json | Settings shows the amber "couldn't be read" notice; home still works |
| Reinstall over the top | settings, notes and to-dos are still there |

## Tested so far

| Device | Android | Result |
|---|---|---|
| TCL Google TV | 14 | "Every look" checked on a sample (long names in code only); once-per-TV except long-standby switch-on, Speak, and a click on the real Accessibility switch |
| Xiaomi TV Box S (3rd gen) | 14 | earlier versions only |
