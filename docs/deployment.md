# Deployment

Three things have to reach a device: the **app**, the decision that it is **the keyboard**,
and – optionally – a **configuration** ([reference](configuration.md),
[templates](../examples)). The configuration is always the same JSON document; only the
transport differs.

| Method | Suited for | Configuration |
|---|---|---|
| [Managed configuration](#managed-configuration-all-emms) | SOTI, Intune, Workspace ONE, … (Android Enterprise) | key `config_json` |
| [Configuration file](#configuration-file) | SOTI File Sync, Zebra StageNow/MX, adb | `industrialkeyboard.json` |
| [Broadcast intent](#broadcast-intent-stagenow-adb) | Zebra StageNow (Intent CSP), scripts, adb | extra `config` |

|  |  |
|---|---|
| Package | **`de.ictbaden.industrialkeyboard`** |
| Input method (class) | **`de.ictbaden.industrialkeyboard.ime.KeyboardService`** |
| Input method id (adb) | `de.ictbaden.industrialkeyboard/.ime.KeyboardService` |

## Install the app

Add the APK from the [releases](../../../releases/latest) to your EMM's app catalog and assign it,
or install it over USB:

```bash
adb install -r IndustrialKeyboard-<version>.apk
```

The app needs no permissions apart from vibration, NFC, network (only to download a language pack
of the free offline dictation on request, see below) and – asked on first use – the camera (camera
scan on devices without a scan engine) and the microphone (dictation, `typing.voice`). To grant them ahead of time, use your EMM's permission policy (or
`adb shell pm grant de.ictbaden.industrialkeyboard android.permission.CAMERA` / `android.permission.RECORD_AUDIO`).
To forbid dictation, set `typing.voice: "off"`; to keep it off the device's speech service, which may
work online, `"offline"` or `"free"`. For devices that must never connect: set
`typing.voiceModelDownload: false` (MDM key `voice_model_download`) and provide the language pack
yourself – unpacked into `Android/data/de.ictbaden.industrialkeyboard/files/voice-models/de/`
([details](configuration.md#free-offline-dictation)) – or block the app in the firewall; nothing
else in the app uses the network.

## Make it the keyboard

Android only uses a keyboard after it has been **enabled** and **selected**.

**On the device** – open *Industrial Keyboard*: step 1 **Enable** opens the system's keyboard
list (switch on *Industrial Keyboard*, confirm the standard Android notice), step 2 **Select**
opens the keyboard picker. The status at the top turns green: *Active keyboard*.

**Over USB:**

```bash
adb shell ime enable de.ictbaden.industrialkeyboard/.ime.KeyboardService
adb shell ime set de.ictbaden.industrialkeyboard/.ime.KeyboardService
adb shell settings get secure default_input_method   # check
```

**Zebra devices (StageNow, or any EMM that delivers MX XML)** – UI Manager:

| Setting | Value |
|---|---|
| Set Default Input Method? | Change Current Input Method |
| Select a Default Input Method Option | User defined Input Method |
| Package name of input Method | `de.ictbaden.industrialkeyboard` |
| Class name of input Method | `de.ictbaden.industrialkeyboard.ime.KeyboardService` |

```xml
<wap-provisioningdoc>
  <characteristic type="UiMgr">
    <parm name="InputMethodAction" value="1" />
    <characteristic type="InputMethodDetails">
      <parm name="InputMethodOption" value="4" />
      <parm name="InputMethodPackageName" value="de.ictbaden.industrialkeyboard" />
      <parm name="InputMethodClassName" value="de.ictbaden.industrialkeyboard.ime.KeyboardService" />
    </characteristic>
  </characteristic>
</wap-provisioningdoc>
```

**Android Enterprise policies** – if your EMM restricts the *permitted input methods*, add
`de.ictbaden.industrialkeyboard` to the list. Some EMMs can also set the default
keyboard on fully managed devices; otherwise select it once on the device as described above.

## Managed configuration (all EMMs)

The app ships a schema that every EMM with Android Enterprise support shows:

| Key | Type | Effect |
|---|---|---|
| `config_json` | String | **Complete configuration** (contents of a JSON file from `examples/`). Takes precedence over the keys below. Without `"configVersion": 3` the options it leaves out keep the defaults of 2.1 ([`configVersion`](configuration.md#configversion--defaults-of-21-or-todays)) |
| `language` | Choice | Automatic (device language), English, Deutsch, Español, Français, 简体中文 |
| `theme` | Choice | System, Light, Dark, High contrast |
| `alphabet` | Choice | Automatic (system language), QWERTY, QWERTZ, AZERTY, Nordic, Spanish |
| `numeric_order` | Choice | Phone (1-2-3 at the top) or Calculator (7-8-9 at the top) |
| `scan_tab` | Bool | Show the scan tab, and the tile *Scan* in ⊞ (default on) |
| `function_tab` | Bool | Show the function key tab, and the tile *Function keys* in ⊞ (default on) |
| `sound` | Bool | Click sound (default off) |
| `vibrate` | Bool | Vibration (default on) |
| `suggestions` | Bool | Word suggestions (default on) |
| `next_word` | Bool | Next-word suggestions after a space (default on) |
| `clipboard_history` | Bool | Clipboard history in memory for the 📋 panel (default off) |
| `text_editing` | Bool | Tile *Text editing* in the ⊞ menu: arrows, select, cut, copy and paste (default on) |
| `autofill_suggestions` | Bool | Android 11+: chips of the autofill service (e-mail, address, password) above the keys (default on) |
| `system_dictionary` | Bool | Words and shortcuts of Android's user dictionary in the suggestions (default on) |
| `personal_dictionary` | Bool | Words of the keyboard's own personal dictionary (added or imported from Gboard by the user) in the suggestions (default on) |
| `voice` | Choice | Dictation: Automatic, On the device only, Free model only, Off ([`typing.voice`](configuration.md#typing), default Automatic) |
| `voice_model_download` | Bool | The free offline dictation may download its language packs when the user taps the button (default on); off = only import or the MDM folder ([details](configuration.md#free-offline-dictation)) |
| `voice_model_url` | String | Own https:// server for the language packs (`typing.voiceModelUrl`); empty = unchanged |
| `snippets_enabled` | Bool | [Snippets](configuration.md#snippets--snippets) in ⊞, the bar and as shortcut suggestions (default on) |
| `snippets_shortcuts` | Bool | Typed shortcuts offer their snippet (default on) |
| `snippets_button` | Bool | Own snippets button in the toolbar or as the last tab (default off) |
| `snippets_allow_user` | Bool | Users may add their own snippets (default on) |
| `snippets_json` | String | The organisation's snippets as a JSON **array** in the format of `snippets.items`, e.g. `[{"label":"Lagerplatz A-01","text":"A-01-03{TAB}"}]`; replaces the list. Empty = unchanged, `[]` = no snippets. Errors are reported like the other keys (`snippets_json[0].label is missing`). Some EMMs limit the length of a string: put big lists into the configuration file |
| `quick_toggles` | String | [Quick toggles](configuration.md#quicktoggles--quick-toggles-on-the-device) users may change: comma-separated `glove`, `contrast`, `scanner`, `sound`; `none` = none; empty = unchanged (default of the configuration: glove, contrast, sound). Unknown names are reported as provisioning error |
| `top_bar` | Choice | Above the keys: toolbar like Gboard or tabs. Default `unchanged`: the current setting stays, so a configuration stored by 2.1 keeps the tabs even when the EMM sends every key with its default |
| `one_handed` | Choice | One-handed mode: off, left, right |
| `autocorrect` | Bool | Autocorrection on space (default off; without the key a new installation has it on, see [below](#two-defaults-that-differ-from-the-app)) |
| `emoji_key` | Bool | Emoji key next to the space bar (default on) |
| `symbols_key` | Bool | `?123` key at the left of the bottom row of the letters, also with the tab bar (default on) |
| `symbol_hints` | Bool | Small symbols on the second and third letter row, typed with a long press ([`appearance.symbolHints`](configuration.md#appearance), default on; without the key a new installation has them off, see [below](#two-defaults-that-differ-from-the-app)) |
| `key_borders` | Bool | Letter keys drawn as tiles; off = only the letters, like Gboard without key borders (default on) |
| `delete_gesture` | Bool | Swipe left from Backspace deletes whole words (default on) |
| `scan_prefix` | String | Macro typed before every barcode ([`scanner.data.prefix`](configuration.md#scannerdata--scan-data-formatting)); empty = unchanged |
| `scan_suffix` | String | Macro typed after every barcode instead of Enter/Tab (`scanner.data.suffix`); empty = unchanged |
| `scan_reject_feedback` | Bool | Message, tone and vibration when a scan is not typed ([`scanner.data.rejectFeedback`](configuration.md#feedback-for-rejected-scans), default off) |
| `camera_aim` | Choice | Camera aiming: frame, crosshair (pick list), anywhere |
| `camera_continuous` | Bool | Camera stays open and types every new code (default off) |
| `camera_symbologies` | String | Barcode types for the camera, comma-separated, e.g. `ean13,code128,qr`; empty = unchanged |
| `ocr_mode` | Choice | Text recognition: tap a line or take it automatically by pattern ([`scanner.ocr`](configuration.md#scannerocr--text-recognition-ocr)) |
| `ocr_pattern` | String | Regular expression for the pattern mode; empty = unchanged. Pattern mode without a pattern is reported as provisioning error |
| `nfc_enabled` | Bool | Type NFC tags (default on) |
| `nfc_read` | Choice | NFC: text on the tag, else UID / UID / text on the tag ([`scanner.nfc`](configuration.md#scannernfc--nfc-tags)) |
| `lift_to_type` | Bool | With TalkBack, the keyboard itself types the key when the finger is lifted (default off: TalkBack's typing preference decides, [`accessibility.liftToType`](configuration.md#accessibility--screen-readers-and-large-fonts)) |
| `speak_password_keys` | Choice | How a screen reader speaks keys in password fields: only with headphones (default), always, never |
| `follow_font_size` | Bool | Key rows grow with the system font size, up to 130 %, at most 60 % of the screen (default off) |
| `admin_password` | String | Protects the keyboard settings and configuration broadcasts |

The keys are applied as soon as the EMM changes them and whenever the keyboard opens. The
single keys only change their own option; `config_json` replaces the whole configuration.
[App profiles](configuration.md#appprofiles--app-profiles) (`appProfiles`) need `config_json` (or a
file, the broadcast or an import); the single keys cannot carry them. While `config_json` is set,
the single keys – `snippets_json` included – have no effect.
The single keys work on top of the stored configuration, also on one stored by 2.1: what they do
not name keeps its value (and with it the 2.1 behaviour). An EMM that sends every key with its
schema default sets those defaults like explicit values – see
[`configVersion`](configuration.md#configversion--defaults-of-21-or-todays), *Not covered*.
Changes made on the device stay until the EMM sends a changed configuration. Errors (such as
invalid JSON) appear in the keyboard settings under **Configuration → Last provisioning
error**.

### Two defaults that differ from the app

The default is what the EMM console shows for an option nobody has touched. A key the EMM does not send
changes nothing on the device. Two defaults are not what a new installation does by itself:

| Key | Default in the schema | New installation without the key |
|---|---|---|
| `autocorrect` | off | on |
| `symbol_hints` | on | off |

So an EMM that sends every key switches autocorrection off and shows the symbols; one that sends only
what you have set leaves both as they are. Set the two keys yourself if it matters. The defaults stay as
they are on purpose: a different one could switch autocorrection on, on devices that work without it today.

## SOTI MobiControl

Menu names differ between MobiControl versions and device modes (Android Enterprise or
Android+). The flow:

1. **Upload the app** – add the APK to the app catalog as an enterprise app (or as a
   package) and assign it to the devices.
2. **Make it the keyboard** – on Zebra devices deploy the MX XML from
   [above](#make-it-the-keyboard); on other devices select the keyboard once in the setup
   app. If you use a list of allowed keyboards, add the package.
3. **Configuration – option A, managed configuration** (Android Enterprise): open the app
   configuration of the enterprise app and paste the contents of the JSON file into
   `config_json` (or use the single keys).
4. **Configuration – option B, file** (e.g. Android+ with the Zebra agent): put
   `industrialkeyboard.json` into `/enterprise/usr/` with File Sync or a package (Zebra;
   survives an enterprise reset).
5. **Kiosk / lockdown** – the keyboard works in every allowed app without being part of the
   lockdown. Add *Industrial Keyboard* to the allowed apps only if users should open its setup
   screen or settings – or protect the settings with an [admin password](configuration.md#admin-password).
   It is asked for at every visit; leaving the settings locks them again.
6. **Check** – tap into a text field: the keyboard appears with your layout. Number fields
   open the numeric pad.

## Microsoft Intune

1. On Android Enterprise devices the app has to come through **managed Google Play**. Use
   the [listing of ICT Baden](https://play.google.com/store/apps/details?id=de.ictbaden.industrialkeyboard) (approve it for your organisation in managed Google Play).
   **Do not upload the APK as your own private app:** package names are unique in all of Google
   Play, so your upload would take `de.ictbaden.industrialkeyboard` for your developer account,
   and the official app could not use it any more.
2. Create an **app configuration policy** (managed devices), use the configuration designer
   and set `config_json` or the single keys.
3. Allow the keyboard in the device restrictions if you limit input methods, and select it on
   the devices.

## VMware Workspace ONE / other EMMs

Add the app as an internal app or through managed Google Play and set the keys from the table
above in the **app configuration**. Every EMM that supports Android managed configurations
shows the schema automatically.

## Zebra StageNow / MX

| Task | CSP | Settings |
|---|---|---|
| Install the app | AppMgr | Install, APK path |
| Make it the keyboard | UiMgr | see [above](#make-it-the-keyboard) |
| Configuration as a file | FileMgr | target `/enterprise/usr/industrialkeyboard.json` |
| Configuration via intent | Intent | Mode *Immediate*, Action *Broadcast*, Android Action Name `de.ictbaden.industrialkeyboard.action.INSTALL_CONFIG`, Package Name `de.ictbaden.industrialkeyboard`, Class Name `de.ictbaden.industrialkeyboard.api.ApiReceiver`, Extra 0: name `config`, type String, value = the JSON. Extra 1: name `password`, type String – required once an admin password is set; without one, only managed devices accept the broadcast ([details](#broadcast-intent-stagenow-adb)) |
| Barcodes as keystrokes | DataWedge (or the DataWedge app) | a profile for your apps with keystroke output – see [Scanner & app integration](integration.md) |

## Configuration as a QR code

To set up a few devices by hand: configure one keyboard, open **Settings → Configuration → Export
as barcode** and scan the QR code on the next device with **Import from barcode** (camera). The
import asks before it replaces the configuration. Like the JSON export, the code contains the
admin password as a hash.

The code holds only the settings that differ from the defaults and `"configVersion": 3`, so the
import fills in today's defaults for the rest (not those of 2.1), as
plain JSON or compressed as `ICTZ1:` + base64url of raw DEFLATE – whichever is shorter; the line
under the code says which. The JSON file export stays complete. Every place that takes a JSON configuration – file import,
the app-folder file, `/enterprise/usr`, `config_json`, the `INSTALL_CONFIG` broadcast – also takes
the `ICTZ1:` text. Very large configurations (many custom layouts) may not fit a QR code; then the
dialog says so – use the file.

## Configuration file

The keyboard reads `industrialkeyboard.json` from

1. `Android/data/de.ictbaden.industrialkeyboard/files/` (app folder; exists after the
   app or the keyboard has run once)
2. `/enterprise/usr/` (Zebra, persistent)

A file is applied when the keyboard opens, once per change of its timestamp or size. It may be up to
1 MB; larger ones are refused.

Who may write the file decides whether it is trusted:

- `/enterprise/usr/` – always (written by Zebra's MX: StageNow, EMM).
- the app folder – it can be reached over USB, and before Android 11 any app with storage
  permission can read and write it, on managed devices too. So, like the
  [broadcast](#broadcast-intent-stagenow-adb), once an admin password is set the file must
  contain it as top-level `"password"` (the current password, not a new one):
  `{ "password": "change-me", "appearance": { … } }`. Before Android 11 the app folder is
  refused on unmanaged devices; on managed ones other apps could read that password until the
  keyboard deletes the file – use `/enterprise/usr` or the managed configuration there.

A file in the app folder that contains `"password"` or `"adminPassword"` is **deleted once the
keyboard has read it** – applied or refused – so the password does not stay there in plain text.
A refused file is shown under **Configuration → Last provisioning error**; put a corrected file
there (or change or touch a file without password) to try again.
Five wrong passwords lock files in the app folder and broadcasts for 5 minutes; a file arriving
during the lock is tried again afterwards. Any app can cause that lock, see
[below](#broadcast-intent-stagenow-adb).

```bash
adb push examples/warehouse-gloves.json \
  /sdcard/Android/data/de.ictbaden.industrialkeyboard/files/industrialkeyboard.json
```

## Broadcast intent (StageNow, adb)

An explicit broadcast with the JSON in the string extra `config` and the admin password in
`password`.

Any app on the device can send this broadcast, and Android does not tell the keyboard which one
did. So it is only accepted

- with the admin password, once a password is set, or
- while no admin password is set: only on a device managed by an EMM (the app has a managed
  configuration, or the device or work profile has an owner, i.e. Android Enterprise).

On an unmanaged device without a password the broadcast is refused. Set an admin password first
(in the settings, in a configuration file or with the managed configuration key `admin_password`)
or use the [configuration file](#configuration-file).

> **Managed devices without an admin password:** Android does not tell the keyboard which app
> sent the broadcast, so on such a device *every* app can reconfigure the keyboard (and set an
> admin password). Set an admin password with your EMM (`admin_password`) unless you trust every
> app on the device.

After 5 wrong passwords, broadcasts and configuration files in the app folder are refused for
5 minutes (result code `2`). The settings screen counts its own attempts, so an app cannot lock
the administrator out of it.

> **Denial of service:** any app on the device can send 5 broadcasts with wrong passwords, and
> repeat that every 5 minutes, to keep the broadcast and the app folder locked. It learns nothing
> and changes nothing, but your own broadcasts and files are refused meanwhile. This is the price
> of the lock against password guessing. The managed configuration, `/enterprise/usr` and the
> settings screen are not affected – use them if that happens; refusals show up under
> **Configuration → Last provisioning error**.

```bash
adb push examples/warehouse-gloves.json /data/local/tmp/keyboard.json
adb shell 'am broadcast -a de.ictbaden.industrialkeyboard.action.INSTALL_CONFIG -n de.ictbaden.industrialkeyboard/.api.ApiReceiver --es config "$(cat /data/local/tmp/keyboard.json)" --es password change-me'
adb shell rm /data/local/tmp/keyboard.json
```

Result code: `-1` = installed, `2` = refused (admin password missing or wrong, or unmanaged
device without a password), `3` = not installed: invalid
configuration, or the device storage is full (the message names the problem). Failures are also shown
in the keyboard settings under **Configuration → Last provisioning error**.

That line shows one error per source. The error of the managed configuration or of a file stays until
that source is corrected, also when another one was applied meanwhile; the error of a broadcast goes
with the next configuration that is applied.

## Updates and signing

Android only installs an update if the new APK is signed with the same key as the installed
one. Releases from 2.0.0 on are signed with ICT Baden's release key, so they update each other in
place, keeping the configuration. The App Bundle for Google Play is signed with the same key
([details](play-store.md#app-signing)). Check a downloaded APK with `SHA256SUMS.txt` from the
same release (`sha256sum -c --ignore-missing SHA256SUMS.txt`).

From version 2.4 on every release also contains

- a software bill of materials, `IndustrialKeyboard-<version>.cdx.json` (CycloneDX): every library in the app with
  version and licence, for your vulnerability scanner,
- a proof of origin: GitHub certifies that its CI built the files from this repository. Check it with the
  [GitHub CLI](https://cli.github.com/):

```bash
gh attestation verify IndustrialKeyboard-<version>.apk -R ict-baden/industrialkeyboard
```
