<p align="center">
  <img src="docs/images/hero.png" alt="Industrial Keyboard – the keyboard for rugged Android devices" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ict-baden/industrialkeyboard/releases/latest"><img alt="Download: latest release" src="https://img.shields.io/badge/Download-latest%20release-2ea44f?logo=github&amp;logoColor=white"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <a href="https://github.com/ict-baden/industrialkeyboard/releases/latest"><img src="https://img.shields.io/github/v/release/ict-baden/industrialkeyboard?label=Version&amp;color=4338CA" alt="Version of the latest release"></a>
  <img src="https://img.shields.io/badge/Zebra-DataWedge-000000" alt="Zebra DataWedge">
  <img src="https://img.shields.io/badge/Honeywell-Scanner-E4002B" alt="Honeywell">
  <img src="https://img.shields.io/badge/MDM-Managed%20Config-0891B2" alt="Managed configuration">
  <img src="https://img.shields.io/badge/Kotlin-Input%20method-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Data-stays%20local-2E7D32" alt="Data stays local">
  <img src="https://img.shields.io/badge/UI-en%20%C2%B7%20de%20%C2%B7%20es%20%C2%B7%20fr%20%C2%B7%20zh-6B7280" alt="User interface in English, German, Spanish, French and Chinese">
  <img src="https://img.shields.io/badge/Licence-MIT-blue" alt="Licence: MIT">
  <a href="https://github.com/ict-baden/industrialkeyboard/actions/workflows/build.yml"><img alt="Build" src="https://github.com/ict-baden/industrialkeyboard/actions/workflows/build.yml/badge.svg"></a>
</p>

<p align="center">
  <b>Fast, reliable data entry on rugged Android devices.</b><br>
  Big keys for gloves, a scanner trigger built in, F1–F24 for terminal emulation – and the whole
  keyboard configurable from your MDM.
</p>

<p align="center">
  <a href="#-up-and-running-in-5-minutes">Quick start</a> ·
  <a href="docs/configuration.md">Configuration</a> ·
  <a href="docs/deployment.md">Deployment (SOTI, Intune, StageNow)</a> ·
  <a href="docs/integration.md">Scanner &amp; app integration</a> ·
  <a href="https://ict-baden.de/en/products/industrial-keyboard/">Product page</a>
</p>

> [!NOTE]
> **Deutsch:** Industrial Keyboard ist eine Bildschirmtastatur für robuste Android-Geräte (Zebra, Honeywell): große Tasten für Handschuhe, Scan-Taste, F1–F24 für Terminal-Emulation, zentral per MDM konfigurierbar. Kostenlos und Open Source (MIT); Netz nur für den Download eines Sprachpakets fürs Offline-Diktat auf Knopfdruck. Download: bei [Google Play](https://play.google.com/store/apps/details?id=de.ictbaden.industrialkeyboard) oder als APK im [neuesten Release](https://github.com/ict-baden/industrialkeyboard/releases/latest). Die Oberfläche gibt es auf Englisch und Deutsch, dazu maschinell übersetzt auf Spanisch, Französisch und Chinesisch. Produktseite: [ict-baden.de/produkte/industrial-keyboard](https://ict-baden.de/produkte/industrial-keyboard/).

---

## ✨ What it looks like

<table>
  <tr>
    <td align="center"><img src="docs/images/screen-alpha.png" width="200" alt="Letters"><br><sub><b>Letters</b><br>Key preview above the finger</sub></td>
    <td align="center"><img src="docs/images/screen-numeric.png" width="200" alt="Numeric pad"><br><sub><b>Numeric pad</b><br>Opens by itself in number fields</sub></td>
    <td align="center"><img src="docs/images/screen-scan.png" width="200" alt="Scan tab"><br><sub><b>Scan tab</b><br>Tap to scan, hold for continuous</sub></td>
    <td align="center"><img src="docs/images/screen-function.png" width="200" alt="Function keys"><br><sub><b>Function keys</b><br>F1–F24, Esc, Ins, Del, arrows</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/screen-alternatives.png" width="200" alt="Long press"><br><sub><b>Long press</b><br>Accents and special characters</sub></td>
    <td align="center"><img src="docs/images/screen-custom.png" width="200" alt="Custom layout"><br><sub><b>Custom layouts</b><br>Your own keys as an extra tab</sub></td>
    <td align="center"><img src="docs/images/screen-setup.png" width="200" alt="Setup"><br><sub><b>Setup</b><br>Two steps and a test form</sub></td>
    <td align="center"><img src="docs/images/screen-settings.png" width="200" alt="Settings"><br><sub><b>Settings</b><br>Live preview, password protected</sub></td>
  </tr>
</table>

## 🚀 Features

| | |
|---|---|
| 🧤 **Made for gloves** | Key height 70–160 %, forgiving touch targets, preview bubble above the finger, rollover typing, high-contrast theme |
| 🔢 **The right keys for every field** | Number fields open the numeric pad (phone or calculator order, PIN, date, time), e-mail and URL fields get `@`, `/` and `.com`, Enter shows the field's action (next, search, send, done), auto-capitalization follows the field |
| 🔫 **Scanner built in** | Scan tab with a large trigger pad, optional scan key, soft trigger for Zebra DataWedge, Honeywell or any scanner app via intent. Scan results sent as a broadcast can be typed with Enter or Tab (opt-in) |
| 📷 **Camera scanning** | Devices without a scan engine read barcodes with the camera inside the keyboard: aiming frame or crosshair (pick list), barcode types, continuous scanning, zoom, torch |
| 🧩 **Scan data formatting** | Prefix and suffix as macros, cut, replace (also regex), upper/lower case, GS1 fields with Tab, and rules per barcode type, length or content – like the data formatting of scanner apps |
| 🔤 **Text recognition (OCR)** | Read serial numbers, batch numbers and dates with the camera: tap a line, or take it automatically by pattern. On the device, no network |
| 📶 **NFC** | Hold a badge or tag to the device: its UID (hex/decimal, reversed) or the stored text is typed into the field |
| 🔳 **Configuration as QR code** | Export the settings as a QR code and import them on the next device with the camera |
| ⌨️ **Function keys** | Fn tab with F1–F12, **Shift for F13–F24**, Esc, Ins, Del, Home/End, PgUp/PgDn and arrows – plus an optional F1–F12 row above the letters |
| 🖥️ **Remote desktop ready** | Optional **Ctrl, Win and Alt** – sticky, so they work with gloves – above the letters or on the Fn tab, and combinations such as `{CTRL+ALT+END}` or `{WIN+R}` for your own keys ([details](docs/configuration.md#ctrl-win-and-alt)) |
| 🧩 **Programmable keys & macros** | Five free keys and custom layouts with macros such as `{TAB}`, `{F13}`, `OK{ENTER}`, `{SCAN}` or `{SHOW:numeric}` |
| 🗂️ **Custom layouts** | Your own keyboards (e.g. *OK / Skip / Damaged*) as extra tabs – defined in JSON, no app update needed |
| 🎯 **App profiles** | Per app, field type or field hint: start page, letter layout, number order, toolbar or tabs, rows with F-keys, Ctrl/Win/Alt or digits, emoji key, suggestions, autocorrection, capitals and scan suffix – e.g. 7-8-9 for quantity fields, Fn for the terminal emulation ([details](docs/configuration.md#appprofiles--app-profiles)) |
| 📝 **Snippets** | Ready-made texts from the administrator and the users' own, in ⊞ or an own bar button; typed shortcuts such as `mfg` offer them in the suggestion strip – with `{TAB}` and `{ENTER}` for forms ([details](docs/configuration.md#snippets--snippets)) |
| 🌍 **Languages** | Keyboard languages like Gboard (switch with 🌐), letters follow the language, or fixed QWERTY, QWERTZ, AZERTY, Nordic and Spanish; accents on long press, optional number row |
| 💬 **Suggestions and emoji** | Word suggestions from built-in dictionaries (no learning, nothing stored), optional autocorrection, emoji panel |
| 🎤 **Dictation** | Speak into the keyboard like with Gboard: the device's speech recognition where there is one (its speech service may work online, the panel says so), and on devices without Google a free offline model (Vosk, German and English) that runs entirely on the device ([details](docs/configuration.md#free-offline-dictation)) |
| 🎨 **Looks good** | Light, dark, high contrast or follow the system; custom accent color; smooth animations |
| ♿ **Screen readers** | Keys, tabs, suggestions and dictation named for TalkBack, with lift-to-type, accents in the actions menu, announced page changes, quiet password keys without headphones, and text that follows the font size ([details](docs/accessibility.md)) |
| 📡 **Central configuration** | Managed configuration (SOTI, Intune, Workspace ONE …), configuration file (also Zebra `/enterprise/usr`), broadcast intent (StageNow, only with the admin password or on EMM-managed devices), admin password |
| 🔒 **Private by design** | No telemetry; the network is used only to download a language pack for offline dictation when you tap it. Nothing typed in other apps is stored or learned (word suggestions come from built-in word lists; only snippets and personal dictionary words you enter in the app are kept); configuration excluded from backups |

## ⚡ Up and running in 5 minutes

**1. Install the app** – get it from [Google Play](https://play.google.com/store/apps/details?id=de.ictbaden.industrialkeyboard) (also through managed Google Play of your EMM), or download the APK from the [releases](../../releases/latest) and distribute it with your MDM or install it over USB:

```bash
adb install -r IndustrialKeyboard-<version>.apk
```

**2. Switch it on** – open *Industrial Keyboard* on the device, tap **Enable** and **Select**. Over USB:

```bash
adb shell ime enable de.ictbaden.industrialkeyboard/.ime.KeyboardService
adb shell ime set de.ictbaden.industrialkeyboard/.ime.KeyboardService
```

For a whole fleet (Zebra MX, Android Enterprise policies) see [Deployment](docs/deployment.md#make-it-the-keyboard).

**3. Try it** – the setup screen has a test form: item number, quantity, weight, phone,
best-before date, PIN and e-mail. Every field opens the matching keys.

**4. Configure** – start from a template in [`examples/`](examples):

| Template | Use case |
|---|---|
| [`minimal.json`](examples/minimal.json) | German QWERTZ letters, everything else default |
| [`warehouse-gloves.json`](examples/warehouse-gloves.json) | High contrast, 135 % keys, calculator pad, scan key, sound and vibration, admin password (change it!) |
| [`terminal-emulation.json`](examples/terminal-emulation.json) | Dark theme, F-key row, Esc key and a *Host* tab with F13–F24, Tab, Esc and *Send* (Enter) |
| [`terminal-5250.json`](examples/terminal-5250.json) | The same with the keys of a 5250 terminal: *Send* (right Ctrl), *Reset*, *Attn*, *SysReq*, *Field exit*, *Field +*, *Field −* ([details](docs/configuration.md#keys-for-5250-terminals)) |
| [`custom-layout.json`](examples/custom-layout.json) | A *Pick* tab with OK / Skip / Short / Damaged / Scan / Numbers |
| [`classic-keys.json`](examples/classic-keys.json) | No tab bar: `?123` / `ABC` keys, AZERTY with number row, DataWedge trigger |
| [`remote-desktop.json`](examples/remote-desktop.json) | Ctrl, Win and Alt above the letters and an *RDP* tab with Ctrl+Alt+End, Alt+Tab, Win+R … ([details](docs/configuration.md#ctrl-win-and-alt)) |
| [`app-profiles.json`](examples/app-profiles.json) | Other keys per app: 7-8-9 for quantities, Fn for the terminal emulation, Ctrl/Win/Alt for remote desktop ([details](docs/configuration.md#appprofiles--app-profiles)) |
| [`snippets.json`](examples/snippets.json) | Ready-made texts with shortcuts ([details](docs/configuration.md#snippets--snippets)) |

A configuration without `"configVersion": 3` keeps the defaults of 2.1 for everything it leaves out
(tabs instead of the toolbar, no suggestions …), so configurations written for 2.1 work unchanged.
Add `"configVersion": 3` for today's Gboard-like defaults –
[`configVersion`](docs/configuration.md#configversion--defaults-of-21-or-todays).

Deploy it as managed configuration (key `config_json`) or as a file – over USB (open the app once so
the folder exists; the keyboard picks the file up the next time it opens):

```bash
adb push examples/warehouse-gloves.json /sdcard/Android/data/de.ictbaden.industrialkeyboard/files/industrialkeyboard.json
```

Configuration broadcasts (StageNow) are only accepted with the admin password or on devices managed by an EMM –
see [Deployment](docs/deployment.md#broadcast-intent-stagenow-adb).

All options, including step by step for **SOTI MobiControl**: [Deployment](docs/deployment.md).

## ⌨️ Function keys

<p align="center">
  <img src="docs/images/function-keys.png" alt="F1–F12, F13–F24 with Shift and the optional function key row" width="100%">
</p>

The **Fn** tab holds F1–F12, Esc, Ins, Del, Home, End, PgUp, PgDn and the arrow keys. **Shift**
turns the top rows into **F13–F24** for one key (double tap: until you tap Shift again).
Android has key codes for F13–F24 only from Android 16 on, so F13–F24 are sent as Shift + F1…F12 on every
Android version – the mapping 5250 terminal emulators use. Prefer the keys always in
view? Switch on the **function key row** above the letters (`appearance.functionRow`). Every
key is also available as a macro: `{F1}` … `{F24}`, `{ESC}`, `{PGDN}`, … – and so are keys the tab does
not have, such as right Ctrl, AltGr and the Enter of a number pad ([macros](docs/configuration.md#macros)).

## 🎨 Themes

<p align="center">
  <img src="docs/images/themes.png" alt="Light, dark and high-contrast theme" width="100%">
</p>

```json
{ "appearance": { "theme": "contrast", "accentColor": "#FFD600", "keyHeight": 130 } }
```

## 🔫 Scanning

- **Scan tab and scan key** – tap to read one barcode, hold for continuous scanning. The
  keyboard pulls the scanner's soft trigger: Zebra DataWedge and Honeywell are detected
  automatically, any other scanner app can be triggered with an intent. On devices without a scan engine
  the camera opens in place of the keys.
- **Scan results** – the scanner usually types the barcode itself (keystroke output, the
  recommended way). If your scanner can only send a broadcast, switch on `scanner.input` and the
  keyboard types the data into the focused field, followed by Enter or Tab. It is off by default
  because Android does not tell the keyboard which app sent a broadcast; restrict the senders with
  `scanner.input.permission` or `allowedPackages` where you can. Scans never go into password fields.

Details and a DataWedge example: [Scanner & app integration](docs/integration.md).

## 🧩 Custom layouts

```json
{
  "customLayouts": [{
    "id": "picking",
    "label": "Pick",
    "rows": [
      [{ "label": "OK", "output": "OK{ENTER}", "width": 2, "style": "accent" }, { "label": "Skip", "output": "SKIP{ENTER}", "width": 2 }],
      [{ "label": "Scan", "output": "{SCAN}", "width": 2, "style": "function" }, { "label": "Numbers", "output": "{SHOW:numeric}", "width": 2 }]
    ]
  }]
}
```

Each layout becomes a button in the toolbar, or a tab next to *ABC*, *123* and *Fn* if you use the tab bar;
other apps can open it with an intent.
Reference: [Configuration](docs/configuration.md#custom-layouts).

## ⚠️ Limitations

- **Tested on a Zebra HC20 (Android 15) with DataWedge.** Other Zebra models should behave the
  same; other devices are untested.
- **The Honeywell soft trigger is built from the vendor documentation only** and has not been
  tried on a Honeywell device. Reports welcome.
- Spanish, French and Chinese are machine translations, not yet proofread by native speakers.
- Word suggestions come from fixed built-in word lists and learn nothing; there is no swipe typing.
  Dictation uses the device's speech recognizer – without on-device recognition or its language pack,
  the device's speech service may process the audio online (not with `typing.voice` `"offline"` or `"free"`). Devices without one (AOSP) and `typing.voice: "free"`
  use a free offline model (Vosk); it is less accurate and needs a language pack (46 MB) once.

Details: [Limitations](docs/limitations.md).

## 🛠️ Building

Requirements: JDK 17–21 and the Android SDK (compile SDK 37).

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
```

The APK lands in `app/build/outputs/apk/debug/`. Debug builds have the package
`de.ictbaden.industrialkeyboard.debug`, so they install next to the release build. Releases are
built and signed by the [CI](.github/workflows/build.yml): the nightly build of `main` (only when
`main` changed) updates the release [`latest`](https://github.com/ict-baden/industrialkeyboard/releases/tag/latest), a tag
`vX.Y.Z` creates a versioned release with `SHA256SUMS.txt`, a software bill of materials (CycloneDX) and a
[proof of origin](docs/deployment.md#updates-and-signing). The images in `docs/images` are rendered from
the real keyboard code – see [tools/screenshots](tools/screenshots/README.md).

## 📚 Documentation

- [Configuration](docs/configuration.md) – every option of the JSON format, macros, custom layouts
- [Deployment](docs/deployment.md) – install, make it the keyboard, managed configuration, files, StageNow
- [Scanner & app integration](docs/integration.md) – soft trigger, scan broadcasts, intent API
- [Data and privacy](docs/data-and-privacy.md) – what is stored where, which broadcasts the keyboard sends and receives
- [Limitations](docs/limitations.md) – tested devices, what is untested, what it does not do
- [Accessibility](docs/accessibility.md) – TalkBack, large fonts, EN 301 549 basics
- [Error codes](docs/error-codes.md) – codes shown next to error messages, the same in every language
- [Google Play](docs/play-store.md) – store texts, graphics, Play Console answers
- [Changelog](CHANGELOG.md)

---

<sub>
Industrial Keyboard is free and open source software by <b>ICT Baden</b>. &nbsp;·&nbsp;
Licence: <a href="LICENSE">MIT</a> &nbsp;·&nbsp;
Third-party licences: <a href="THIRD-PARTY-NOTICES.txt">THIRD-PARTY-NOTICES.txt</a> &nbsp;·&nbsp;
Support: free via GitHub, guaranteed with a <a href="SUPPORT.md">support contract</a> &nbsp;·&nbsp;
<a href="SECURITY.md">Security</a> &nbsp;·&nbsp;
<a href="https://ict-baden.de/en/products/industrial-keyboard/">Product page</a> &nbsp;·&nbsp;
<a href="https://ict-baden.de/datenschutz/industrialkeyboard/">Datenschutz</a> &nbsp;·&nbsp;
<a href="https://ict-baden.de/impressum/">Impressum</a>
</sub>
