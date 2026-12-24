#!/usr/bin/env bash
# Der Teil von auto-release.yml ohne GitHub: macht aus dem ausgecheckten Stand von main zwei Commits und einen Tag.
#
# 1. „Release X.Y.Z“ mit versionName aus app/build.gradle.kts: Der CHANGELOG-Abschnitt „Unveröffentlicht“ bekommt Version
#    und Datum, Play-Kurztexte vom vorigen Release werden neutral. Darauf der annotierte Tag vX.Y.Z.
# 2. „Version auf main“: versionName steigt auf die nächste Patch-Version.
#
# Umgebung: TITLE und NUMBER des Pull Requests (fremde Texte, nur als Daten verwenden), GITHUB_REPOSITORY.
# Gepusht wird hier nichts, das macht auto-release.yml.
set -euo pipefail
scripts=$(cd "$(dirname "$0")" && pwd)
cd "$(git rev-parse --show-toplevel)"
header='## [Unveröffentlicht]'

v=$(sed -nE 's/.*versionName = .*"([0-9]+\.[0-9]+\.[0-9]+)".*/\1/p' app/build.gradle.kts)
[ -n "$v" ] || { echo "::error::versionName in app/build.gradle.kts nicht gefunden"; exit 1; }
tag="v$v"
if git ls-remote --exit-code --tags origin "refs/tags/$tag" > /dev/null; then
  echo "::error::Der Tag $tag existiert schon. versionName in app/build.gradle.kts anheben."; exit 1
fi

# CHANGELOG: der offene Abschnitt wird zur Version, darüber entsteht ein neuer, leerer. Ist er leer, steht dort der
# Titel des Pull Requests, damit das Release einen Text hat.
notes=$(mktemp)
trap 'rm -f "$notes"' EXIT
# Datum in Deutschland; als Regel ausgeschrieben, weil nicht jedes System die Zeitzone kennt
today=$(TZ='CET-1CEST,M3.5.0,M10.5.0/3' date +%F)
HEADER="$header" V="$v" TODAY="$today" NOTES="$notes" python3 - <<'PY'
import os, re
header, v, number = os.environ['HEADER'], os.environ['V'], os.environ['NUMBER']
with open('CHANGELOG.md', encoding='utf-8', newline='') as f:
    lines = f.read().split('\n')
at = [i for i, l in enumerate(lines) if l.strip() == header]
if len(at) != 1:
    raise SystemExit(f'::error::CHANGELOG.md: Abschnitt „{header}“ nicht genau einmal gefunden')
if any(l.startswith(f'## [{v}]') for l in lines):
    raise SystemExit(f'::error::CHANGELOG.md hat schon einen Abschnitt [{v}]. Einträge unter „{header}“ stehen lassen, '
                     'oder den Tag von Hand setzen.')
start = at[0]
end = next((i for i in range(start + 1, len(lines)) if lines[i].startswith('## ')), len(lines))
body = lines[start + 1:end]
if not any(l.strip() for l in body):
    ref = f' (#{number})' if number else ''
    body = ['', f"- {os.environ['TITLE']}{ref}", '']
lines[start:end] = [header, '', f"## [{v}] – {os.environ['TODAY']}"] + body
with open('CHANGELOG.md', 'w', encoding='utf-8', newline='') as f:
    f.write('\n'.join(lines))
# Der Release-Text auf GitHub ist sonst englisch: die Überschrift sagt, warum dieser hier deutsch ist. Relative Links
# gelten dort nicht, sie zeigen auf den Stand des Tags.
text = '\n'.join(l.rstrip('\r') for l in body).strip('\n')
blob = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/blob/v{v}/"
text = re.sub(r'\]\((?!https?://|mailto:|#)', '](' + blob, text)
with open(os.environ['NOTES'], 'w', encoding='utf-8', newline='') as f:
    f.write(f'**Changes** (German):\n\n{text}\n')
PY

bash "$scripts/whatsnew.sh"

git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git commit -q -am "Release $v"
# Annotierter Tag mit dem CHANGELOG-Abschnitt als Nachricht (build.yml nimmt ihn als Release-Text)
git tag -a "$tag" -F "$notes" --cleanup=verbatim

next="${v%.*}.$(( ${v##*.} + 1 ))"
sed -i -E "s/(versionName = .*\")${v//./\\.}(\")/\1$next\2/" app/build.gradle.kts
grep -q "\"$next\"" app/build.gradle.kts || { echo "::error::versionName ließ sich nicht auf $next setzen"; exit 1; }
git commit -q -am "Version auf main: $next nach $tag"
echo "$tag angelegt, versionName ist jetzt $next"
