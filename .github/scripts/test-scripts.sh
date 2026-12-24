#!/usr/bin/env bash
# Probiert die Skripte der Workflows mit Wegwerf-Ordnern und Attrappen aus: version.sh, check-notices.sh, sbom.py,
# whatsnew.sh, auto-release.sh. Läuft in build.yml und lokal (Git Bash):
#
#   .github/scripts/test-scripts.sh
set -euo pipefail
scripts=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export PYTHONUTF8=1

check() { # Beschreibung, erwartet, tatsächlich
  if [ "$2" != "$3" ]; then printf '::error::%s\n  erwartet: %s\n  war:      %s\n' "$1" "$2" "$3"; exit 1; fi
  echo "ok: $1"
}
code() { "$@" > /dev/null 2>&1 && echo 0 || echo $?; }

# --- Workflows: jede Action ist auf einen Commit festgelegt ---
check "Actions nur mit Commit-SHA" "" \
  "$(grep -nE '^ *(- )?uses:' "$scripts"/../workflows/*.yml | tr -d '\r' | grep -vE '@[0-9a-f]{40} # v[0-9.]+$' || true)"

# --- version.sh: nur Versions-Tags werden ein Release ---
mkdir -p "$work/version/.github/scripts" "$work/version/app"
cp "$scripts/version.sh" "$work/version/.github/scripts/"
echo '        versionName = findProperty("versionName") as String? ?: "2.4.1"' > "$work/version/app/build.gradle.kts"
version() { # Art und Name des Refs -> version code suffix
  : > "$work/output"
  GITHUB_RUN_NUMBER=7 GITHUB_REF_TYPE=$1 GITHUB_REF_NAME=$2 GITHUB_OUTPUT="$work/output" \
    bash "$work/version/.github/scripts/version.sh" > /dev/null 2>&1 || { echo Abbruch; return; }
  cut -d= -f2 "$work/output" | paste -sd' '
}
check "Version aus einem Tag" "2.4.0 107 -2.4.0" "$(version tag v2.4.0)"
check "Version einer Vorabversion" "2.4.0-rc1 107 -2.4.0-rc1" "$(version tag v2.4.0-rc1)"
check "Version auf main" "2.4.1-ci.107 107 " "$(version branch main)"
for tag in voice-models-2 v2.4 v2.4.0.1 'v2.4.0-$(id)' latest; do
  check "Kein Release aus dem Tag $tag" Abbruch "$(version tag "$tag")"
done

# --- check-notices.sh und sbom.py: Gradle als Attrappe ---
mkdir -p "$work/notices/.github/scripts"
cp "$scripts/check-notices.sh" "$scripts/sbom.py" "$work/notices/.github/scripts/"
cd "$work/notices"
cat > gradlew <<'FAKE'
#!/usr/bin/env bash
cat <<'TREE'
releaseRuntimeClasspath - Runtime classpath of /release.
+--- org.jetbrains.kotlin:kotlin-stdlib:2.3.20 -> 2.4.21
|    \--- org.jetbrains:annotations:13.0 -> 23.0.0
+--- org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.9.0
+--- com.google.mlkit:common:18.11.0
\--- net.java.dev.jna:jna:5.18.1 (*)
TREE
FAKE
chmod +x gradlew
notices() { # Zeilen der Liste „Components“
  printf '%s\n' '1. Kotlin' '   Source: https://github.com/JetBrains/kotlin' '' 'Components (checked by the CI)' '' "$@" '' \
    '-------------------------------------------------------------------------------' 'A. Apache License' > THIRD-PARTY-NOTICES.txt
}
kotlin='   org.jetbrains.kotlin:kotlin-stdlib:2.4.21  Apache-2.0'
annotations='   org.jetbrains:annotations:23.0.0  Apache-2.0'
mlkit='   com.google.mlkit:common:18.11.0  LicenseRef-ML-Kit-Terms'
jna='   net.java.dev.jna:jna:5.18.1  LGPL-2.1-or-later OR Apache-2.0'
check_notices() { code bash .github/scripts/check-notices.sh; }
sbom() { code python3 .github/scripts/sbom.py 2.4.0 build/release-dependencies.txt sbom.json; }

notices "$kotlin" "$annotations" "$mlkit"
check "Bibliothek fehlt in der Liste" 1 "$(check_notices)"
notices "$kotlin" "$annotations" "$mlkit" "$jna" '   javax.inject:javax.inject:1  Apache-2.0'
check "Bibliothek nur noch in der Liste" 1 "$(check_notices)"
notices "${kotlin/2.4.21/2.3.20}" "$annotations" "$mlkit" "$jna"
check "Andere Version in der Liste" 1 "$(check_notices)"
notices "${kotlin/  Apache-2.0/}" "$annotations" "$mlkit" "$jna"
check "Bibliothek ohne Lizenz" 1 "$(check_notices)"
printf 'A. Apache License\n' > THIRD-PARTY-NOTICES.txt
check "Liste fehlt ganz" 1 "$(check_notices)"
notices "$kotlin" "$annotations" "$mlkit" "$jna"
check "Liste vollständig" 0 "$(check_notices)"
check "SBOM entsteht" 0 "$(sbom)"
check "SBOM nennt jede Bibliothek mit Lizenz" \
  "common ML Kit Terms of Service, jna LGPL-2.1-or-later OR Apache-2.0, kotlin-stdlib Apache-2.0, annotations Apache-2.0" \
  "$(python3 - <<'PY'
import json
def name(c):
    entry, = c['licenses']
    return entry.get('expression') or entry['license'].get('id') or entry['license']['name']
print(', '.join(f"{c['name']} {name(c)}" for c in json.load(open('sbom.json', encoding='utf-8'))['components']))
PY
)"
notices "${kotlin/Apache-2.0/GPL-3.0-only}" "$annotations" "$mlkit" "$jna"
check "SBOM: unbekannte Lizenz bricht ab" 1 "$(sbom)"

# --- whatsnew.sh: Kurztexte für Google Play ---
export GIT_AUTHOR_NAME=Test GIT_AUTHOR_EMAIL=test@example.com GIT_COMMITTER_NAME=Test GIT_COMMITTER_EMAIL=test@example.com
new_repo() {
  git init -q -b main "$1"
  cd "$1"
  git config core.autocrlf false
  git config commit.gpgsign false
  git config tag.gpgsign false
  mkdir -p play/whatsnew app
}
de=play/whatsnew/whatsnew-de-DE; en=play/whatsnew/whatsnew-en-US
neutral="Fehlerbehebungen und Aktualisierungen. / Fixes and updates."
texts() { echo "$(cat $de) / $(cat $en)"; }
commit() { git add -A && git commit -q --allow-empty -m "$1"; }

new_repo "$work/whatsnew"
echo "Neu: A" > $de; echo "New: A" > $en; commit "Texte zu 1.0.0"
git tag -a voice-models-1 -m "Sprachpakete"
bash "$scripts/whatsnew.sh" > /dev/null
check "Kurztexte: ohne früheres Release bleiben sie" "Neu: A / New: A" "$(texts)"

git tag -a v1.0.0 -m "1.0.0"; commit "Danach nur Code"
bash "$scripts/whatsnew.sh" > /dev/null
check "Kurztexte: unverändert seit dem Release, also neutral" "$neutral" "$(texts)"

commit "Release 1.0.1"; git tag -a v1.0.1 -m "1.0.1"
echo "Neu: B" > $de; echo "New: B" > $en; commit "Texte zu 1.1.0"
git tag -a v1.1.0-rc1 -m "1.1.0-rc1"; commit "Nach der Vorabversion"
bash "$scripts/whatsnew.sh" > /dev/null
check "Kurztexte: seit dem Release geändert, eine Vorabversion zählt nicht" "Neu: B / New: B" "$(texts)"

git tag -a v1.1.0 -m "1.1.0"
echo "Neu: C" > $de; commit "Nur der deutsche Text zu 1.2.0"
bash "$scripts/whatsnew.sh" > /dev/null
check "Kurztexte: jede Sprache für sich" "Neu: C / Fixes and updates." "$(texts)"
git checkout -q -- .

git clone -q --no-local --depth 1 . "$work/shallow"
cd "$work/shallow"
check "Kurztexte: ohne Verlauf (fetch-depth: 1) ein Fehler statt alter Texte" 1 "$(code bash "$scripts/whatsnew.sh")"

# --- auto-release.sh: CHANGELOG, Kurztexte, Commits und Tag ---
git init -q --bare "$work/origin.git"
new_repo "$work/release"
git remote add origin "$work/origin.git"
echo '        versionName = findProperty("versionName") as String? ?: "1.0.1"' > app/build.gradle.kts
echo "Neu in 1.0" > $de; echo "New in 1.0" > $en
changelog() { # Inhalt von „Unveröffentlicht“
  printf '%s\n' '# Änderungen' '' '## [Unveröffentlicht]' '' "$@" '## [1.0.0] – 2026-11-24' '' '- Erstes Release' > CHANGELOG.md
}
release() { TITLE="$1" NUMBER="$2" GITHUB_REPOSITORY=o/r bash "$scripts/auto-release.sh"; }
headings() { grep '^## ' CHANGELOG.md | sed -E 's/[0-9]{4}(-[0-9]{2}){2}/DATUM/' | paste -sd'|'; }
section() { sed -n "/^## \[$1\]/,/^## /p" CHANGELOG.md | sed '1d;$d' | grep . | paste -sd'|' || true; }

changelog '### Behoben' '- [Neu](docs/a.md#b), [alt](https://example.com/x)' ''; commit "Stand 1.0.0"
git tag -a v1.0.0 -m "1.0.0"; git push -q origin main v1.0.0; commit "Pull Request gemergt"
release "Titel" 12 > /dev/null
check "Release: Abschnitt bekommt die Version, darüber ein neuer" \
  "## [Unveröffentlicht]|## [1.0.1] – DATUM|## [1.0.0] – DATUM" "$(headings)"
check "Release: Einträge stehen unter der Version" \
  "### Behoben|- [Neu](docs/a.md#b), [alt](https://example.com/x)" "$(section 1.0.1)"
check "Release: Tag mit dem Abschnitt als Text, Links mit voller Adresse" \
  "**Changes** (German):||### Behoben|- [Neu](https://github.com/o/r/blob/v1.0.1/docs/a.md#b), [alt](https://example.com/x)" \
  "$(git tag -l --format='%(contents)' v1.0.1 | sed -e :a -e '/^\n*$/{$d;N;ba' -e '}' | paste -sd'|')"
check "Release: annotierter Tag auf dem ersten der zwei Commits" "tag Release 1.0.1" \
  "$(git cat-file -t v1.0.1) $(git log -1 --format=%s v1.0.1)"
check "Release: Kurztexte von 1.0 sind im Release neutral" "$neutral" "$(git show v1.0.1:$de) / $(git show v1.0.1:$en)"
check "Release: der Tag trägt 1.0.1, main 1.0.2" "1.0.1 1.0.2" \
  "$(git show v1.0.1:app/build.gradle.kts | grep -oE '[0-9]+\.[0-9]+\.[0-9]+') $(grep -oE '[0-9]+\.[0-9]+\.[0-9]+' app/build.gradle.kts)"
check "Release: nichts bleibt uncommittet" "" "$(git status --porcelain)"

title='Scan: "$(touch gefunden)" `touch gefunden` \1 und $HOME'
release "$title" 13 > /dev/null
check "Release: leerer Abschnitt nimmt den Titel, wörtlich" "- $title (#13)" "$(section 1.0.2)"
check "Release: der Titel wird nicht ausgeführt" "" "$(ls gefunden 2>/dev/null || true)"

git push -q origin main; git push -q origin v1.0.2:refs/tags/v1.0.3
before=$(git rev-parse HEAD)
check "Release: Tag gibt es schon" 1 "$(code release Titel 14)"
git push -q origin :refs/tags/v1.0.3
sed -i 's/^## \[Unveröffentlicht\]$/## [1.0.3] – 2026-12-24/' CHANGELOG.md; commit "Abschnitt von Hand umbenannt"
check "Release: Abschnitt „Unveröffentlicht“ fehlt" 1 "$(code release Titel 14)"
changelog '- Neu' '' '## [1.0.3] – 2026-12-24' '' '- Neu' ''; commit "Abschnitt der Version von Hand angelegt"
check "Release: Abschnitt der Version gibt es schon" 1 "$(code release Titel 14)"
check "Release: nach einem Abbruch kein Tag und kein Commit" "v1.0.0 v1.0.1 v1.0.2 2" \
  "$(git tag | paste -sd' ') $(git rev-list --count "$before"..HEAD)"
