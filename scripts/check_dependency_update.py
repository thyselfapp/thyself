#!/usr/bin/env python3
"""Check that the weekly dependency update changed version numbers and nothing else.

The changes come from an agent, and from builds that ran new versions of plugins, so nothing they
say about themselves is trusted. This compares the staged changes with HEAD and allows only:
- different versions in the catalogue, but not the Android SDK levels;
- a different Gradle version, with the checksum Gradle publishes for it;
- files added to or dropped from the checksum list. A file on both lists keeps its checksum.

Used by .github/workflows/dependency-updates.yml, which runs its own copy from main.
"""

import re
import subprocess
import sys
import urllib.request
import xml.etree.ElementTree as ET

CATALOGUE = "gradle/libs.versions.toml"
METADATA = "gradle/verification-metadata.xml"
WRAPPER = "gradle/wrapper/gradle-wrapper.properties"

# Not "3.+", which Gradle reads as whatever is newest.
VERSION_LINE = re.compile(r'([a-z][\w-]*) = "[0-9][\w.+-]*(?<!\+)"')
GRADLE_URL = re.compile(r"distributionUrl=https\\://(services\.gradle\.org/distributions/gradle-[0-9][\w.-]*-bin\.zip)")
GRADLE_SHA = re.compile(r"distributionSha256Sum=([0-9a-f]{64})")


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout


def changed_files():
    """(old mode, new mode, status, path) for each staged file."""
    fields = git("diff", "--cached", "--no-renames", "--no-ext-diff", "--raw", "-z", "HEAD").split("\0")
    return [(*info.lstrip(":").split()[:2], info.split()[4], path) for info, path in zip(fields[::2], fields[1::2])]


def file_problems(changed):
    return [
        f"{path}: only version numbers and checksums may change"
        for old_mode, new_mode, status, path in changed
        if path not in (CATALOGUE, METADATA, WRAPPER) or status != "M" or old_mode != new_mode
    ]


def changed_lines(old, new):
    """Pairs of differing lines, or None if lines were added or removed."""
    old, new = old.split("\n"), new.split("\n")
    return None if len(old) != len(new) else [(a, b) for a, b in zip(old, new) if a != b]


def catalogue_problems(old, new):
    pairs = changed_lines(old, new)
    if pairs is None:
        return [f"{CATALOGUE}: lines were added or removed"]
    found = []
    for a, b in pairs:
        before, after = VERSION_LINE.fullmatch(a), VERSION_LINE.fullmatch(b)
        if not (before and after and before[1] == after[1]) or re.fullmatch(r"android-\w*Sdk", before[1]):
            found.append(f"{CATALOGUE}: {b!r} isn't a change to a library's version")
    return found


def published_checksum(url):
    with urllib.request.urlopen(f"https://{url}.sha256", timeout=60) as response:
        return response.read().decode().strip()


def wrapper_problems(old, new, published=published_checksum):
    if old == new:
        return []
    pairs = changed_lines(old, new)
    if pairs is None or any(
        not (pattern.fullmatch(a) and pattern.fullmatch(b))
        for a, b in pairs
        for pattern in [GRADLE_URL if a.startswith("distributionUrl=") else GRADLE_SHA]
    ):
        return [f"{WRAPPER}: more than Gradle's version and checksum changed"]
    urls = [m[1] for line in new.split("\n") if (m := GRADLE_URL.fullmatch(line))]
    sums = [m[1] for line in new.split("\n") if (m := GRADLE_SHA.fullmatch(line))]
    if len(urls) != 1 or len(sums) != 1 or published(urls[0]) != sums[0]:
        return [f"{WRAPPER}: the checksum isn't the one Gradle publishes"]
    return []


def read_metadata(text):
    """The settings, and the checksum of each listed file. Raises ValueError on anything unusual."""
    if "<!" in text:
        raise ValueError("it has a comment or a declaration")
    root = ET.fromstring(text)
    tags = [child.tag.split("}")[-1] for child in root]
    if tags != ["configuration", "components"]:
        raise ValueError(f"it has the sections {tags}")
    listed = {}
    for component in root[1]:
        if component.tag.split("}")[-1] != "component" or set(component.attrib) != {"group", "name", "version"}:
            raise ValueError("it has an unusual component")
        key = tuple(component.get(name) for name in ("group", "name", "version"))
        for artifact in component:
            sums = [(s.tag.split("}")[-1], set(s.attrib), len(s)) for s in artifact]
            if (artifact.tag.split("}")[-1] != "artifact" or set(artifact.attrib) != {"name"}
                    or sums != [("sha256", {"value", "origin"}, 0)]):
                raise ValueError(f"it has an unusual entry in {':'.join(key)}")
            if (*key, artifact.get("name")) in listed:
                raise ValueError(f"it lists {artifact.get('name')} twice")
            listed[(*key, artifact.get("name"))] = artifact[0].get("value")
    return (root.tag, dict(root.attrib), ET.canonicalize(ET.tostring(root[0]), strip_text=True)), listed


def metadata_problems(old, new):
    old_settings, old_listed = read_metadata(old)
    try:
        new_settings, new_listed = read_metadata(new)
    except (ValueError, ET.ParseError) as error:
        return [f"{METADATA}: {error}"]
    found = [
        f"{METADATA}: the checksum of {' '.join(key)} changed"
        for key in sorted(old_listed.keys() & new_listed.keys())
        if old_listed[key] != new_listed[key]
    ]
    # The raw text too: Gradle reads " true " as false, which parsing it here would hide.
    if old_settings != new_settings or old.partition("<components>")[0] != new.partition("<components>")[0]:
        found.append(f"{METADATA}: its settings changed, not only the list of files")
    return found


def main():
    found = file_problems(changed_files())
    if not found:
        for path, check in ((CATALOGUE, catalogue_problems), (WRAPPER, wrapper_problems), (METADATA, metadata_problems)):
            found += check(git("show", f"HEAD:{path}"), git("show", f":{path}"))
    for problem in found:
        print(f"::error::{problem}")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
