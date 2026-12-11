#!/usr/bin/env python3
"""Writes the open-source notices the app shows in Settings → Open-source licenses.

Reads the libraries the release app is built from, looks up each one's license in its Maven POM
(in the Gradle cache), and writes app/src/main/assets/licenses/libraries.json. Run it again after
changing dependencies:

  ./gradlew :app:dependencies --configuration releaseRuntimeClasspath -q > build/release-deps.txt
  python3 tools/open_source_licenses.py build/release-deps.txt
"""
import glob
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1")
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app/src/main/assets/licenses/libraries.json")

# One spelling per license, so the screen can group them and link the full text.
KNOWN = [
    (re.compile(r"apache", re.I), "Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
    (re.compile(r"\bmit\b", re.I), "MIT License", "https://opensource.org/license/mit"),
    (re.compile(r"bsd", re.I), "BSD License", None),
    (re.compile(r"android software development kit|developer.android.com/studio/terms", re.I),
     "Android Software Development Kit License", "https://developer.android.com/studio/terms"),
]


def coordinates(deps_file):
    seen = set()
    for line in open(deps_file):
        m = re.search(r"[+\\]--- ([\w.\-]+):([\w.\-]+):?([\w.\-]*)(?: -> ([\w.\-]+))?", line)
        if not m or line.strip().endswith("(n)"):
            continue
        group, artifact, version, resolved = m.groups()
        if group.startswith("project"):
            continue
        seen.add((group, artifact, resolved or version))
    return sorted(seen)


def pom(group, artifact, version):
    if not version:  # a version Gradle took from a platform (BOM): use the one in the cache
        versions = sorted(os.listdir(os.path.join(CACHE, group, artifact))) if os.path.isdir(os.path.join(CACHE, group, artifact)) else []
        version = versions[-1] if versions else ""
    files = glob.glob(os.path.join(CACHE, group, artifact, version, "*", f"{artifact}-{version}.pom"))
    if not files:
        return None
    root = ET.parse(files[0]).getroot()
    for el in root.iter():  # drop the Maven namespace
        el.tag = el.tag.split("}")[-1]
    return root


def describe(group, artifact, version, depth=0):
    root = pom(group, artifact, version)
    if root is None:
        return None
    name = (root.findtext("name") or "").strip() or None
    url = (root.findtext("url") or "").strip() or None
    licenses = [((l.findtext("name") or "").strip(), (l.findtext("url") or "").strip()) for l in root.findall("./licenses/license")]
    if not licenses and depth < 4 and root.find("parent") is not None:
        p = root.find("parent")
        parent = describe(p.findtext("groupId"), p.findtext("artifactId"), p.findtext("version"), depth + 1)
        if parent:
            licenses = parent["licenses"]
            url = url or parent["url"]
    return {"name": name, "url": url, "licenses": licenses}


def normalize(name, url):
    for pattern, label, link in KNOWN:
        if pattern.search(name or "") or pattern.search(url or ""):
            return label, link or url or None
    return name or url or "See the project's website", url or None


def notices(group, artifact, version):
    """NOTICE and LICENSE files shipped inside the library (the Apache License asks apps to pass on NOTICEs)."""
    found = []
    for f in glob.glob(os.path.join(CACHE, group, artifact, version, "*", f"{artifact}-{version}.*")):
        if not f.endswith((".jar", ".aar")):
            continue
        try:
            with zipfile.ZipFile(f) as z:
                for entry in z.namelist():
                    if re.search(r"(^|/)(NOTICE|LICENSE)(\.txt|\.md)?$", entry, re.I) and not entry.startswith("META-INF/androidx"):
                        text = z.read(entry).decode("utf-8", "replace").strip()
                        if text and text not in found:
                            found.append(text)
        except zipfile.BadZipFile:
            pass
    return found


def main():
    libraries = {}
    missing = []
    for group, artifact, version in coordinates(sys.argv[1]):
        info = describe(group, artifact, version)
        if info is None:
            missing.append(f"{group}:{artifact}:{version}")
            continue
        license_name, license_url = normalize(*(info["licenses"][0] if info["licenses"] else ("", "")))
        # Kotlin Multiplatform libraries come as a pair (ui and ui-android): show them once.
        base = re.sub(r"-(android|jvm|desktop)$", "", artifact)
        key = (group, base)
        entry = libraries.setdefault(key, {
            "name": info["name"] or base,
            "artifact": f"{group}:{base}",
            "version": version,
            "license": license_name,
            "licenseUrl": license_url,
            "website": info["url"],
            "notices": [],
        })
        for n in notices(group, artifact, version):
            if n not in entry["notices"]:
                entry["notices"].append(n)
    out = sorted(libraries.values(), key=lambda e: (e["name"].lower(), e["artifact"]))
    # The full text of the license most libraries use, for the screen's "Apache License 2.0" page.
    apache = "/usr/share/common-licenses/Apache-2.0"
    if os.path.exists(apache):
        with open(os.path.join(os.path.dirname(OUT), "apache-2.0.txt"), "w") as f:
            f.write(open(apache).read())
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(out, f, indent=1, ensure_ascii=False)
        f.write("\n")
    from collections import Counter
    print(len(out), "libraries:", dict(Counter(e["license"] for e in out)))
    if missing:
        print("No POM in the Gradle cache for:", ", ".join(missing))


if __name__ == "__main__":
    main()
