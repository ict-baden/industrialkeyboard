[← README](../README.md)

# Google Play

How Industrial Keyboard gets into Google Play, and what to answer in the Play Console.

- [What is in the repo](#what-is-in-the-repo)
- [Before the first upload](#before-the-first-upload)
- [App signing](#app-signing)
- [Play Console answers](#play-console-answers)
- [Publishing a version](#publishing-a-version)
  - [Automatic release](#automatic-release)
  - [Automatic upload](#automatic-upload)

## What is in the repo

| Path | Content |
|---|---|
| `fastlane/metadata/android/<locale>/` | Title, short and full description in `en-US`, `de-DE`, `es-ES`, `fr-FR`, `zh-CN` (limits: 30, 80, 4000 characters) |
| `fastlane/metadata/android/en-US/images/` | Hi-res icon 512 × 512, feature graphic 1024 × 500, six phone screenshots 1080 × 1920. Play shows them for every language. |
| Release `vX.Y.Z` | `IndustrialKeyboard-X.Y.Z.aab` – the App Bundle for Play, signed by the CI |

The folder layout is the one of [fastlane supply](https://docs.fastlane.tools/actions/supply/),
so the texts can later be uploaded automatically. Until then, copy them into the Play Console.

The graphics are rendered from the real UI like the documentation images: run the steps in
[tools/screenshots](../tools/screenshots/README.md); `compose.py` also writes the Play graphics.
Captions are in `PLAY_SCREENS` at the end of `compose.py`.

## Before the first upload

Done once, by a person with access to the company accounts:

1. **Developer account** as an organisation (ICT Baden GmbH, needs a D-U-N-S number). An
   organisation account does not need the 14-day closed test with 12 testers that new personal
   accounts need.
2. **Package name** is final once the app exists in Play: `de.ictbaden.industrialkeyboard`.
   The domain `ict-baden.de` belongs to ICT Baden.
3. **Privacy policy URL:** `https://ict-baden.de/datenschutz/industrialkeyboard/` (German and
   English, matching [Data and privacy](data-and-privacy.md)). It must be online before the app
   is submitted.
4. **Contact details** for the store listing: e-mail (e.g. `support@ict-baden.de`), website.
5. **Translations** of the app and of the store texts read by native speakers (Spanish, French
   and Chinese are machine translations so far).

## App signing

Play signs the apps it delivers with its *app signing key*; we upload with an *upload key*.
The CI signs the App Bundle with our release key (secret `ANDROID_KEYSTORE`).

Decision: **our release key is also the app signing key**, so Play and
MDM/GitHub APKs carry the same signature and devices can switch between both sources.

At the first upload, in *Setup → App signing* (or when creating the first release):

1. Choose *Use a different key* → *Export and upload a key from Java keystore*.
2. Download Google's `pepk.jar` and the encryption key shown there, then run the command the
   Console shows with our keystore (the file behind the `ANDROID_KEYSTORE` secret), alias and
   password. It writes an encrypted ZIP; upload it.
3. Upload key: if the Console offers it, keep our key as upload key too, then the CI-signed
   `.aab` can be uploaded as it is. If it insists on a separate upload key, the CI needs a second
   keystore secret for the App Bundle – a small change in `.github/workflows/build.yml`.

This can only be done by someone with the keystore file and password; it cannot be changed later.

## Play Console answers

**App details:** category *Tools*, tags e.g. *Keyboard*, *Enterprise*. Free, no in-app
purchases.

**App access:** all functions are available without login. For the review: open the app, tap
*Enable* and *Select*, then try the keyboard in the test form on the same screen. The settings
have no password until one is configured.

**Ads:** the app contains no ads.

**Content rating (IARC questionnaire):** category *Utility, productivity, communication or
other*. Violence, sexuality, language, controlled substances, gambling: no. User interaction /
sharing of user content: no. Internet access: only to download a language pack for offline dictation on request (no user content is sent).

**Target audience:** 18 and over; not designed for children.

**News app:** no. **Government app:** no. **Financial features:** none. **Health:** none.

**Data safety:**

- *Does the app collect or share user data?* **No.** The only network use is the download of a
  language pack of the free offline dictation when the user taps *Download* (an https `GET` of a
  fixed file, no identifiers sent); Google's definition of "collect" (data sent off the device) is
  not met by it. The app itself sends no audio, typed or recognised text. With `typing.voice: "auto"` and
  no recognition on the device it uses Android's `SpeechRecognizer` with the device's speech service
  (e.g. Google), which may work online under its own privacy terms: the app never gets the audio, and
  the dictation panel names the service. Check at each change of the form whether Google still sees it
  that way. It stores nothing that is typed in other apps; word
  suggestions come from built-in word lists. Only its own configuration, the snippets users enter
  and the words of the personal dictionary are stored on the device
  ([data-and-privacy.md](data-and-privacy.md)).
- Data deletion: no account, nothing to delete on our side; *Clear storage* removes everything
  on the device.

**Keyboard:** Android shows its own warning that an input method can read what is typed; the
store text says that nothing is stored or sent. There is no extra declaration form for
keyboards.

**Permissions:**

| Permission | Why |
|---|---|
| `VIBRATE` | Key and scan feedback |
| `CAMERA` | Scanning barcodes with the camera on devices without a scan engine (`scanner.trigger` `auto` or `camera`). Asked only when the user taps scan (or imports a configuration QR code) the first time. The pictures are decoded on the device and never stored or sent |
| `RECORD_AUDIO` | Dictation inside the keyboard (`typing.voice`). Only while the dictation panel is open; the audio goes to the device's speech recognition (its speech service may work online) or to the free offline model inside the app (recognised on the device, in memory). It is neither collected, stored nor sent by the app. Data safety: audio is processed on the device / by the device's speech service, not collected ("processed ephemerally") |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Only to download a language pack of the free offline dictation (Vosk model, 41–46 MB) when the user taps *Download*, and to warn before a download over mobile data. No other network code; ML Kit's usage statistics stay disabled (its `datatransport` upload backend is removed from the manifest, checked by `NetworkManifestTest`). Data safety: nothing collected or shared |
| `NFC` | Typing NFC tags (UID or stored text) into the focused field (`scanner.nfc`). Only while the keyboard is open in a field |

The input method service is bound with `BIND_INPUT_METHOD` (granted by the system when the user
enables the keyboard). No sensitive permissions that need a declaration form. Data safety: the
camera pictures are processed on the device only and not collected. Text recognition (OCR) uses Google ML Kit with the model inside the app;
it also runs on the device only. ML Kit's usage statistics are not sent: the app keeps the internet
permission only for the language pack download and removes the upload backend of Google's
`datatransport` library, which ML Kit uses for its statistics (check: the merged manifest has no
`backend:…CctBackendFactory` meta-data; logcat shows "Unknown backend for cct" instead of uploads).
**Data safety form:** still "No data collected, no data shared"; the INTERNET permission now
appears in the Play Console for the bundle.

## Store listing

Published 2026-11-06: [https://play.google.com/store/apps/details?id=de.ictbaden.industrialkeyboard](https://play.google.com/store/apps/details?id=de.ictbaden.industrialkeyboard). Play and the MDM/GitHub APKs
carry the same signature, so devices can switch between the sources.

## Publishing a version

The CI uploads to Google Play by itself once the secret `PLAY_SERVICE_ACCOUNT_JSON` exists
(see [Automatic upload](#automatic-upload)):

| What happens | Google Play |
|---|---|
| **A pull request is merged into `main`** | ***Production*** – the merge sets the tag by itself, see [Automatic release](#automatic-release) |
| Tag `vX.Y.Z` | *Production*, full rollout once Google has reviewed it (usually within days) |
| Tag with a hyphen (`vX.Y.Z-rc1`) | *Internal testing* |
| Direct push to `main` | Nothing, it is only built and tested. With `[voll]` in the message of the last commit: *Internal testing* |
| Every night if `main` has changed, or *Actions → Build → Run workflow* on `main` | *Internal testing*, rolled out to the internal testers at once |

*Production* reaches every device with the app from Google Play, without stages. A version cannot be taken back,
only be replaced by a newer one. There are two ways to it; use one of them, not both:

**With a pull request:** keep the section *Unveröffentlicht* of `CHANGELOG.md` and the short Play release notes in
`play/whatsnew/whatsnew-de-DE` and `whatsnew-en-US` (at most 500 characters each; the CI fails on longer ones) up to
date in the pull request, then merge it.

**By hand,** after direct pushes to `main`:

1. Rename the section *Unveröffentlicht* to `[X.Y.Z] – date` and put a new, empty `## [Unveröffentlicht]` above it.
   Without it the next automatic release stops with an error. Set `versionName` to X.Y.Z, update the Play release notes.
2. Push an annotated tag whose message is the changelog section in English:
   `git tag -a vX.Y.Z -F notes.md --cleanup=verbatim`.
3. Raise `versionName` on `main` to the next patch version.

Either way the CI builds and signs APK and App Bundle, attaches both to the GitHub release and uploads the bundle to
*Production*. Google reviews it; the review status is under *Publishing overview*. Any other tag, such as
`voice-models-1` for the language packs, starts nothing.

Without the secret nothing goes to Play: upload the `.aab` from the GitHub release by hand under
*Testing → Internal testing*, then promote it to *Production*.

Before the first production upload of a new version, check *Release dashboard → supported devices*
in the internal test: a permission without `<uses-feature android:required="false">` (camera, microphone)
or a missing processor type silently drops devices.

The App Bundle contains the R8 mapping file, so *Android vitals → Crashes and ANRs* shows readable
stack traces without uploading anything else. The same mapping is in the GitHub release as
`IndustrialKeyboard-<version>-mapping.txt` for crash logs collected elsewhere (`retrace`).

The `versionCode` is the CI run number plus 100 (the run number started again at 1 once; the
offset keeps it above every earlier build), so every build is higher than the one before. Play
refuses an App Bundle whose `versionCode` was uploaded already – use a new tag, not a re-run.

### Automatic release

[`auto-release.yml`](../.github/workflows/auto-release.yml) makes a version out of **every merged pull request**: it takes
`versionName` from `app/build.gradle.kts`, gives the section *Unveröffentlicht* of the changelog this version and the
date, sets the tag `vX.Y.Z`, starts the full build for it and raises `versionName` on `main` to the next patch version.

- **No release:** put `[kein Release]` into the title of the pull request or give it the label `kein-release`, both
  *before* merging. Direct pushes to `main` never release, nor do changes only to documentation (`*.md`, `docs/`, `LICENSE`)
  or only below `.github/`. What has been merged that way goes out with the next release.
- **Dependabot** sets the label itself (`.github/dependabot.yml`), so library updates wait for the next release.
- **Larger step** (2.4.x to 2.5.0): raise `versionName` by hand before merging; the workflow only counts the last number up.
- **By hand:** *Actions → Auto-Release → Run workflow*, or `gh workflow run auto-release.yml --ref main`. This releases
  the current state of `main`, for example after direct pushes. The entries have to be under *Unveröffentlicht*.
- **Release text on GitHub:** the German changelog section under the heading "Changes (German)". For an English text set
  the tag by hand, see above.
- **Play release notes** that nobody has changed since the last version are replaced by "Fixes and updates."
  (`.github/scripts/whatsnew.sh`), so that Play does not show old news with a new version. With a tag set by hand they are
  taken as they are.

### Automatic upload

Done once, by a person with admin access to the Play Console:

1. [Google Cloud Console](https://console.cloud.google.com/) → a project for ICT Baden → enable the
   *Google Play Android Developer API*.
2. *IAM & Admin → Service accounts* → create one (e.g. `play-upload`) → *Keys → Add key → JSON*.
3. Play Console → *Users and permissions* → invite the service account's e-mail address, access
   to **Industrial Keyboard** only, permissions *Release to production, exclude devices, and use Play App
   Signing* and *Release apps to testing tracks*.
4. GitHub → repository → *Settings → Secrets and variables → Actions* → new secret
   `PLAY_SERVICE_ACCOUNT_JSON` with the content of the JSON file. Delete the file afterwards.

One service account can serve both apps (Industrial Keyboard and Industrial Kiosk Browser): give it
access to both and store the same secret in both repositories, or once as an organisation secret.
The upload uses [r0adkll/upload-google-play](https://github.com/r0adkll/upload-google-play), pinned
to a commit because it handles the key.
