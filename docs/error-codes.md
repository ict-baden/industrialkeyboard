[← README](../README.md)

# Error codes

Every error message shows a code next to the translated text, so a message can be identified in
any of the five languages. Source: [`ErrorCodes.kt`](../app/src/main/java/de/ictbaden/industrialkeyboard/app/ErrorCodes.kt).

| Code | Message (English) | Typical cause |
|---|---|---|
| `IK-0100` | Last provisioning error | A configuration from the MDM, a file or a broadcast was rejected; the detail names the source and the JSON field, one line per source |
| `IK-0101` | Import failed | Invalid configuration in the import file or the scanned QR code (also a damaged `ICTZ1:` text) |
| `IK-0102` | Could not read the file | Import file not readable |
| `IK-0103` | Export failed | Target not writable |
| `IK-0104` | Invalid colour | Accent colour is not `#RRGGBB` |
| `IK-0105` | Invalid (macro) | Unknown token in a programmable key, e.g. `{TABB}` |
| `IK-0200` | Without camera permission the keyboard cannot scan with the camera | The camera permission was denied. Allow it in the Android app settings (Permissions → Camera) or with the EMM |
| `IK-0201` | The camera could not be started | Another app uses the camera, or the device has none. Close the other app and tap scan again |
| `IK-0210` | Without microphone permission the keyboard cannot take dictation | Allow the microphone for Industrial Keyboard (Android settings → Apps → Permissions) or tap 🎤 again and allow it |
| `IK-0211` | Speech recognition is not available for this language | The device's speech recognition does not support the keyboard language, or none is installed |
| `IK-0212` | Speech recognition needs a connection that is not available | The speech service works online and the device is offline; use `typing.voice: "offline"` on devices with on-device recognition |
| `IK-0213` | Not understood | Nothing could be recognised; tap 🎤 and speak again |
| `IK-0214` | No language pack for German / English | Free dictation ([`typing.voice`](configuration.md#typing)) without its language pack while `typing.voiceModelDownload` is off. Import the ZIP in *Settings → Typing*, or let the MDM put the unpacked model into `Android/data/<package>/files/voice-models/` |
| `IK-0215` | The language pack could not be downloaded | No connection, the server (`typing.voiceModelUrl` or GitHub) does not answer or sends an error, or the connection broke off. Try again on Wi-Fi |
| `IK-0216` | The downloaded language pack is not the expected one | Size or SHA-256 differ from the values fixed in the app (wrong file on an own server, damaged download, proxy changing it). Nothing was unpacked; the download is deleted |
| `IK-0217` | The file is not a valid language pack | Imported file is no ZIP with a Vosk model, contains paths outside its folder, unpacks to more than 600 MB or more than 5000 files, or its language cannot be told (top folder like `vosk-model-small-de-…`) |
| `IK-0218` | The language pack could not be stored | Device storage full (about 120 MB are needed while installing). Free storage and try again |
| `IK-0219` | The language pack cannot be loaded | The installed model is damaged or incomplete. Delete it in *Settings → Typing* and download or import it again |
| `IK-0220` | Scan not allowed: Code 128 | Only with [`rejectFeedback`](configuration.md#feedback-for-rejected-scans): a rule of `scanner.data` or `unmatched: "drop"` drops this type of code (or its length or content), or its length is not one of `scanner.camera`. Scan the right label, or change the rules |
| `IK-0221` | No scans into password fields | Only with `rejectFeedback`: a scan broadcast arrived while a password field had the focus. Visible password fields count, too ([integration](integration.md#option-b--the-keyboard-types-it)) |
| `IK-0222` | This field takes no scanned text | Only with `rejectFeedback`: the field takes keys only (`TYPE_NULL`, some terminal emulators). Use the scanner's keystroke output there |
| `IK-0223` | The barcode is too long | Only with `rejectFeedback`: more than 8,192 characters |
| `IK-0106` | The stored configuration cannot be read | Storage error or empty `config.json`: the admin password is unknown, the settings stay locked. Restart; otherwise set the admin password with the EMM (`admin_password`, applied again as long as the file is unreadable) or clear the app's storage |
| `IK-0112` | The change could not be saved | Writing `files/config.json` failed, usually because the device storage is full. The previous configuration stays in use. Free some storage and make the change again; a configuration from the EMM or a file is applied again by itself, a broadcast has to be sent again (its result is `3`) |
| `IK-0107` | Invalid snippet (e.g. "Enter a name", "“mfg” is already used by “…”", "At most 50 snippets") | In the [snippet](configuration.md#snippets--snippets) editor: name or text missing or too long (40 / 2000 characters), shortcut not 2–16 letters or already used by another snippet, an own snippet with more than text, `{TAB}` and `{ENTER}`, or the list is full (100 of the organisation, 50 own). Macro errors in the text show `IK-0105` |
| `IK-0108` | Your snippets could not be read and were reset | The file of the user's own snippets (`files/user-snippets.json`) was damaged. It starts empty; the broken copy is kept as `user-snippets.json.invalid` |
| `IK-0109` | Your snippet could not be saved | Writing `files/user-snippets.json` failed, usually because the device storage is full (or the list changed in another window meanwhile). The editor stays open with what was entered; free some storage and tap *Save* again. The list on the device is unchanged |
| `IK-0110` | Not a Gboard dictionary export or word list (…) | Import into the [personal dictionary](configuration.md#typing): the file is larger than 1 MB, a ZIP without `dictionary.txt` (or with more than 32 entries), empty, or text without the Gboard header and without tab-separated lines. The reason in brackets is in English. Nothing was imported |
| `IK-0111` | The personal dictionary could not be saved / invalid word | Writing `files/personal-dictionary.json` failed (storage full), the list is full (5000 words), or in the word editor: word empty or longer than 64 characters, shortcut longer than 16 characters or with spaces, unknown language |

Validation details of a configuration (e.g. `keys.numeric.p1: unknown token {TABB}`) stay in
English because they quote JSON field names and tokens. The result text of the
`INSTALL_CONFIG` broadcast is English too: it is read by scripts, not by people.
