# M-o-nAr-c-h

An ad-free home screen for Android TV and Google TV, with nine looks, its own volume bar, source
picker and quick-settings panel, and a matching screensaver. No account, no ads, no tracking.

> **Final version: there may be no more updates.** 1.0 is the last release of M-o-nAr-c-h. No further versions,
> fixes or updates are planned, and this repository may never be updated again. The app keeps working as it is,
> and the app, the kit and this page stay available.

![M-o-nAr-c-h: the Expressive+ look on a TV, with a Continue watching card in the spotlight under its title, and rows of app tiles](docs/social-preview.png)

## Install

1. Download `M-o-nAr-c-h-<version>.apk` from the [latest release](../../releases/latest).
2. Put it in the [`kit`](kit) folder.
3. Follow [`kit/README.md`](kit/README.md): **check → back up → install**. The scripts run from a
   Windows PC over adb, and won't install until a verified backup of the TV exists.

Using an AI agent? Give it [`kit/AGENT-SETUP.md`](kit/AGENT-SETUP.md).

No PC? [`kit/PHONE-SETUP.md`](kit/PHONE-SETUP.md) does it with an Android phone and the remote (no backup of
the TV first).

## M-o-nAr-c-h 1.0 (final version)

1.0 is the only release here, and the last. Installing it over an earlier M-o-nAr-c-h keeps your settings,
look, notes, to-dos and wallpapers. No newer version is planned, so there may never be another update.

## What it does

- **Nine looks**: Top Shelf, Glass, Dock, Minimal, Cinema, Sidebar, Big Tiles, Expressive+
  (Google's Material 3 Expressive style) and Slate. Switch looks on the TV from Settings.
- **Essentials** in every look: Search, Inputs, All apps, Wi-Fi and Settings, one press of Up from your
  apps (when a Continue watching row sits above them, Up goes to it first and a second Up reaches the
  buttons; Down goes back to where you came from).
- **Home button** opens M-o-nAr-c-h (through a small accessibility service; Google TV doesn't let you pick
  a home screen otherwise).
- **Volume bar**, **Inputs** screen in the look's own design (Input button) and **quick panel** (Settings button) in the look's
  colour, in place of the TV's own. Each can be switched off in `config.json`.
- **App menu**: hold OK on any app to uninstall it (Android asks to confirm), hide it from home
  (in Glass, from the dock), or open its App info. Hidden apps stay installed and listed in All apps, where
  **Show on home** brings them back.
- **Screensaver** with the same photos, a clock and the weather (Open-Meteo, no account).
- **Start-up screen** on switch-on (when the TV was left on the home screen) and after a restart: "M-o-nAr-c-h" in your look's colour, for at least 1.5 seconds
  while the home screen gets ready (`"splash": false` in `config.json` switches it off).
- **Continue watching** in every look but Minimal: the shows apps put on Android TV's "Watch Next" list, each
  with its picture and how far you got (a show without a picture is left out). Needs the TV listings permission.
- **Notes and to-dos for the family**, written from a phone on the same Wi-Fi (with a 6-digit code), by voice
  (Speak) or through optional ntfy push. The same phone page changes settings and backs up or restores them.
- **Sources settings**: rename, reorder or hide the TV's inputs and pick the Inputs screen's style.
- **Update check** in Settings > Updates. 1.0 is the final version, so it shows you're up to date.

The [kit guide](kit/README.md) describes every feature in full.

## Build from source

Needs Windows PowerShell, a JDK 17 (found through `JAVA_HOME`, or a Microsoft JDK 17 in `C:\Program Files\Microsoft`),
and the Android SDK with `build-tools;34.0.0` and `platforms;android-34` (in `ANDROID_HOME`, or
`%LOCALAPPDATA%\Android\Sdk`). No Gradle.

The very first build makes a signing key, so it needs a password and `-NewKey`:

```powershell
New-Item -ItemType Directory -Force "$env:USERPROFILE\.monarch" | Out-Null
Set-Content -NoNewline "$env:USERPROFILE\.monarch\signing.pass" (Read-Host "New signing password")
powershell -ExecutionPolicy Bypass -File .\build.ps1 -NewKey
```

Later builds:

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

The APK lands in `build\M-o-nAr-c-h.apk`. To hand it to the kit, rename it `M-o-nAr-c-h-<version>.apk`
(for example `M-o-nAr-c-h-X.Y.Z.apk`) and put it in `kit\`, replacing any older
`M-o-nAr-c-h-*.apk` there, and run `setup.ps1` with `-AllowUnofficialApk` (it installs only official
releases otherwise). Signing needs a password: set `MONARCH_KEY_PASS`, or put it on one line in
`%USERPROFILE%\.monarch\signing.pass`. The very first build needs `-NewKey` to create a signing key
(`debug.keystore`); after that `build.ps1` never makes a new one by itself. Keep the key and its password
(also a copy offline) to install updates over an earlier build, and never commit either.

If you fork it and make your own release, raise `code` and `name` in `version.properties` (`build.ps1` reads both), and tag the release
`v<name>` with the APK attached as `M-o-nAr-c-h-<name>.apk`: Settings > Updates compares the
tag with the installed version name, and Android only installs a higher version code. Before tagging, add
the APK's SHA-256 and file name to `kit/apk-sha256.txt`, so the kit accepts it without asking GitHub.

## Layout

| Path | What |
|---|---|
| `src/`, `res/`, `AndroidManifest.xml` | The app (plain Java, Android 9+) |
| `build.ps1` | Build script (aapt2, javac, d8, apksigner) |
| `version.properties` | The version code and name `build.ps1` builds with |
| `tests/` | Logic tests (`run-tests.ps1`), kit tests (`kit-tests.ps1`) and the published-release check (`release-check.ps1`) |
| `kit/` | Setup scripts, user guide, agent brief, 8 wallpapers, a screenshot and the social preview image |
| `docs/` | How it is tested (`TESTING.md`), design notes kept as history (the Expressive look, the essentials bar, the app menu and tiles, a map of one Google TV's system screens), the font licence and the social preview image |
| `.github/` | Bug report form, pull request checklist, and the build, CodeQL and release-check workflows |

## Contributing

M-o-nAr-c-h is complete (1.0 is the final version) and this repository may never be updated again, so new
ideas won't be built and bug reports may not lead to a fix. See [CONTRIBUTING.md](CONTRIBUTING.md). Please report security problems
privately as described in [SECURITY.md](SECURITY.md). Everyone taking part follows the
[code of conduct](CODE_OF_CONDUCT.md).

## Licence

Everything here, the code and the wallpapers, is under the [MIT Licence](LICENSE), except the three bundled fonts in `res/font` (Inter, DM Serif Display, Roboto Flex), which are under the SIL Open Font License 1.1: see [`docs/fonts-OFL.txt`](docs/fonts-OFL.txt). App names and logos in the screenshots and look previews belong to their owners. The wallpapers were made for M-o-nAr-c-h with AI image generation; see [`kit/wallpapers/CREDITS.txt`](kit/wallpapers/CREDITS.txt).
