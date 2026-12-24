#!/usr/bin/env bash
# Vergleicht die Bibliotheken der Release-APK mit der Liste „Components“ in THIRD-PARTY-NOTICES.txt.
# Geänderte Version → Zeile in der Liste anpassen. Neue Bibliothek → Lizenz prüfen, Zeile mit Lizenz eintragen und den
# lesbaren Teil der Datei ergänzen.
set -euo pipefail
export LC_ALL=C
cd "$(dirname "$0")/../.."

actual=$(./gradlew -q :app:dependencies --configuration releaseRuntimeClasspath --console=plain \
  | grep -oE '[a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[0-9][^ ]*( -> [0-9][^ ]*)?' \
  | sed -E 's/:[^:]+ -> /:/' | grep -v -- '-bom:' | sort -u)
components=$(sed -n '/^Components (checked by the CI)/,/^-----/p' THIRD-PARTY-NOTICES.txt | tr -d '\r')
listed=$({ grep -oE '^   [a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[^ ]+' <<< "$components" || true; } | tr -d ' ' | sort -u)

if ! diff <(echo "$listed") <(echo "$actual"); then
  echo "::error::THIRD-PARTY-NOTICES.txt passt nicht zu den Bibliotheken der APK (< nur in der Datei, > nur in der APK)"
  exit 1
fi
if grep -E '^   [a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[^ ]+ *$' <<< "$components"; then
  echo "::error::THIRD-PARTY-NOTICES.txt: Bei diesen Bibliotheken fehlt die Lizenz"
  exit 1
fi
echo "THIRD-PARTY-NOTICES.txt vollständig: $(echo "$actual" | wc -l | tr -d ' ') Bibliotheken"
# Für die SBOM (.github/scripts/sbom.py)
mkdir -p build && echo "$actual" > build/release-dependencies.txt
