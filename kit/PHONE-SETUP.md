# Setting up M-o-nAr-c-h with a phone (no PC)

> M-o-nAr-c-h 1.0 is the final version: there may be no more updates.

This is the short way: an Android phone and the TV's remote, about 15 minutes. It does the same job as the
PC kit, with three differences:

- **No backup of the TV first.** The PC kit backs up the TV before it changes anything. M-o-nAr-c-h only adds
  itself, and uninstalling it puts the Home button back (see the end), but if you want that safety net, use
  the PC kit.
- **Photos are optional.** The home screen uses a built-in background until you add some (step 7).
- **Checked so far** only on one TCL Google TV: the step 5 commands run without errors, and after them
  opening M-o-nAr-c-h switches its Home-button helper on by itself (without the first command it doesn't).
  A full run on a TV that has never had M-o-nAr-c-h, and Bugjaeger's free version, are still to check.

You need:

- The TV and the phone on the **same Wi-Fi**.
- An **Android phone** with an app that can talk to the TV's debugging connection. This guide uses
  **Bugjaeger** (by sisik, on Google Play). Its free version limits some things: see the note in step 3.
  A free alternative is at the end (*Using Termux instead*).
- The file `M-o-nAr-c-h-<version>.apk` from the
  [latest release](https://github.com/M-o-nAr-c-h/tv-home/releases/latest), saved on the phone.
  This route doesn't check the file for you. The release page shows its SHA-256; with Termux (below) you
  can compare it: `sha256sum ~/storage/downloads/M-o-nAr-c-h-<version>.apk`.

## 1. Turn on developer options on the TV

Settings → System → About → move to **Android TV OS build** (or **Build**) and press OK on it seven times,
until it says you are a developer. Some TVs keep *About* under Settings → Device Preferences.

## 2. Turn on Wireless debugging

Settings → System → **Developer options** → **Wireless debugging** → on. Allow it on this network when the
TV asks. Then open **Wireless debugging** itself and choose **Pair device with pairing code**. Leave that
screen open: it shows an address with a port (like `192.168.1.50:37123`) and a 6-digit code.

**No Wireless debugging on your TV** (older Android TV)? Look for **Network debugging** or **ADB over
network** in Developer options instead and switch it on. Then skip the pairing in step 3 and connect to the
TV's address with port **5555** (like `192.168.1.50:5555`).

## 3. Connect the phone to the TV

In Bugjaeger, tap the **connect icon** at the top (next to the list of devices), then **Pair**. Type the
address, port and code from the TV's pairing screen. The phone now appears under *Paired devices* on the TV.

Then, on the TV, go back to the main **Wireless debugging** screen. It shows the TV's address with a
**different port** (like `192.168.1.50:41234`). In Bugjaeger tap the connect icon again, type that address
and port, and tap **Connect**. If the TV asks whether to allow debugging from this phone, allow it.

> **Note on Bugjaeger's free version:** Google Play lists "change port when connecting through Wi-Fi" as a
> Premium feature, and Wireless debugging never uses the usual port 5555. So if Bugjaeger won't connect, or
> won't let you type a port other than 5555, that needs **Bugjaeger Premium** (a one-off purchase), or use
> Termux instead (end of this guide). The free version also limits how many shell commands you can run in
> one session; if it stops you, close the shell and open it again.

## 4. Install M-o-nAr-c-h

In Bugjaeger, open the **Packages** tab, tap **+**, and pick the `M-o-nAr-c-h-<version>.apk` file on the phone.

(Or install it on the TV with the free **Downloader** app, allowing Downloader to install apps when the TV
asks. You still need the phone for step 5.)

## 5. Give M-o-nAr-c-h its permissions

In Bugjaeger, open the **Shell** and run these lines, one at a time. Don't type `adb` or `adb shell` in front:
the shell is already on the TV. Each prints nothing when it works.

The one that matters (it lets M-o-nAr-c-h switch its Home-button helper on, and back on if Android ever
switches it off):

```
pm grant com.home.tvlauncher android.permission.WRITE_SECURE_SETTINGS
```

For the weather to follow the TV's location (skip it to set a town instead, step 7):

```
pm grant com.home.tvlauncher android.permission.ACCESS_COARSE_LOCATION
```

**TCL TVs only** (TCL blocks apps from starting in the background unless allowed). On other TVs skip it; an
error from it there is harmless:

```
appops set com.home.tvlauncher AUTO_START allow
```

M-o-nAr-c-h's screensaver (optional; some Google TVs don't list other screensavers in their own menu):

```
settings put secure screensaver_components com.home.tvlauncher/com.home.tvlauncher.TvHomeDream
```

If your phone app lets you paste, all of it fits on one line (the `appops` part may print an error on a
TV that isn't a TCL; that's fine):

```
p=com.home.tvlauncher; pm grant $p android.permission.WRITE_SECURE_SETTINGS; pm grant $p android.permission.ACCESS_COARSE_LOCATION; appops set $p AUTO_START allow; settings put secure screensaver_components $p/$p.TvHomeDream
```

## 6. Open M-o-nAr-c-h once

On the TV, open **M-o-nAr-c-h** from the apps row (or Apps → **See all apps** → M-o-nAr-c-h). Opening it
switches on its Home-button helper: an accessibility service, which you'll find under Settings → System →
Accessibility as *M-o-nAr-c-h*. Then press **Home** on the remote: M-o-nAr-c-h should come up. Try it from
inside another app too.

If Home still goes to the TV's own home screen, open M-o-nAr-c-h once more, wait ten seconds and try again.
If it still doesn't, check the first line in step 5 ran without an error message.

## 7. Settings, town and photos

- **Look, apps, inputs and weather town:** on the TV open M-o-nAr-c-h's **Settings → Notes**. It shows an
  address and a code; open that address in the phone's browser and use the **Settings** tab. A phone setup
  starts in the **Glass** look (the PC kit starts in **Top Shelf**); pick another there or on the TV.
- **Continue watching** (every look but Minimal): M-o-nAr-c-h's **Settings → Continue watching**, then **Allow**.
- **Photos:** landscape pictures (ideally 1920×1080 JPG) go in
  `/sdcard/Android/data/com.home.tvlauncher/files/wallpapers/` on the TV. Ordinary phone file apps can't
  reach that folder; copy them with Bugjaeger's file screen (or `adb push` in Termux), then run this in the
  shell so M-o-nAr-c-h can read them:

  ```
  chmod -R a+rX /sdcard/Android/data/com.home.tvlauncher/files
  ```

## 8. Turn Wireless debugging off

Settings → System → Developer options → **Wireless debugging** → off. M-o-nAr-c-h keeps working. Leaving it on
lets any device you paired control the TV over your Wi-Fi. To forget the phone, use **Developer options →
Revoke debugging authorisations**. You can switch **Developer options** off entirely too.

If you installed with **Downloader**, take back its permission to install apps: Settings → Apps → Special app
access → **Install unknown apps** → Downloader → off (the names differ a little between TVs),
so it can't install other apps later.

## Updating and removing

- **Updating:** 1.0 is the final version and there may be no more updates, so M-o-nAr-c-h's
  **Settings → Updates** will show it is up to date. (It would find and install a newer release itself, with Android asking you to confirm.)
- **Removing:** Settings → Apps → **See all apps** → M-o-nAr-c-h → **Uninstall**. The Home button goes back to
  the TV's own home screen, and the Home-button helper is removed with it. Switch Developer options off
  if you like.

## Using Termux instead

Termux is a free, open-source terminal app with Google's own `adb` tool. It is more typing but has no
limits. Install Termux from [F-Droid](https://f-droid.org/packages/com.termux/) or its
[GitHub releases](https://github.com/termux/termux-app/releases) (the Google Play copy is out of date).
In Termux, with the APK in the phone's Download folder (replace the addresses, ports and code with the
ones your TV shows in steps 2 and 3, and `X.Y.Z` with the version in the APK's name):

```
termux-setup-storage
pkg install android-tools
adb pair 192.168.1.50:37123 482913
adb connect 192.168.1.50:41234
sha256sum ~/storage/downloads/M-o-nAr-c-h-X.Y.Z.apk
adb install ~/storage/downloads/M-o-nAr-c-h-X.Y.Z.apk
adb shell pm grant com.home.tvlauncher android.permission.WRITE_SECURE_SETTINGS
```

Only if you want the weather for the TV's own location, also run
`adb shell pm grant com.home.tvlauncher android.permission.ACCESS_COARSE_LOCATION`.

Only run `adb install` if the `sha256sum` line shows the same SHA-256 as the release page. On a TCL TV also
run `adb shell appops set com.home.tvlauncher AUTO_START allow`. Then carry on at step 6.
