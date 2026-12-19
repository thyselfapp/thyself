"""Tests for update-verification-metadata.py, in a throwaway repository with a stand-in for Gradle.

Run from the repository root:  python3 -m unittest discover -s scripts -v
"""

import contextlib
import importlib.util
import io
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

SPEC = importlib.util.spec_from_file_location(
    "update_verification_metadata", Path(__file__).with_name("update-verification-metadata.py"))
script = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(script)

LISTED, CHANGED = "a" * 64, "b" * 64


def component(name, version, files):
    artifacts = "".join(
        f'         <artifact name="{file}">\n            <sha256 value="{sha}" origin="Test"/>\n         </artifact>\n'
        for file, sha in files.items())
    return f'      <component group="org.example" name="{name}" version="{version}">\n{artifacts}      </component>\n'


def metadata(*components):
    return ("<verification-metadata>\n   <components>\n" + "".join(components)
            + "   </components>\n</verification-metadata>\n")


class UpdateVerificationMetadataTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.addCleanup(os.chdir, os.getcwd())
        os.chdir(folder.name)
        Path("gradle").mkdir()
        Path("gradlew").touch()
        self.addCleanup(setattr, script, "gradle", script.gradle)
        self.addCleanup(setattr, script, "PLATFORM_ARTIFACTS", script.PLATFORM_ARTIFACTS)
        script.PLATFORM_ARTIFACTS = []

    def commit(self, xml):
        script.METADATA.write_text(xml)
        git = ["git", "-c", "user.name=Test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false"]
        subprocess.run(["git", "init", "-q"], check=True)
        subprocess.run([*git, "add", "."], check=True)
        subprocess.run([*git, "commit", "-q", "-m", "Test"], check=True)

    def run_script(self, *downloaded):
        """Runs main() with a Gradle that adds [downloaded] to the list, as --write-verification-metadata does."""
        def gradle(_):
            xml = script.METADATA.read_text()
            new = "".join(c for c in downloaded if c not in xml)
            script.METADATA.write_text(xml.replace("   </components>", new + "   </components>"))
        script.gradle = gradle
        with contextlib.redirect_stdout(io.StringIO()):
            script.main()

    def test_unused_versions_drop_out(self):
        new = component("lib", "2", {"lib-2.jar": LISTED})
        self.commit(metadata(component("lib", "1", {"lib-1.jar": LISTED})))
        self.run_script(new)
        self.assertEqual({("org.example", "lib", "2", "lib-2.jar"): {LISTED}},
                         script.checksums(script.METADATA.read_text()))

    def test_new_version_gets_the_other_platforms_builds(self):
        self.commit(metadata(component("tool", "1", {"tool-1-linux.jar": LISTED, "tool-1-osx.jar": LISTED})))
        url = "https://repo.example/org/example/tool/2/tool-2-linux.jar"
        files = {url: b"linux", url + ".sha1": script.hashlib.sha1(b"linux").hexdigest().encode()}
        self.addCleanup(setattr, script, "fetch", script.fetch)
        script.fetch = files.__getitem__
        script.PLATFORM_ARTIFACTS = [
            ("org.example", "tool", "https://repo.example", "{name}-{version}-{c}.jar", ["linux", "osx"])]
        self.run_script(component("tool", "2", {"tool-2-osx.jar": LISTED}))
        self.assertEqual({("org.example", "tool", "2", "tool-2-linux.jar"): {script.hashlib.sha256(b"linux").hexdigest()},
                          ("org.example", "tool", "2", "tool-2-osx.jar"): {LISTED}},
                         script.checksums(script.METADATA.read_text()))

    def test_changed_checksum_stops_and_puts_the_old_list_back(self):
        old = metadata(component("lib", "1", {"lib-1.jar": LISTED}))
        self.commit(old)
        with self.assertRaisesRegex(SystemExit, "org.example:lib:1:lib-1.jar"):
            self.run_script(component("lib", "1", {"lib-1.jar": CHANGED}))
        self.assertEqual(old, script.METADATA.read_text())

    def test_changed_checksum_is_caught_after_a_killed_run(self):
        self.commit(metadata(component("lib", "1", {"lib-1.jar": LISTED})))
        # Gradle can outlive the killed script and finish the list, changed checksum included.
        script.METADATA.write_text(metadata(component("lib", "1", {"lib-1.jar": CHANGED})))
        with self.assertRaisesRegex(SystemExit, "(?s)org.example:lib:1:lib-1.jar.*already differed from the last commit"):
            self.run_script(component("lib", "1", {"lib-1.jar": CHANGED}))

    def test_added_checksum_counts_as_a_change(self):
        one = component("lib", "1", {"lib-1.jar": LISTED})
        self.commit(metadata(one))
        with self.assertRaisesRegex(SystemExit, "org.example:lib:1:lib-1.jar"):
            self.run_script(one.replace("         </artifact>", f'            <sha256 value="{CHANGED}"/>\n         </artifact>'))

    def test_failed_or_interrupted_run_puts_the_old_list_back(self):
        old = metadata(component("lib", "1", {"lib-1.jar": LISTED}))
        self.commit(old)

        for error in subprocess.CalledProcessError(1, "gradlew"), KeyboardInterrupt():
            def gradle(_):
                script.METADATA.write_text(metadata())
                raise error
            script.gradle = gradle
            with self.subTest(type(error).__name__), self.assertRaises(type(error)):
                script.main()
            self.assertEqual(old, script.METADATA.read_text())

    def test_other_platforms_builds_are_added_and_checked_against_their_sha1(self):
        xml = metadata(component("tool", "1", {"tool-1-osx.jar": LISTED}))
        files = {"https://repo.example/org/example/tool/1/tool-1-linux.jar": b"linux",
                 "https://repo.example/org/example/tool/1/tool-1-linux.jar.sha1":
                     script.hashlib.sha1(b"linux").hexdigest().encode()}
        self.addCleanup(setattr, script, "fetch", script.fetch)
        script.fetch = files.__getitem__
        args = ("org.example", "tool", "https://repo.example", "{name}-{version}-{c}.jar", ["linux", "osx"])
        with contextlib.redirect_stdout(io.StringIO()):
            found = script.checksums(script.add_platform_builds(xml, *args))
            self.assertEqual({script.hashlib.sha256(b"linux").hexdigest()},
                             found["org.example", "tool", "1", "tool-1-linux.jar"])
            self.assertEqual({LISTED}, found["org.example", "tool", "1", "tool-1-osx.jar"])
            files["https://repo.example/org/example/tool/1/tool-1-linux.jar.sha1"] = b"0" * 40
            with self.assertRaisesRegex(SystemExit, "SHA-1 doesn't match"):
                script.add_platform_builds(xml, *args)


if __name__ == "__main__":
    unittest.main()
