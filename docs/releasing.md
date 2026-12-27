# Releasing

How a version of Thyself is built, signed and published. The design is in
[docs/bolts/08-release.md](bolts/08-release.md). In short: Gradle only builds an **unsigned** APK. The
maintainer signs a copy on their machine. For a release, that's after checking that it's byte for byte what CI
builds. The agent never sees the key or its password.

## The signing key (once)

One key, kept by the maintainer outside the repository: a PKCS #12 keystore, RSA 4096, valid 30 years
(Android wants at least 25, so an update can't outlive the key). It's this app's own key, and no other app's.
The certificate names no one, because it's public inside every APK.

```
keytool -genkeypair -keystore thyself-release.p12 -storetype PKCS12 -alias thyself \
  -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=Thyself"
```

`keytool` asks for the password. Use a long one from a password manager. Run it in a folder that isn't in any
repository.

**Back the keystore up somewhere else, the same day.** Without it no update can ever reach an installed copy,
from GitHub or from F-Droid. Never put the keystore or its password in the repository, in CI, in an environment
variable or in a chat with the agent.

## Tools on the maintainer's machine

- **Build-tools 34.0.0**, for `apksigner`: `sdkmanager "build-tools;34.0.0"`. F-Droid copies the signature with
  `apksigcopier`, and [its page](https://f-droid.org/docs/Reproducible_Builds/) says that an `apksigner` from
  build-tools 35.0.0-rc1 on makes APKs that `apksigcopier` can't verify.
- **Build-tools 35 or later**, only for `zipalign -c -P 16`, which 34.0.0 doesn't have. The script takes
  `zipalign` from the newest build-tools beside the one it's given.
- **`apksigcopier`** from PyPI, in a virtual environment whose `bin` is on `PATH`.
- `gh`, logged in as the maintainer, Temurin 21, and Python 3.10 or later.
- `adb`, from the SDK's platform-tools, and a phone with USB debugging on.
- **`ANDROID_HOME`** set to the SDK's folder, for the builds and for the commands below.

None of these is part of the build or of CI.

## Trying it on a phone first

An update can't bring back a journal that was lost, so the release is tried on a real phone before it's tagged.
CI keeps the unsigned APK of every commit on `main` for 90 days. With the full commit ID of the release PR's
merge in place of `COMMIT`, from a clone of the repository:

```
gh run list --workflow CI --event push --commit COMMIT
gh run download RUN_ID --name release-unsigned-COMMIT --dir trial
"$ANDROID_HOME/build-tools/34.0.0/apksigner" sign --ks /path/to/thyself-release.p12 --ks-key-alias thyself \
  --min-sdk-version 26 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out trial/thyself-trial.apk trial/androidApp-release-unsigned.apk
adb install trial/thyself-trial.apk
```

`apksigner` asks for the password. It's the real key, so the release installs over the trial and everything
written in it stays. A build signed with another key, such as a debug build, has to be uninstalled first, and
that deletes its sessions, so save a backup from it before.

Try at least: a session from start to finish, the app closed in the middle of one, a backup saved and read
again, the lock, and sharing. If something is wrong, fix it by PR, delete the `trial` folder and try the new
commit. Don't give this APK to anyone.

## Cutting a release

1. A release PR from the agent's account: `versionName`, `versionCode` (one more than last time, but 1 for
   1.0.0), and `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`. High tier, so the maintainer
   approves it.
2. Once it's on `main`, try it on a phone, as above.
3. Update the clone with `git switch main && git pull`. Then tag that commit and push the tag:
   `git tag v1.0.0 COMMIT && git push origin v1.0.0`. CI builds the unsigned APK for the tag from a clean clone.
4. Run the script, from a clone of the repository:

   ```
   python3 scripts/release.py 1.0.0 --keystore /path/to/thyself-release.p12 --alias thyself
   ```

   It checks the tag, the version and the changelog, builds twice at two paths of different lengths, waits for
   CI's APK, and stops unless CI's APK, its `.sha256` file and both local builds have one SHA-256. Then it checks
   the alignment, asks for the password (with `getpass`, and passes it to `apksigner` on its standard input),
   signs, verifies with `apksigner` and `apksigcopier compare`, prints the certificate's SHA-256 fingerprint for
   the F-Droid recipe, and makes the GitHub release with `thyself-<version>.apk` and its `.sha256`. Any failure
   stops it with nothing published.
5. Check the download. This shows `CN=Thyself` and the same SHA-256 fingerprint that the script printed:

   ```
   gh release download v1.0.0 --dir download
   "$ANDROID_HOME/build-tools/34.0.0/apksigner" verify --print-certs download/thyself-1.0.0.apk
   ```

6. The F-Droid recipe in `docs/fdroid/` gets the new commit and version, and the maintainer opens or updates the
   merge request to `fdroiddata` from their own GitLab account.

To try the script without a tag, a key or a password, run `python3 scripts/release.py --dry-run COMMIT` with a
commit on `origin/main`. It signs with a throwaway key, stops before publishing and deletes what it made.

## When F-Droid reports a mismatch

The recipe's `Binaries` line means that F-Droid publishes only versions whose build matches the signed APK on
GitHub. One that doesn't is skipped there until it's fixed. Find out why before changing anything:

1. Build the tag on a fresh clone with `./gradlew --no-build-cache assembleRelease` and compare it with the
   release APK, entry by entry with `unzip`.
2. Compare the JDK, Gradle, the Android Gradle plugin, the SDK platform and the build-tools with CI's.
3. Known causes, from F-Droid's page on reproducible builds: `assets/dexopt/baseline.prof` or `baseline.profm`,
   `META-INF/version-control-info.textproto`, and dex that depends on the number of CPUs.
4. Each fix changes a build script, `gradle.properties` or the version catalogue, so it's its own high PR, with
   the comparison and the line it changes.
