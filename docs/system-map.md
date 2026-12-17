# TCL Google TV system map (for M-o-nAr-c-h)

> **Historical note.** Kept for reference as written at the time; M-o-nAr-c-h 1.0 is the final version and
> the app may differ in places. The README describes how it works now.

Since then, M-o-nAr-c-h replaced the Settings-key quick panel, the volume bar and the Inputs panel; no
further items from this survey are planned.

Device: a TCL Google TV, Android 14 (SDK 34), MediaTek. Surveyed in December 2026 over adb, read-only
(dumpsys, pm, cmd overlay list/dump/lookup, getprop, logcat -d, APKs pulled and read with aapt2 34.0.0).

Verdicts:
- **REPLACE**: M-o-nAr-c-h can show its own screen instead (spot the window with its accessibility service, or answer the same intent).
- **RESTYLE**: a fabricated overlay (FRRO) could change some resource values (colours, sizes, booleans). All untested.
- **NO**: can't, or not worth it.

"Observed" means seen in a dump, log or APK. "Inferred" means a guess from class/resource names.

Key fact for overlays: **framework-res, SystemUI and TvSettings declare no `<overlayable>` groups at all**
(`aapt2 dump overlayable` is empty for all three, and their resource tables hold no overlayable entries). So there are no named
groups to target. Whether an adb-shell FRRO is accepted for them depends on Android's overlay policy for non-overlayable
targets. That is untested here. SystemUI's own Monet FRROs (`com.android.systemui:accent/neutral/dynamic`) are live on `android`
with an empty overlayable name, so FRROs on framework colours do work at least for a platform-signed owner (observed).

## 1. Home, dashboard, notifications

| Screen | Package / window | Opened by | Verdict | Notes |
|---|---|---|---|---|
| Stock home | `com.google.android.apps.tv.launcherx/.home.HomeActivity` | Home key | REPLACE (done) | M-o-nAr-c-h replaces it through its accessibility service `HomeRedirectService` (enabled, observed). The launcherx window still sits under M-o-nAr-c-h. |
| Settings-key quick panel ("DashboardHandler") | `com.google.android.apps.tv.launcherx/.dashboard.DashboardHandler` (plus `DashboardActivity`) | Remote Settings key. SystemUI `TvStatusBar` sends `android.app.action.TOGGLE_NOTIFICATION_HANDLER_PANEL` (observed). | REPLACE | Framework value `config_notificationHandlerPackage` = launcherx (from GTVSConfigOverlayX, observed). `config_settingsKeyBehavior`=1. Only system apps can receive that intent (inferred), so M-o-nAr-c-h has to spot the window and cover it. Long-press Home (`config_longPressOnHomeBehavior`=3) opens the same panel (inferred). |
| Notifications list | Shown inside the launcherx dashboard (Google TV). SystemUI also ships AOSP `TvNotificationPanelActivity` and TCL `tvstatusbar.qspanel.TvNotificationPageView` (observed classes). | Dashboard → notifications | REPLACE (partly) | M-o-nAr-c-h could list notifications itself with a NotificationListenerService. That needs a notification-access grant, which the user turns on. |
| TCL pop-up notifications | SystemUI `com.tcl.tvstatusbar.qspanel.notifications.dialog.TvNotificationDialog` (layouts `notification_dialog_*`) | Arrive by themselves | RESTYLE (maybe) | SystemUI resources, see section 8. |
| TCL message centre | `com.tcl.messagebox/.activity.MainActivity` | App or notification | REPLACE | Ordinary activity. Low value. |
| TCL "Dashboard" app | `com.tcl.dashboard/.MainActivity` (action `com.tcl.dashboard.MAIN`) | Launcher icon | REPLACE | TCL IoT/account cards. Launchable activity. |
| TCL QS panel (TCL's own quick settings) | SystemUI `com.tcl.tvstatusbar.TvStatusBarPanelDialog` / `TvQsPanelMainPageView`. Tiles: Input, Sound effect, Picture (GraphicEffect), Sleep, Bluetooth, Network, Brightness, HDMI control, Screenshot and others (observed classes) | Not reached on this unit. The log shows "handleSystemKey: not support custom panel", so the Settings key goes to Google's dashboard instead (observed). | NO need | Dormant code path on Google TV builds (inferred). |

## 2. SystemUI pieces (`com.android.systemui`, /system_ext/priv-app/SystemUI)

| Screen | Package / window | Opened by | Verdict | Notes |
|---|---|---|---|---|
| Volume bar | `com.tcl.volume.view.TclVolumeDialog` (via `com.android.systemui.tv.tcl.volume.TclVolumeUI`) | Vol +/- (handled before accessibility key filters) | REPLACE (done, cover) / RESTYLE | Already known. Layout `audio_process_bar` uses `color/volumebgcolor` and `color/progresswhitecolor`, plus `dimen/audio_progress_layout_*` (inferred link to TCL bar). |
| Volume safety warning / reminder | `com.tcl.volume.view.TclSafetyWarningDialog`, `TclReminderDialog`, `TclVolumeToast` | High volume (log: `showSafetyWarningToast index=22..24`) | REPLACE (cover) / RESTYLE | Same resources as the volume bar. |
| AOSP TV volume dialog | `com.android.systemui.volume` (`layout-land-television/volume_dialog*`) | Not used while TCL's bar is active (inferred) | NO | `color/tv_volume_dialog_accent` = #ffdadce0. |
| Power / shutdown menu | `com.tcl.shutdowndialog.OverseasShutDownDialog` via `com.android.systemui.tv.tcl.shutdowndialog.TclGlobalActionsImpl` (layout `dialog_custom_overseas_shutdown_layout`). AOSP `GlobalActionsDialogLite` is also present. | Long-press Power (inferred) | REPLACE (cover, inferred) / RESTYLE | Short Power probably goes straight to standby. Also `ShutdownTipDialog`, `CountdownTimerDialog`, sleep-timer alarm dialog. |
| Toasts (text) | SystemUI `com.android.systemui.toast.ToastUI` / `SystemUIToast`. TCL adds `com.tcl.promptwindow.dolby.CToast` / `DolbyToast` (Dolby logo pop-up). | Apps / Dolby content | RESTYLE (framework/SystemUI values) | `android:dimen/toast_y_offset` = 24dp (observed). Toasts from other apps can't be replaced. |
| Prompt windows | `com.tcl.promptwindow.*`: BT remote pairing (`BtPairDialog`, `BluetoothConfirmActivity`), auto-standby (`AutoStandbyDialog`), shop-mode tip, desk clock (`DeskClockDialog`), countdown | System events | RESTYLE (maybe) | Short-lived. Covering them is risky (e.g. "TV will turn off" warnings). |
| Remote "Menu help" / virtual keys | `com.tcl.keyhelp.menuhelp.MenuDialog` / `Menu3keyDialog`, `com.tcl.keyhelp.virtualkey.KeysService` (Blu-ray virtual remote) | Menu key in some sources (inferred) | REPLACE (cover, inferred) | Services `MenuHelpService`, `KeysService` (observed). |
| Recents | `TvSystemUIModule_ProvideRecentsFactory` exists. No recents UI found on Google TV (inferred). | None | NO | M-o-nAr-c-h could show its own "recent apps" from `UsageStatsManager` if it has usage access. |
| Picture-in-picture menu | WM Shell `com.android.wm.shell.pip.tv` (`TvPipController`, layout `tv_pip_menu`). Log shows `TvPipTransition` active (observed). | Long-press Home / Window key while in PIP | NO / RESTYLE (maybe) | WM Shell is part of SystemUI, so its resources would be SystemUI ones. |
| Media output picker | `com.android.systemui/.media.dialog.tv.TvMediaOutputDialogActivity` (action `com.android.systemui.TV_MEDIA_OUTPUT_DIALOG`) | Dashboard / settings | REPLACE | Plain activity with an intent action. |
| Brightness / contrast dialogs | `.settings.brightness.BrightnessDialog`, `.contrast.ContrastDialogActivity` | Intents | NO need | Phone-style, not used on TV (inferred). |
| Status bar / privacy chip | `com.android.systemui.statusbar.tv.TvStatusBar`, layout `tv_ongoing_privacy_chip` (mic/camera indicator) | Mic use | NO | Required privacy indicator. Leave it alone. |

## 3. Android TV Settings (`com.android.tv.settings`, TCL-modified, /system_ext/priv-app/TvSettings)

| Screen | Package / window | Opened by | Verdict | Notes |
|---|---|---|---|---|
| Settings main | `.MainSettings` (`android.settings.SETTINGS`). Also `.system.FallbackHome` (a home-type task, observed in recents). | Dashboard gear | REPLACE (entry) / RESTYLE | M-o-nAr-c-h can open sub-pages directly by intent and skip the main list. |
| Picture menu | `com.tcl.settings.PictureActivity` (`android.settings.DISPLAY_SETTINGS`) | Dashboard / Settings / TCL picture key | REPLACE (entry) / RESTYLE | TCL code inside TvSettings. Picture-mode switch pop-up = SystemUI `panel_dialog_pic_mode_change` (observed layout). |
| Sound menu | `com.tcl.settings.SoundActivity` (`com.android.tv.action.VIEW_SOUND_SETTINGS`). AOSP `.device.displaysound.DisplaySoundActivity` handles `android.settings.SOUND_SETTINGS` and `panel.action.VOLUME`. | Settings | REPLACE (entry) / RESTYLE | |
| Inputs / HDMI-CEC | `com.tcl.settings.channel.InputControlActivity` (`com.android.tv.settings.CEC`) | Settings → Channels & Inputs | REPLACE (entry) / RESTYLE | M-o-nAr-c-h's own input picker already covers source switching. |
| Input source panel | `com.tcl.suspension/.ui.main.InputActivity` (actions `com.android.tv.action.VIEW_INPUTS`, `com.tcl.suspension.VIEW_INPUTS`). Dialog `com.tcl.suspension.ui.QuickPanelDialog`. | Input key | REPLACE (done) | Already known. Runs persistent `DismissService` (foreground, observed). |
| Keyboard / IME settings | `.inputmethod.KeyboardActivity` (`android.settings.INPUT_METHOD_SETTINGS`), `.inputmethod.InputMethodAndSubtypeEnablerActivity` | Settings → System → Keyboard | REPLACE (entry) | |
| Screensaver (Ambient) | `com.google.android.tv.settings.AmbientActivity` (`com.google.android.tv.settings.ambient`). Google Ambient settings = `com.google.android.apps.tv.dreamx/.settings.SettingsActivity` / `.settingsv2.TwoPanelActivity`. | Settings → System → Ambient mode | REPLACE (done) | `screensaver_components` = `com.home.tvlauncher/.TvHomeDream` (observed, M-o-nAr-c-h's own dream). The default is dreamx Backdrop. |
| Energy / power | `com.tcl.settings.energysaver.EnergySavingActivity`, `.device.eco.EnergyModesActivity` | Settings | REPLACE (entry) | |
| Parental lock | `com.tcl.settings.system.ParentControlActivity` (`com.android.tv.settings.LOCK`) | Settings | NO | Leave it alone. |
| System / game mode | `com.tcl.settings.device.SystemActivity` (`com.android.tv.settings.gamemode`), `DevicePrefActivity`, `StorageSummaryActivity`, `AccessoriesActivity` | Settings | REPLACE (entry) / RESTYLE | |
| Apps / app info | `.device.apps.AppsActivity`, `.device.apps.AllAppsActivity`, `ConfirmationActivity` (`android.settings.ui.CONFIRM`), special-access pages (overlay permission, PIP, usage access, unknown sources) | Settings, long-press app → Info | REPLACE (entry) / RESTYLE | Open with `android.settings.APPLICATION_DETAILS_SETTINGS` + `package:` URI (standard, inferred for this build). |
| Network, BT pairing, accounts, date, language, about, factory reset | `.connectivity.NetworkActivity`, `.accessories.BluetoothPairingDialog`, `AccountActivity`, `.system.DateTimeActivity`, `.system.LanguageActivity`, `.about.AboutActivity`, `.oemlink.FactoryResetActivity` | Settings | REPLACE (entry only) | Keep the real pages. M-o-nAr-c-h can only link to them. |

TvSettings resource overlays (all enabled, read-only, not mutable):
- `com.android.tv.settings.vendor.resoverlay` (/product/overlay/TvSettingsVendorResOverlay.apk): `config_tvSettingsFlavor`="Vendor", icon colours/backgrounds, power and sound icons, `power_boot_resume_slice_uri`.
- `com.android.tv.settings.google.resoverlay` (TvSettingsGoogleResOverlay.apk): `config_quick_settings_enabled`=false, preference icon colours, 65 strings (slice URIs for account/ambient/assistant/cast, "basic mode").
- `com.android.tv.settings.gms.resoverlay` (TvSettingsGmsResOverlay.apk): energy-mode feature lists, `enable_energy_modes`=true, Google settings slice.
- `com.android.tv.settings.mediatek.resoverlay.subatomic` (TvSettingsPartnerOverlaySubatomic.apk): energy-mode arrays, `energy_mode_eco_hint`, 2 drawables.

## 4. Keyboard, assistant, store, dialogs

| Screen | Package / window | Opened by | Verdict | Notes |
|---|---|---|---|---|
| On-screen keyboard | `com.tcl.inputmethod.international/.T_IME` (default IME, observed). Gboard (`com.google.android.inputmethod.latin`) and Google voice IME are also enabled. | Any text field | REPLACE (only as a full IME) | M-o-nAr-c-h would have to ship its own InputMethodService, and the user would pick it in Settings. A FRRO on a /product app is untested. |
| IME picker | Framework input-method switcher dialog (`android` package, inferred). Settings page `.inputmethod.KeyboardActivity`. | Settings | NO | Rare on TV. |
| Google Assistant overlay | `com.google.android.katniss` (`KatnissVoiceInteractionService`, assistant + voice_interaction_service, observed). Search UI `com.google.android.apps.tvsearch...SearchActivityTrampoline`. | Mic / Assistant key | NO | Google app, updated from Play. Covering it would break voice input. |
| Gemini chat | `com.google.android.apps.tv.launcherx/.gemini.chat.ChatActivity` | Assistant (inferred) | NO | |
| Play Store | `com.android.vending` | App | NO | Third-party UI. |
| Permission prompts | `com.google.android.permissioncontroller` `GrantPermissionsActivity`, `ManagePermissionsActivity` | App requests | NO | Security UI. Don't cover it. |
| Install / uninstall | `com.google.android.packageinstaller`. TCL also has `com.tcl.guard` `.portal.packageinstaller.PackageInstallerService` / `UninstallerService`. | APK install, uninstall | NO | |
| App chooser | `com.android.intentresolver/.ChooserActivity` | Share / open-with | NO | |
| Gemini/AI screensaver, Photos setup | `com.google.android.apps.tv.dreamx/.v2.aiscreensaver.AiScreensaverActivity`, `.v2.photossetup.*` | Ambient settings | NO | |
| Basic AOSP dreams | `com.android.dreams.basic` | Screensaver list | NO | |

## 5. Live TV and media (TCL)

| Screen | Package / window | Opened by | Verdict | Notes |
|---|---|---|---|---|
| Live TV / HDMI player | `com.tcl.tv/com.tcl.player.TVActivity` | Input / channel keys | NO (must stay) | Already known. Also hosts the EPG (`.epg.EpgProActivity`, `.fvpepg.home.EpgActivity`), channel list (`.channellist.ui.activity.ChannelManagerActivity`), scan (`.scan.launch.ScanMainActivity`), schedules, search. Has its own `TvAccessibilityService` and `TRomPowerKeyService`. |
| In-TV options menu | Probably drawn inside `TVActivity`, or SystemUI keyhelp `MenuDialog` (inferred) | Menu / Options key while watching | REPLACE (cover, inferred) | Needs checking on screen with a human pressing the key. |
| Media centre | `com.tcl.ui_mediaCenter` (`.main.MainActivity`, `FileListActivity`, `com.tcl.picture_business.PictureActivity`, `VideoPlayerActivity`, `AudioPlayerActivity`) | USB / launcher | REPLACE (browser) / NO (players) | Already known (photo viewer). |
| TCL Live (FAST channels) | `com.tcl.channelplus` `com.tcl.live.ui_play.PlayActivity` | App | NO | |
| Gallery / art screensaver | `com.tcl.gallery` (`.module_gallery.activity.MainActivity`, `ScreensaverService`) | App | NO | |

## 6. All `com.tcl.*` packages (40), classified

UI that people see:
- `com.tcl.suspension`: input panel (REPLACE, done).
- `com.tcl.dashboard`: IoT/account dashboard app.
- `com.tcl.tv`: Live TV, EPG, channel tools.
- `com.tcl.ui_mediaCenter`: USB/DLNA media.
- `com.tcl.gallery`: gallery + screensaver.
- `com.tcl.channelplus`: TCL Live.
- `com.tcl.messagebox`: messages.
- `com.tcl.guard`: "TV Guard" cleaner and app manager (`AppManagerActivity`, `RecentlyAppActivity`, `MemWarningActivity`). The low-memory warning pop-up could appear (REPLACE: cover).
- `com.tcl.gamebar`: game bar overlay (`BarService`, shows in game sources).
- `com.tcl.hearaid`: hearing test, text magnifier (has its own accessibility service), wireless speakers dialog.
- `com.tcl.repairguide`: diagnostics.
- `com.tcl.ocean.instructions`: e-manual / support.
- `com.tcl.miracast`: screen-mirroring sink.
- `com.tcl.magiconnectfree`: phone-to-TV app.
- `com.tcl.smartalexa`: Alexa.
- `com.tcl.t_solo`: Bluetooth "listen alone".
- `com.tcl.usercenter`: TCL account.
- `com.tcl.useragreement`: privacy / terms pages.
- `com.tcl.initsetup`: first-run setup.
- `com.tcl.exhibit`: minimalist/shop launcher mode (`ModeChangeActivity`).
- `com.tcl.waterfall.overseas`: TCL content/browser home (has LEANBACK launcher entries).
- `com.tcl.tv.tclhome_passive`: `HomePassiveActivity`.
- `com.tcl.esticker`: shop-mode stickers / demo settings.
- `com.tcl.partnercustomizer`: TKey / launcher partner activities.
- `com.tcl.hotelmenu`: hotel mode.
- `com.tcl.factory.view`: factory menu (NO, never touch).
- `com.tcl.logkit`: log capture.
- `com.tcl.UpdatePeripheral`: soundbar upgrade panel.
- `com.tcl.ttvs`: system update screens (`SystemUpdateActivity` etc.). NO, never touch.
- `com.tcl.inputmethod.international`: keyboard.
- `com.tcl.tvinput`: `RichTvInputSetupActivity`, test tool.

Background only (no screens of their own): `com.tcl.systemui.plugin` (8 KB stub, no components), `com.tcl.globalkeyoverlay` (RRO, see below),
`com.tcl.systemserver`, `com.tcl.providers.config`, `com.tcl.eva`, `com.tcl.interactive`, `com.tcl.autopair` (remote auto-pair),
`com.tcl.airplay2`, `com.tcl.android.webview` (licence page only). Also `tv.mopa.ginga` (Brazil DTV middleware service) and `com.tvos` (TCL framework resources).

## 7. Boot animation

`/system/media/bootanimation.zip` (5.07 MB, read-only system partition, observed). `/product/media/logo` also exists.
Props: `ro.feature.bootanim_cust=true`, `ro.feature.bootanim_hotel_mode=true`, `ro.feature.bootanim_bootvideo=false`.
Verdict NO: can't change without root. Hotel mode might allow a custom one (inferred, not explored).

## 8. Overlay list and possibilities

`cmd overlay list` (full, all enabled `[x]` except one):
- **android**: `android.auto_generated_rro_vendor__` (/vendor, unreadable: permission denied), `android.auto_generated_rro_product__`,
  `com.google.android.overlay.modules.ext.services`, `...permissioncontroller.forframework`, `...googlewebview`, `...modulemetadata.forframework`,
  `com.google.android.overlay.gtvsconfigx` (Google TV config: notification handler, assistant, dream default, key behaviours),
  `com.tcl.globalkeyoverlay` (`xml/global_keys`: GUIDE, PROFILE_SWITCH, FEATURED_APP_1, BUTTON_3, MACRO_1 → launcherx `GlobalKeyListener_Receiver`),
  `com.android.systemui:neutral` / `:accent` / `:dynamic` (FRROs in /data/resource-cache, Monet theme).
- **com.android.systemui**: `com.android.systemui.auto_generated_rro_vendor__` (/vendor, unreadable).
- **com.android.tv.settings**: gms / google / vendor / mediatek.subatomic resoverlays (section 3).
- **com.android.providers.settings**: vendor + product auto RROs, `com.google.android.overlay.gtvssettingsprovider`.
- **com.android.networkstack**: `com.android.tv.overlay.networkstack` (group `NetworkStackConfig`).
- **com.android.wifi.resources**: `com.android.tv.overlay.wifi.resources`.
- **com.android.tv.mdnsoffloadmanager**: `com.mediatek.android.tv.mdns.offload.overlay` (group `MdnsOffloadConfiguration`).
- **com.android.networkstack.tethering**: `com.android.tethering.overlay.gsi` (group `TetheringConfig`).
  `com.android.tethering.overlay` is `---` (missing target).
- None are mutable. None are fabricated except SystemUI's three Monet FRROs.

Candidate resources. All **untested**. Values are live, read with `cmd overlay lookup`.

**com.android.systemui** (volume bar, TCL dialogs):

| Resource | Type | Current value |
|---|---|---|
| `color/volumebgcolor` (fill of `drawable/volume_bg`, 2dp corners) | color | #99000000 |
| `color/progresswhitecolor` (volume text) | color | #e5f0f0f2 |
| `dimen/volume_textview_textsize` | dimen | 16dp (21dp at sw720dp) |
| `dimen/audio_progress_layout_width` / `_height` | dimen | 44dp / 160dp |
| `dimen/progressbar_width` | dimen | 5dp |
| `color/element_tcl_dialog_background_color` (TCL dialogs) | color | #ff20293e |
| `color/element_tcl_card_focus_color` | color | #1ff0f0f2 |
| `color/tv_volume_dialog_accent` (AOSP TV volume) | color | #ffdadce0 |
| `bool/enable_volume_ui` | bool | true (turning it off might hide the bar entirely. Risky, and may not affect TCL's bar) |
| `bool/config_volumeDialogUseBackgroundBlur` | bool | false |

**com.android.tv.settings** (main background and two-panel look):

| Resource | Type | Current value |
|---|---|---|
| `color/settings_background` / `settings_background_color` | color | #ff1e232c |
| `color/tp_fragment_container_background_color` | color | #ff1e232c |
| `color/default_preference_window_background` | color | #ff202124 |
| `color/tp_preference_item_icon_default_background_color` | color | #ff263041 |
| `color/tp_preference_item_icon_focused_background_color` | color | #ffd3e0f5 |
| `color/tp_preference_decor_title_text_color` | color | #ffe8eaed |
| `color/tp_preference_category_text_color` | color | #ff9aa0a6 |
| `color/default_preference_color_accent` | color | #ff51aaff |
| `color/element_color_ui6_focus` (TCL focus) | color | #ffc9c9cc |
| `bool/config_quick_settings_enabled` | bool | false (set by Google RRO) |

**android** (framework, affects every app that uses system colours):

| Resource | Type | Current value |
|---|---|---|
| `color/system_accent1_500` (Monet; SystemUI's own FRROs already set these) | color | #ff5f75ab |
| `color/system_neutral1_900` | color | #ff1a1b20 |
| `dimen/toast_y_offset` | dimen | 24dp |
| `string/config_notificationHandlerPackage` | string | com.google.android.apps.tv.launcherx (read by system_server; an overlay would probably need a reboot, and the target must be a system app, inferred) |

Caveats: SystemUI's Monet FRROs may overwrite `system_*` colours again when the theme changes. TCL code in SystemUI may set colours in Java,
not from resources. Then an overlay changes nothing. Test one value at a time, with the owner's go-ahead, since creating an overlay is a
settings change.


## 9. Overlay test result (December 2026): not possible without root
Both ways to restyle native screens were tried once on `com.android.tv.settings` and refused by Android:
1. `cmd overlay fabricate ...` → `Error: must be root to fabricate overlays through the shell`. Nothing was created.
2. A separate overlay APK (`com.home.tvlauncher.overlay.test`, targeting TvSettings) → install refused:
   `signed with different certificates, and the overlay lacks <overlay android:targetName>`. A targetName must name an
   `<overlayable>` group, and these system apps declare none (section 8). Nothing was installed.
Afterwards: the test package isn't installed, no test overlay is listed, and the TV's own overlays are unchanged.
**Conclusion:** Settings, SystemUI (including TCL's volume bar and dialogs) and the framework colours can't be reskinned on
this TV without root. The routes that work are the ones M-o-nAr-c-h already uses: spot the window and cover or replace it
(volume bar, Sources), or open TCL's screens directly from M-o-nAr-c-h's own UI.
