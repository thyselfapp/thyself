# Contributing

Thanks for helping. Thyself is small, so the rules are short.

## Setting up

- **JDK 21.** Temurin is what CI uses.
- **Android SDK** with the `compileSdk` platform from [gradle/libs.versions.toml](gradle/libs.versions.toml).
  Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`.
- **Python 3**, for the hook tests and the dependency verification script.

```
./gradlew check assembleDebug
```

This runs the tests, Android lint, ktlint, detekt, and the checks for non-free dependencies,
permissions and backup rules, then builds a debug APK. `./gradlew spotlessApply` fixes formatting.
The iOS targets build only with `-Pthyself.ios=true`, on macOS.

## Rules that matter

- **F-Droid compatible.** No Google Play Services, Firebase or other non-free libraries; the build
  fails if one appears. Dependencies come from Google Maven and Maven Central only.
- **Private.** No network access at all, no permissions to ask for, no accounts, analytics or cloud
  backup. What someone writes leaves the app only through an export they start, and never reaches
  a log.
- **No personal content** in the repository. Tests, fixtures and screenshots use invented sessions.
- **The School of Life's text** is limited to the questions and short prompts an approved spec lists,
  with the credit. Everything else the app says is written for this project.
- **User-facing text** goes in string resources.
- **Times** are shown in the UTC offset stored with the session, never the device's current one.

[REVIEW.md](REVIEW.md) has the full list reviewers check.

## Changing dependencies

Every artifact Gradle resolves (libraries, plugins, lint and formatting tools) is pinned by
SHA-256 in [gradle/verification-metadata.xml](gradle/verification-metadata.xml). Downloads outside
Gradle's dependency resolution aren't: the Android SDK manager, and the toolchain bundles the
Kotlin/Native compiler fetches for itself. After adding or upgrading a dependency or plugin, regenerate the file on a Mac (it also
compiles the iOS targets) and look over the diff:

```
python3 scripts/update-verification-metadata.py
git diff gradle/verification-metadata.xml
```

The script also hashes the builds other machines need: AAPT2 for Linux, macOS and Windows, so CI
and F-Droid's build server keep working, and the Kotlin/Native compiler for both Mac architectures.
Versions no longer used drop out, and the script stops if a file already listed comes back with a
different checksum.

Every Monday [a workflow](.github/workflows/dependency-updates.yml) checks for newer versions and
known vulnerabilities. An agent tries the updates, and the bot account opens them as one PR for the
maintainer to approve, holding only version numbers and checksums. Updates that need code changes are
listed there and done by hand, and GitHub Actions' own versions aren't covered. While one of these PRs
is open, the next run is skipped.

## Pull requests

- Keep each PR small, about ten minutes to review.
- Fill in the [PR template](.github/pull_request_template.md).
- CI ("Check and assemble") must pass, and the branch must be up to date with `main`.
- Some paths are protected (build files, CI, the bolt specs, the review rules); see
  [docs/review-policy.md](docs/review-policy.md). Changes to them need the maintainer's approval,
  and so do the other protected changes it lists when no approved bolt spec names them.

Much of the work here is done by an AI agent under that policy, which is why the PR template asks
for evidence and review notes. Contributions from people follow the same template.

## Licence

By contributing you agree that your work is released under
[GPL-3.0-or-later](LICENSE).
