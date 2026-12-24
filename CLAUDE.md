# CLAUDE.md – Industrial Keyboard

Industrial Keyboard: Bildschirmtastatur (Android-Eingabemethode) für robuste Geräte von Zebra und Honeywell – große Tasten für Handschuhe, Scan-Trigger, F1–F24 für Terminal-Emulation, Konfiguration per MDM.

Projekt von ICT Baden. Es gelten die internen Richtlinien von ICT Baden (im Text als „Richtlinie NN“ genannt); was für Beiträge von außen gilt, steht in [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Bauen und testen

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell ime enable de.ictbaden.industrialkeyboard.debug/de.ictbaden.industrialkeyboard.ime.KeyboardService
adb shell ime set de.ictbaden.industrialkeyboard.debug/de.ictbaden.industrialkeyboard.ime.KeyboardService
```

JDK 17–21, Android SDK mit Compile-SDK 37. Unter Windows `sdk.dir` in `local.properties` mit `C\:/…` schreiben, sonst schlägt Lint fehl.

## Aufbau

- `app/src/main/java/de/ictbaden/industrialkeyboard/`
  - `ime/` – Eingabemethode (`KeyboardService`), Seitenwahl nach Feldtyp (`FieldPolicy`)
  - `layout/` – Tastenlayouts und Makros (`{TAB}`, `{F13}` …)
  - `ui/` – auf Canvas gezeichnete Tasten, Tab-Leiste, Scan-Pad, Popups
  - `config/` – JSON-Konfiguration, Speicher, Provisionierung (Managed Config, Datei, Broadcast)
  - `api/` – Intent-API (`INSTALL_CONFIG`, `SHOW_TAB`)
  - `scanner/` – Soft-Trigger für DataWedge, Honeywell, Intent
  - `app/` – Einrichtung und Einstellungen mit Info-Bereich
- `app/src/test/` – Unit-Tests (JUnit, Robolectric mit `@Config(sdk = [35])`, weil SDK 36 Java 21 bräuchte)
- `docs/` – Doku auf Englisch, Bilder in `docs/images/` (aus dem echten Code gerendert, siehe `tools/screenshots/`)
- `examples/` – Konfigurationsvorlagen, werden von `ExamplesTest` geprüft

## Besonderheiten

- Paketname `de.ictbaden.industrialkeyboard`, Debug `….debug` (Richtlinie 12). Intent-Actions hängen am Paketnamen und sind öffentliche API – nicht nebenbei ändern.
- Release-APKs signiert nur die CI mit dem Schlüssel aus den Secrets `ANDROID_KEYSTORE` (Base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Ohne Schlüssel baut und testet die CI nur. Die CI vergleicht das Zertifikat jeder signierten APK mit `RELEASE_CERT_SHA256` in `.github/workflows/build.yml` und bricht bei einer Abweichung ab.
- `LICENSE` und `THIRD-PARTY-NOTICES.txt` werden beim Bauen als Assets in die APK kopiert (Info-Bereich). Neue oder geänderte Abhängigkeit → Liste „Components“ in `THIRD-PARTY-NOTICES.txt` nachziehen (Version und Lizenz), bei einer neuen Bibliothek auch den Teil mit Quelle und Copyright. Die CI prüft das (`.github/scripts/check-notices.sh`) und schreibt daraus die SBOM (`sbom.py`).
- CameraX bleibt bei 1.5.x, bis eine neuere Version mit echten Kameras geprüft ist: Ab 1.6 hat sie einen neuen Unterbau. zxing-cpp verlangt 1.6, deshalb ist `androidx.camera` dort ausgeschlossen (`app/build.gradle.kts`).
- CI (`.github/workflows/build.yml`): Bauen und Signieren laufen mit einem Token, das nur lesen darf; veröffentlicht wird im Job `release`. Actions nur mit Commit-SHA und Version als Kommentar eintragen. Skripte in `.github/scripts/`, dazu `test-scripts.sh` (läuft auch in Git Bash). Gradle anheben mit `./gradlew wrapper --gradle-version X --gradle-distribution-sha256-sum <Summe>`.
- Neue Option: Tabellen und vollständiges Beispiel in `docs/configuration.md` nachziehen, bei einem MDM-Schlüssel (`res/xml/app_restrictions.xml`) auch `docs/deployment.md`; `RestrictionsSchemaTest` vergleicht das. Eine Schema-Vorgabe ist gleich der in `KeyboardConfig`. Ausnahmen sind `autocorrect` und `symbol_hints`: so lassen, sonst ändert ein EMM, das jede Option sendet, Geräte im Einsatz.
- Honeywell-Trigger ist nur nach Herstellerdoku gebaut, nicht an einem Gerät getestet. Getestet an Zebra HC20 (Android 15) mit DataWedge.
- Oberfläche mehrsprachig nach Richtlinie 13: `res/values/strings.xml` (Englisch) plus `values-de`, `-es`, `-fr`, `-zh-rCN`. Kein Text fest im Code; neue Texte in allen fünf Dateien anlegen (Lint meldet fehlende). Französisch mit geschütztem Leerzeichen (U+00A0) vor `: ? ! ;`. Sprache per `language` in der Konfiguration, `AppLanguage` wendet sie an. Fehlermeldungen mit Code `IK-xxxx` (`app/ErrorCodes.kt`, `docs/error-codes.md`).
- Release-Builds laufen durch R8 (`isMinifyEnabled`, `isShrinkResources`, Regeln in `app/proguard-rules.pro`). Wer Reflection, Klassennamen in Strings oder `getIdentifier` einführt, braucht dort eine Keep-Regel; danach die Release-APK einmal auf Gerät oder Emulator prüfen, R8-Fehler zeigen sich erst zur Laufzeit. Die `mapping.txt` liegt im Release (`<Name>-<version>-mapping.txt`) und im `.aab`.
- Google Play: Store-Texte und -Grafiken in `fastlane/metadata/android/`, Anleitung und Console-Antworten in `docs/play-store.md`. Die CI legt bei Tags zusätzlich das signierte `.aab` ins Release. Mit dem Secret `PLAY_SERVICE_ACCOUNT_JSON` lädt die CI selbst hoch: Tag `vX.Y.Z` → Produktion nach Googles Prüfung, Tag mit Bindestrich → interner Test, voller Build von `main` (nachts bei Änderungen, von Hand, mit `[voll]` in der Commit-Nachricht) → interner Test. Ein normaler Push auf `main` baut und testet nur. Play-Kurztexte in `play/whatsnew/` (je höchstens 500 Zeichen) vor jedem Release pflegen.

## Regeln

- Commit-Nachrichten auf Deutsch.
- Ein Release geht ohne Staffelung an alle Geräte aus Google Play. Es gibt zwei Wege, nie beide zugleich (`docs/play-store.md`, „Publishing a version“):
  - **Pull Request:** Jeder Merge wird ein Release (`auto-release.yml`): Der Abschnitt „Unveröffentlicht“ bekommt Version und Datum, danach steigt `versionName` auf die nächste Patch-Version. Nichts davon von Hand vorwegnehmen; nur für einen größeren Schritt `versionName` im Pull Request anheben. Ohne Release: `[kein Release]` im Titel oder Label `kein-release`, vor dem Merge. *Run workflow* macht dasselbe mit dem Stand von `main`.
  - **Direkt:** Änderungen auf `main` pushen, Abschnitt „Unveröffentlicht“ in die Version umbenennen, `versionName` anheben, dann annotierter Tag, dessen Nachricht der CHANGELOG-Abschnitt auf Englisch ist (`git tag -a vX.Y.Z -F notes.md --cleanup=verbatim`); die CI setzt ihn als Release-Text vor die Dateiliste. Danach `versionName` auf main gleich auf die nächste Patch-Version heben, damit CI-Builds nicht älter heißen als das Release.
- `## [Unveröffentlicht]` bleibt im `CHANGELOG.md` immer stehen, auch leer: Ohne die Überschrift bricht Auto-Release ab.
