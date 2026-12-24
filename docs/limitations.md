[← README](../README.md)

# Limitations

What Industrial Keyboard has been tested on, what has not been tested, and what it deliberately
does not do.

## Tested devices

| Device | Android | Scanner | Result |
|---|---|---|---|
| Zebra HC20 | 15 | DataWedge | tested, all bugs found there are fixed (see [Changelog](../CHANGELOG.md)) |

Other Zebra devices with DataWedge should behave the same but have not been tried. The keyboard
runs on any Android 8.0 (API 26) or later. Without a supported scanner it scans with the camera; without
a camera, too, the scan tab and the scan key are hidden.

## Not tested

- **Honeywell:** the soft trigger (`trigger: "honeywell"`, broadcast to
  `com.intermec.datacollectionservice`) is built from the vendor documentation only and has not
  been tried on a Honeywell device.
- **Other scanner apps** with `trigger: "intent"` – depends on the app.
- **EMMs:** the managed configuration follows the Android Enterprise standard; SOTI MobiControl,
  Intune and Workspace ONE are documented in [Deployment](deployment.md) but not every console
  version has been tried.
- **Remote desktop apps:** Ctrl, Win and Alt are sent as ordinary key events of the input
  method (modifier key down, key, modifier key up). How a remote desktop, VNC or Citrix app
  passes them on is up to that app; they have not yet been tried with one on a device. The same goes
  for AltGr and the right Ctrl key.
- **5250 template** (`examples/terminal-5250.json`): the keys follow the default keyboard of a PC
  emulator ([details](configuration.md#keys-for-5250-terminals)); that the keyboard sends them is checked
  by automated tests, the template has not been tried with a terminal emulator.
- **OCR and NFC** are new and have not yet been tried with real labels and tags on a device. OCR
  reads Latin script only, needs good light and sharp print and is slower than barcodes (several
  pictures per second, not dozens). NFC in the keyboard goes through a small invisible screen:
  if another app on the device also handles tags, Android may ask which one to use.
- **Feedback for rejected scans** (`scanner.data.rejectFeedback`): checked by automated tests; volume and
  length of the tone and the vibration have not yet been tried on a Zebra or Honeywell device.
- **Translations:** Spanish, French and Chinese (simplified) are machine translations and have
  not yet been proofread by native speakers. They are marked as such in the language picker.
- **Screen readers:** the TalkBack support ([Accessibility](accessibility.md)) is checked by
  automated tests of the node tree, lift-to-type and the double-input guard; it has not yet been
  tried by ear on a device. Not tested: Samsung Voice Assistant, and Zebra devices without
  TalkBack (AOSP builds). That TalkBack types the keyboard's keys on lifting by itself (its
  *Typing preference*) has to be confirmed on a device; until then the keyboard's own
  lift-to-type (`accessibility.liftToType`) is off by default, and a double input with it on is
  guarded against.

Please report results on other devices in the
[issues](https://github.com/ict-baden/industrialkeyboard/issues) – also when it simply works.

## Security limits

- **Scan broadcasts (`scanner.input`):** Android does not tell the keyboard which app sent a
  broadcast. That is why typing scan broadcasts is off by default; when switched on, restrict the
  senders with `permission` or `allowedPackages` where your scanner app allows it
  ([details](integration.md#option-b--the-keyboard-types-it)). Barcodes are never typed into
  password fields, visible ones (`textVisiblePassword`) included – use keystroke output for barcode
  fields of that type.
- **NFC tags (`scanner.nfc`):** Android hands tags to an open screen of the keyboard app, and the
  keyboard cannot check who started it. It ignores calls without a tag and text longer than 8,192
  characters, but an app that rebuilds the message of the system, tag included, can still have text
  typed into the open field – password fields too, since logging on with a badge is a wanted use. Up
  to Android 9 apps in the background can do that as well; from Android 10 on Android lets, with few
  exceptions, only the app in front start a screen.
  `scanner.nfc.enabled: false` (MDM key `nfc_enabled`) closes it where no tags are used.
- **Language packs in the MDM folder:** before Android 11 any app with storage permission can put a
  speech model there, and it is read by native code inside the keyboard. The folder is therefore
  ignored on devices without an EMM; on managed devices with Android 8 to 10 it is used, so give the
  storage permission there only to apps you trust.
- **`INSTALL_CONFIG` on a managed device without admin password:** every app on the device can
  reconfigure the keyboard – before Android 11 also with a file in the app folder. Set an admin
  password ([Deployment](deployment.md#broadcast-intent-stagenow-adb)).
- **Wrong passwords lock the remote channels:** any app can send 5 wrong passwords every 5
  minutes and so keep `INSTALL_CONFIG` and the app folder locked. The managed configuration,
  `/enterprise/usr` and the settings screen still work ([Deployment](deployment.md#broadcast-intent-stagenow-adb)).
- **Stored configuration unreadable** (storage error): the settings stay locked, because the admin
  password is unknown (`IK-0106`). Restart the device; otherwise set the admin password with the EMM
  (`admin_password`) or clear the app's storage.
- The admin password protects the settings screen and remote configuration. It is not a device
  lock: whoever can uninstall the app or clear its data gets the defaults.

## Text editing panel

- Select all, Cut, Copy and Paste use the field's own text actions (Compose text fields handle
  them as well). Custom editors without these actions ignore Cut, Copy and Paste; Select all
  then selects the text the field reports.
- Terminal emulators and remote desktop apps (fields without a text editor) get only keys and
  Paste, which types the current clipboard text there; Select, Select all, Cut and Copy are
  dimmed. There is no Ctrl+C fallback on purpose: in a terminal Ctrl+C interrupts the running
  program.
- In single-line fields ↑/↓ act as Home/End (Gboard moves the focus there). Fields that report a
  wrong input type (some WebViews) may behave differently.
- ↑/↓ on the first or last line of a multi-line field, and ←/→ when the app does not answer
  what is next to the cursor, can still move the focus to another view; the panel then closes.
- In select mode ←/→ set the selection directly; ↑/↓, Home and End send Shift with the key,
  which an editor may ignore.

## Macros

- Keys in a macro (`{TAB}`, arrows, `{ENTER}` in fields with an action) reach the app after text
  the keyboard types straight away. Text after such a key in the same macro can therefore land
  before the key, or in the previous field after `{TAB}` (seen on a Zebra HC20, Android 15:
  `12{LEFT}{LEFT}X` gives `12X`). Put keys at the end of a macro, or use one key per field.
  Exception: `{ENTER}` followed by text in a multi-line field is typed as a line break, so
  snippets with several lines work.

## Number fields

- In decimal fields that refuse the comma, the `,` key types `.` instead. The keyboard finds out by
  comparing the text before the cursor before and after the comma. Checked with Android's own text
  field (automated tests) and with `type="number"` and `inputmode="decimal"` in Chrome on an emulator
  (Android 15, Chrome in English and German; the German one takes the comma itself). Not checked in
  other browsers such as Zebra Enterprise Browser.
- Scanned, dictated or pasted text with a comma (`1,5`) goes into the field as it is; for scans use a
  [replace rule](configuration.md#scannerdata--scan-data-formatting).

## App profiles

- Browsers and WebView apps report the browser's package name for every page, so one profile
  covers all sites opened in it. For SAP ITSmobile use a dedicated browser (for example Zebra
  Enterprise Browser) and give that one the profile.
- `hints` match the hint of Material/AndroidX text fields and the native `android:hint`. Whether
  a web page's placeholder reaches the keyboard depends on the browser (not verified for Chrome
  or Enterprise Browser), so `hints` rules may never match in web apps.
- `scanSuffix` does not change DataWedge or Honeywell keystroke output; set the suffix there.
- Profiles match by app, field type and hint only – not by activity, screen or web address.

## Configurations written for 2.1

- A configuration without `"configVersion": 3` keeps the 2.1 defaults for the options it leaves
  out ([`configVersion`](configuration.md#configversion--defaults-of-21-or-todays)). It does not
  bring back what is no option: the Gboard-like look and key sizes, and the camera that
  `scanner.trigger: "auto"` now uses on devices without a scan engine.
- Managed configuration single keys that an EMM sends with their schema default (for example
  `suggestions`, `emoji_key`, `alphabet`) override the 2.1 values like an explicit choice; only
  `top_bar` has an `unchanged` default.
- A broken stored configuration is reset to today's defaults (with the admin password kept), not
  to those of 2.1.

## Not included, on purpose

- Word suggestions and autocorrection use fixed built-in word lists: they do not learn names or words
  you type often, and there is no swipe typing. Dictation uses the speech recognizer of the device (on-device on Android 12+ phones like Pixel); AOSP devices without one use the free offline model (Vosk, issue #24), which is less accurate than Google and writes no punctuation. The keyboard offers it in German and English; other keyboard languages dictate English unless a Vosk model in their language is [imported](configuration.md#free-offline-dictation) (checked with German and English models only). Nothing learns or stores what is typed.
- The dictionaries are general (Wikipedia-weighted): technical terms and company words are often missing. A small list lifts everyday words (greetings, weekdays) for German and English.
- Autocorrection leaves words in capitals (`EAN`) and parts of codes (`4711udn`) alone. Abbreviations typed in lower case (`ean`, `eur`) look like any other word and can still be corrected; Backspace right after it brings them back. Add them to the personal dictionary, or switch `typing.autocorrect` off (also per app with an [app profile](configuration.md#appprofiles--app-profiles)).
- Next-word suggestions come from a small fixed list (German and English); other languages have none yet. Gboard learns from typing, this keyboard does not.
- The clipboard history lives only in memory: it is empty after the keyboard restarts, and Android lets the keyboard see only what is copied while it is the selected keyboard.
- The internet permission is there only for the language packs of the free dictation (downloaded on request); nothing else in the app uses the network.
- Camera scan reads one code at a time – one per tap, or one after the other with
  [`continuous`](configuration.md#scannercamera--scanning-with-the-camera) – and never all codes of a picture
  at once; a scan engine is faster and works in the dark. The camera picture fills only the keyboard area.
- Key labels are not translated (they are what the keys type) – except on the text editing panel.
  Screen readers get translated names ("Shift", "Delete", "Page up" …).
- Accessibility covers the basics of EN 301 549 / BITV and has not been audited
  ([details](accessibility.md)): no braille, no D-pad or hardware-key navigation inside the
  keyboard, no description of the camera picture and the OCR line picker.
