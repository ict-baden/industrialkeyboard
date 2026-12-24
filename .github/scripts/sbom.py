"""Schreibt eine CycloneDX-SBOM (JSON) der Release-APK.

Die Bibliotheken kommen aus der Liste group:artifact:version, die check-notices.sh aus releaseRuntimeClasspath erzeugt,
die Lizenzen aus der Liste „Components“ in THIRD-PARTY-NOTICES.txt. Fehlt eine Lizenz oder ist sie unbekannt, bricht das
Skript ab: Eine neue Lizenz erst prüfen (CONTRIBUTING.md), dann unten eintragen.

    python3 .github/scripts/sbom.py <version> build/release-dependencies.txt dist/IndustrialKeyboard-<version>.cdx.json
"""
import datetime
import json
import re
import sys
import uuid

# SPDX-Kennungen, die in der Liste vorkommen dürfen
SPDX = {"Apache-2.0", "BSD-3-Clause", "LGPL-2.1-or-later", "MIT"}
# Nicht quelloffen, ohne SPDX-Kennung (THIRD-PARTY-NOTICES.txt, Teil 12 und 13)
TERMS = {
    "LicenseRef-ML-Kit-Terms": {
        "name": "ML Kit Terms of Service",
        "url": "https://developers.google.com/ml-kit/terms",
    },
    "LicenseRef-Android-SDK-License": {
        "name": "Android Software Development Kit License",
        "url": "https://developer.android.com/studio/terms",
    },
}


def read_licences(path):
    """group:artifact:version -> Lizenz aus dem Abschnitt „Components“"""
    with open(path, encoding="utf-8") as f:
        section = re.search(r"^Components \(checked by the CI\)$(.*?)^-----", f.read(), re.M | re.S)
    if not section:
        sys.exit(f"::error::{path}: Abschnitt „Components (checked by the CI)“ nicht gefunden")
    return dict(re.findall(r"^   ([\w.-]+:[\w.-]+:\S+) +(\S.*?) *$", section.group(1), re.M))


def cyclonedx(library, licence):
    """Lizenz in der Form von CycloneDX: Bedingungen mit Name und Adresse, eine Kennung oder ein SPDX-Ausdruck"""
    if licence in TERMS:
        return [{"license": TERMS[licence]}]
    ids = re.split(r" (?:AND|OR) ", licence)
    unknown = [i for i in ids if i not in SPDX]
    if unknown:
        sys.exit(f"::error::{library}: Lizenz „{licence or 'fehlt'}“ ist nicht bekannt (sbom.py)")
    return [{"license": {"id": licence}}] if len(ids) == 1 else [{"expression": licence}]


version, deps_file, out_file = sys.argv[1:4]
licences = read_licences("THIRD-PARTY-NOTICES.txt")
components = []
with open(deps_file, encoding="utf-8") as f:
    for library in filter(None, map(str.strip, f)):
        group, artifact, ver = library.split(":", 2)
        purl = f"pkg:maven/{group}/{artifact}@{ver}"
        components.append({
            "type": "library",
            "bom-ref": purl,
            "group": group,
            "name": artifact,
            "version": ver,
            "licenses": cyclonedx(library, licences.get(library, "")),
            "purl": purl,
        })

app_ref = f"pkg:android/de.ictbaden.industrialkeyboard@{version}"
bom = {
    "bomFormat": "CycloneDX",
    "specVersion": "1.5",
    "serialNumber": f"urn:uuid:{uuid.uuid4()}",
    "version": 1,
    "metadata": {
        "timestamp": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "component": {
            "type": "application",
            "bom-ref": app_ref,
            "name": "IndustrialKeyboard",
            "version": version,
            "licenses": [{"license": {"id": "MIT"}}],
            "supplier": {"name": "ICT Baden GmbH", "url": ["https://ict-baden.de/"]},
        },
    },
    "components": components,
    "dependencies": [{"ref": app_ref, "dependsOn": [c["bom-ref"] for c in components]}],
}
with open(out_file, "w", encoding="utf-8") as f:
    json.dump(bom, f, indent=2)
print(f"SBOM: {len(components)} Komponenten -> {out_file}")
