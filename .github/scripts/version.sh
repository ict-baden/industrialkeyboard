#!/usr/bin/env bash
# Bestimmt die Version eines Laufs von build.yml und schreibt version, code und suffix nach $GITHUB_OUTPUT.
# Tag v1.2.3 -> 1.2.3, sonst Basisversion aus app/build.gradle.kts mit Laufnummer (1.2.3-ci.112).
set -euo pipefail
cd "$(dirname "$0")/../.."

# Die Laufnummer hat in diesem Repository einmal neu bei 1 begonnen. Der Aufschlag hält sie über allen
# früheren Builds (zuletzt 70, bei Google Play 68). Nie verkleinern.
n=$((GITHUB_RUN_NUMBER + 100))
if [ "$GITHUB_REF_TYPE" = tag ]; then
  v="${GITHUB_REF_NAME#v}"; suffix="-$v"
  # Andere Tags, zum Beispiel voice-models-2 für die Sprachpakete, dürfen kein Release der App werden
  if ! [[ "$GITHUB_REF_NAME" =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
    echo "::error::Der Tag $GITHUB_REF_NAME ist keine Version (v1.2.3 oder v1.2.3-rc1)"; exit 1
  fi
else
  base=$(sed -nE 's/.*versionName = .*"([0-9]+\.[0-9]+\.[0-9]+)".*/\1/p' app/build.gradle.kts)
  [ -n "$base" ] || { echo "::error::versionName in app/build.gradle.kts nicht gefunden"; exit 1; }
  v="$base-ci.$n"; suffix=""
fi
# versionCode muss bei jedem Build steigen, sonst verweigern Android und das MDM das Update
{ echo "version=$v"; echo "code=$n"; echo "suffix=$suffix"; } >> "$GITHUB_OUTPUT"
echo "Version: $v (Code $n), Signieren: ${SIGN:-false}"
