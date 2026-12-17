# Security policy

## Supported versions

1.0 is the final version of M-o-nAr-c-h. No further releases are planned, and this repository may never be
updated again. Please use it (from the
[Releases](https://github.com/M-o-nAr-c-h/tv-home/releases) page) before reporting. Reports are still read, but
a fix is not promised.

## Reporting a problem

Please don't open a public issue for a security problem. Use GitHub's private reporting instead:
**Security → Report a vulnerability** on this repository. Only the maintainer can see the report.

Useful details:

- TV model and Android version
- M-o-nAr-c-h version (Android Settings → Apps → M-o-nAr-c-h shows it)
- what an attacker could do, and the steps to show it

Reports are read, but as the project is complete there may be no reply and no fix. You may publish your
report after 90 days, with credit to you.

## What counts

M-o-nAr-c-h has an accessibility service (it catches the Home button) and can ask Android to
uninstall apps. Problems in either of those, or anything that lets another app or a network
device change M-o-nAr-c-h's settings, are in scope. The setup scripts in `kit/` run over ADB on
your own network and are in scope too, as are the notes link (a small web server on the home
network while Settings > Notes or To-do is open, including its backup, restore and Settings tab), ntfy push (notes and to-dos fetched from
ntfy.sh), the update check (reads the latest release from GitHub) and the black wake cover
the accessibility service draws over the screen at standby.

If the accessibility service is switched off in the TV's Settings, M-o-nAr-c-h leaves it off until the TV next
starts (an M-o-nAr-c-h update doesn't change that), then switches it back on itself, using the secure-settings permission the
kit grants. `restore.ps1` can mark it to stay off across restarts; uninstalling removes it.

## Where the family's data is kept

M-o-nAr-c-h's settings file (`config.json`: look, town, app order, hidden apps) and wallpapers are in the app's
folder on shared storage, so the setup kit can write them over ADB. From Android 11 that folder is closed to
other apps. On Android 9 and 10 any app with storage permission can read and change it, so there the notes,
to-dos, the ntfy push link and the before-restore copies are kept in the app's private storage instead (moved
there once, then deleted from the shared folder), and the push link and the Wireless-debugging opt-in in
`config.json` are ignored. The ntfy push link may hold an access token: the app leaves it out of the backups it makes
(the phone's Backup tab and the before-restore copies), and the push feed never follows a redirect, so the token goes only to the server set up. The kit's
`backup.ps1` copies `config.json` as it is, token included, and so does the copy `uninstall.ps1` keeps, so those
folders stay private. `restore.ps1` re-checks a backup's file hashes and that it is from the same TV, which finds
damage, not a deliberate edit: the manifest isn't signed, so a backup is only as safe as the folder it is kept in. The kit's `uninstall.ps1` saves the notes and to-dos through a read-only export
that needs `android.permission.DUMP`, which the ADB shell has and normal apps can't get (system apps built
into the TV can hold it). On Android 9 and 10 another app could still change the look, town or app list in
`config.json`, and before M-o-nAr-c-h first starts it could leave a notes or to-do file there to be taken in.

## The update check

Once a day (and from Settings > Updates) M-o-nAr-c-h reads `releases/latest` of this repository from
api.github.com. Nothing about the person or the TV is sent. Install downloads only from this repository's
release download links (20 MB at most), and hands the file to Android's installer only if its SHA-256
matches the digest GitHub lists for the asset, its package name is M-o-nAr-c-h's, its version code is
higher, and it is signed with the same key as the installed app. Android always asks the person to confirm.
The confirm screen is opened only while Settings > Updates is on screen, and only if it belongs to the
system.

Official releases are signed with one key. Its certificate's SHA-256 fingerprint is
`79:B8:14:29:63:1B:BF:B5:95:7F:76:29:AB:A8:45:9F:0C:1C:4B:78:A8:A8:D6:B8:91:20:1F:35:D1:98:65:71`
(check an APK with `apksigner verify --print-certs`). Each published release's APK is checked against it, and
against `kit/apk-sha256.txt`, by `.github/workflows/release-check.yml`. The kit's `setup.ps1` installs only an APK whose SHA-256
is listed in `kit/apk-sha256.txt` or published with the GitHub release, unless it is run with
`-AllowUnofficialApk` (for your own builds; it then warns and installs it).

## Continue watching

With Android's TV listings permission, every look but Minimal reads the Watch Next list that apps publish on the TV. An item is
shown only if its link opens an exported screen of the same, installed app that published it (no selector, no
other app, no file access passed on), and only if the app gave a picture for it. Its picture is fetched from the https address the app gave (named hosts
only, 4 MB and 20 seconds at most, kept in memory only) or from that same app's own content provider.

## The notes link's routes

The notes link listens on port 8790. It answers only devices on the local network, only for its own address
as Host, at most 3 phones at a time (6 more may wait; past that a connection is closed). Every `/api/` route needs the 6-digit code from the TV in the `X-Code` header;
five wrong codes switch the link off (a right code doesn't reset the count). A request body is read
only after the code has been checked. Any device on the same network can therefore also switch the link off
early, by sending wrong codes or requests without one. That only closes the link; it reveals nothing, and it
can be opened again on the TV. When Notes is covered (voice input, the screensaver) the link closes; if Notes is
back within 5 minutes it opens again with the same code, the same 15-minute end and the same wrong-code count.
Opening it by hand ("Switch the link on again") always gives a new code.

The link is plain HTTP: the code, notes and backups are not encrypted on the way, so anyone who can watch the
home Wi-Fi could read them. The TV says so next to the code ("Only on your own home Wi-Fi"). Because of that, a
backup sent from a phone is only checked at first: the TV then asks "Restore a backup from a phone?" with its
date and counts, "Don't restore" has the focus, and nothing is put back without a yes on the TV within 2
minutes. Only one such question waits at a time, and it is dropped when the link closes.

| Route | Does | Body limit |
|---|---|---|
| `/api/notes`, `/api/todo` | list, add, edit, delete and tick notes and to-dos | 4 KB |
| `/api/backup` (GET) | makes a backup file of your choices, notes and to-dos | 4 KB |
| `/api/restore` (POST) | checks a backup file and asks on the TV; GET says whether it was put back | 1 MB |
| `/api/settings` | GET returns the current look, apps, inputs and town; POST applies one change | 32 KB |

`/api/settings` accepts only its listed actions (`look`, `town`, `apps`, `inputs`) and checks every value:
the look must exist, the town is cleaned and cut to 60 characters, units must be `celsius` or `fahrenheit`,
apps must be installed on the TV (80 at most per list), and inputs must be ones the TV knows (32 at most),
with names cleaned and cut to 40 characters. Anything else gets a 400 and nothing is changed.

## Known limits (kept as they are)

These two are design limits of the final version, not bugs:

- **The phone link is plain HTTP**, as described above: use it only on your own home Wi-Fi.
- **Release APKs carry no build provenance.** They are built and signed on the maintainer's PC, not by GitHub,
  so there is no attestation that a given APK came from a given commit. What you can check: the APK's SHA-256
  is listed in [`kit/apk-sha256.txt`](kit/apk-sha256.txt) and on the release, and it is signed with the key
  whose certificate SHA-256 is `79b81429631bbfb5957f7629aba8459f0c1c4b78a8a8d6b891201f35d1986571`. The app's
  own updater only installs an APK signed with the same key as the app already on the TV.
