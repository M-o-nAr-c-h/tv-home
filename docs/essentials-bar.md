# Essentials bar: what "done" means

> **Historical note.** Kept for reference as written at the time; M-o-nAr-c-h 1.0 is the final version and
> the app may differ in places. The README describes how it works now.

From the design notes for the v2 looks. The essentials bar came first, in all 9 looks;
the tabs in Expressive+ followed.

## Scope

- Five essentials in every look: Search, Inputs, All apps, Wi-Fi, Settings.
- Shown as icons top right (Minimal: a line of words). Placed and styled to fit each current look.
- The Settings tile at the end of the app list goes, and so do the old separate gears (no duplicates).
- Search opens Google TV's keyboard search (the assistant request with Android's keyboard-input hint), else a
  plain global search (voice on Google TV). It is left out (four essentials) when no single app answers either;
  a box with several assistants, where Android would show its "open with" chooser, also counts as none.
- Glass's own "All apps" tile at the end of its dock goes too, since the bar has All apps.

## Done when, on a test TV (Google TV, Android 14)

1. All 9 looks show the essentials, nothing overlaps or runs off screen, and the icons are at least 40 dp.
2. From every app in the first row, one press of Up lands on Search (the first essential).
3. Down from the essentials returns to the same app it came from, not the first app. Back does the same.
4. Left and Right move along the essentials and never leave them. Up does nothing there.
5. Each essential opens the right screen, and Back returns to M-o-nAr-c-h:
   Search = Google TV keyboard search, Inputs = the app's own Sources picker, All apps = All apps grid,
   Wi-Fi = Android's Wi-Fi page, Settings = the app's own Themes screen.
6. Every app is still reachable with the D-pad, the hold-OK menu works, and Back and Home behave as before.
7. With Android's animations off, the bar still works and looks right.
8. No crash in the log after going through all 9 looks.
9. Wi-Fi shows a dot when the TV has no working internet (Android's "validated" network check), updated live. (Checked by code review and a forced test path; switching the
   TV's network off would cut the ADB link, so this one is bounded, not checked on the device.)

10. Returning to Glass from an app (or after an app install) puts focus back on the app, not on Search.

The key test for 2-4 must first be seen to fail on the build before this change (no essentials bar), so it is proven to catch a miss.
