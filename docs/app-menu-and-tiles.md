# Hold-OK app menu, Expressive tiles in Dock and Sidebar (design note, 13 Dec 2026)

> **Historical note.** Kept for reference as written at the time; M-o-nAr-c-h 1.0 is the final version and
> the app may differ in places. The README describes how it works now.

The menu's order is now: Hide from home (or Show on home), App info, Uninstall, Cancel.

## Goal
1. Remove or hide an app straight from the home screen, without Android settings.
2. Dock and Sidebar show each app the way Expressive does.

## Decisions (2026-12-13)
- Hold OK on an app → a small menu: **Uninstall**, **Hide from home**, **App info**, Cancel.
- Built-in apps that can't be removed: Uninstall is shown greyed out ("Built in, can't be removed"); Hide from home still works.
- Hidden apps can be brought back: they still show in **All apps**, where the menu offers **Show on home**.
- Expressive tile look goes to **Dock** and **Sidebar** only.

## Done means (pass/fail)
1. Holding OK on an app tile opens the menu in all 9 looks (Glass dock included). A short OK press still just opens the app.
2. The essentials (Search, Inputs, All apps, Wi-Fi, Settings) have no menu (holding OK does nothing extra).
3. Uninstall on a removable app opens Android's own "uninstall this app?" confirmation; nothing is removed without that second OK. Afterwards the tile is gone from home.
4. On a built-in app Uninstall is greyed out and can't be selected.
5. Hide from home removes the tile right away (home rebuilds on return), keeps every other config.json key unchanged, and survives a restart.
6. In All apps a hidden app's menu says **Show on home**; choosing it brings the tile back.
7. App info opens Android's page for that app.
8. Back or Cancel closes the menu with no change.
9. Dock and Sidebar app pictures: rounded corners that grow softer on focus, Expressive's glowing ring and springy pop; calmer when animations are off.
10. Expressive itself looks and behaves the same as before this change.
11. No crash (0 FATAL) after going through all looks and the menu.
