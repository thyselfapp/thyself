# Bolt 1: walking skeleton

The whole pipeline works end to end before any feature exists: the project builds, tests and lints locally and in CI, a placeholder app runs on a phone, the build proves the app has no permissions, and PRs are risk-tiered.

Most of this bolt is Drying Day's bolt 1 again. Where a file can be copied from [Drying Day](https://github.com/dryingday/drying-day) and changed only where these notes say, it is, so that a fix in one project can be carried to the other. Copied files keep their history notes out: they start fresh here.

## In scope

### Project

- Two modules, following the AGP 9 layout, as in Drying Day:
  - `shared`: Kotlin Multiplatform library (`com.android.kotlin.multiplatform.library`) with `commonMain`, `commonTest`, `androidMain`, `iosMain`. All logic and Compose UI lives here.
  - `androidApp`: thin Android application module (activity, manifest, resources).
  - iOS targets are behind `thyself.ios=true` in `gradle.properties`, off by default: they need macOS with Xcode, and are skipped on Linux CI and F-Droid's build server.
- Placeholder Compose screen ("Thyself") from `commonMain`, its text in a string resource.
- One trivial shared unit test so `commonTest` runs.
- Gradle wrapper with verified distribution checksum. Versions in `gradle/libs.versions.toml`: the latest stable Kotlin, AGP and Compose Multiplatform, each checked in its Maven metadata when the PR is opened, with the date in the PR. Only what this bolt uses goes in the catalogue; no Ktor, no `multiplatform-settings`, no SQLDelight yet (bolt 3).
- Android: `minSdk 26`, `targetSdk`/`compileSdk 37`, app ID `io.github.thyselfapp`, package `io.github.thyselfapp`.

### Manifest: no permissions, no backup

`androidApp/src/main/AndroidManifest.xml`:

- **No `<uses-permission>` at all.** In particular no `INTERNET`.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:dataExtractionRules="@xml/data_extraction_rules"` with every domain excluded from both `cloud-backup` and `device-transfer`. Copied from Drying Day, with its comment rewritten: the app holds a journal, and the only way it leaves the device is an export the user starts.
- `android:usesCleartextTraffic="false"` is dropped: with no `INTERNET` there's no traffic to describe, and keeping it would suggest otherwise.
- The `androidx.emoji2.text.EmojiCompatInitializer` removed from the `androidx.startup.InitializationProvider`, as in Drying Day, so Compose doesn't ask the system font provider (usually Google Play Services) for an emoji font. Emoji the user types still show, in the system font.
- One activity, `MainActivity`, exported only for the launcher.

### The permissions check

A Gradle task, `checkMergedManifest`, run by `check` for the `debug` and `release` variants of `androidApp`. It reads the **merged** manifest, the one in the APK, so a permission a library brings in is caught, and fails the build if:

- it has any `<uses-permission>` or `<uses-permission-sdk-23>` whose name isn't on the allowlist. The allowlist is one name: `io.github.thyselfapp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, the signature-level permission `androidx.core` declares for the app's own use (it's in Drying Day's merged manifest today). Every other entry needs a spec that names it;
- `android:allowBackup` isn't `false`, `android:fullBackupContent` isn't `false`, `android:dataExtractionRules` is missing, or `android:backupAgent` is set.

A second task, `checkBackupRules`, reads the data extraction rules in each built APK, where a library, a build type, a qualified folder or a resource alias can have replaced the file in `src/main`. It fails if any version of them doesn't exclude every domain, whole, in both `cloud-backup` and `device-transfer` and in any other section they have, if any section has an `<include>`, or if it can't read them.

Both run in `check`. Without `check`, the first runs before an APK or bundle is packaged, and the second as part of `assemble`, `install` and bundling.

The task's message names what it found. It lives in the root `build.gradle.kts` beside the non-free check, and needs no new dependency (the JDK's XML parser).

### Checks copied from Drying Day

- ktlint (through Spotless) and detekt wired into `./gradlew check`, with Drying Day's `config/detekt/detekt.yml` and `.editorconfig`.
- The non-free dependency check, with Drying Day's list unchanged.
- Dependency verification: SHA-256 checksums in `gradle/verification-metadata.xml` for every artifact Gradle resolves, AAPT2 for Linux, macOS and Windows, Kotlin/Native for both Mac architectures. `scripts/update-verification-metadata.py` copied, with `dryingday.ios` renamed to `thyself.ios`. As in Drying Day, downloads outside Gradle's dependency resolution aren't covered.
- Google Maven and Maven Central only; no Gradle Plugin Portal.

### CI

`.github/workflows/ci.yml` copied from Drying Day: `./gradlew --continue check assembleDebug assembleRelease` on the pinned Ubuntu image with Temurin 21, the hook tests, the script tests, and on pushes the unsigned release APK from a clean clone. Actions stay pinned to the same commit SHAs. The reference forecast steps are dropped. The job keeps its name, "Check and assemble", which the ruleset requires.

### Review machinery

Copied from Drying Day and changed only as listed:

| File | Changes |
|---|---|
| `docs/review-policy.md` | The protected changes and "never covered" list from PLAN.md's "What changes from Drying Day's rules"; examples that mention weather, location or thresholds rewritten for this app |
| `REVIEW.md` | The app's purpose; "What Important means here" from PLAN.md; "Always check" rewritten: no user text in logs, exceptions or notifications; user-facing text in string resources; times shown in the zone stored with the session; export and backup changes come with golden-file or round-trip tests; no network; no quoted article text beyond the agreed list |
| `.github/CODEOWNERS` | `@frangipanes` stays the owner. Added: `gradle/gradle-daemon-jvm.properties`, `*.p12`, `*.pfx`, `.mcp.json`, `AGENTS.md`, and `CLAUDE.md` and `.claude/` in any folder; the policy lists them too |
| `.github/rulesets/main.json` | Unchanged |
| `.github/pull_request_template.md` | Unchanged |
| `.claude/settings.json` | Unchanged |
| `.claude/hooks/merge_gate.py` | `BOT_GH_CONFIG` is read from the environment variable `THYSELF_BOT_GH_CONFIG`, set outside the repository, so no path on the maintainer's machine is committed. If the environment lacks it, it's read from `env` in the ignored `.claude/settings.local.json`; with neither, the script refuses to act. `SPEC_GATED` also matches `shared/src/**/sqldelight/**` and any `.sq` or `.sqm` file (the schema and migrations, from bolt 3), so a PR touching them is never low |
| `.claude/hooks/maintainer.py`, `check_before_stop.py` | Unchanged |
| `.claude/hooks/test_*.py` | The environment variable in place of the path, with a test that the script refuses when it's unset; one test that a schema file is never low |
| `.claude/agents/spec-reviewer.md`, `tier-reviewer.md` | "Drying Day" becomes "Thyself", the gh config directory named by `THYSELF_BOT_GH_CONFIG`, and the rule conflicts list (item 3) rewritten for this app: no network, no user text leaving the app's database except through an export, F-Droid, string resources, protected paths |

### Docs

`README.md` (what the app is, the credit to The School of Life with the link, status, building, licence), `CLAUDE.md` (Drying Day's, with its accounts section naming `THYSELF_BOT_GH_CONFIG` instead of a path and its "no real places" pitfall replaced by "no personal content"), `CONTRIBUTING.md`, `LICENSE` (GPL-3.0 text).

## Out of scope

Anything about the practice, storage or export (bolts 2 to 6). App icon, store metadata, privacy policy (bolt 8). Choosing a design system (bolt 4).

## Acceptance criteria

- `./gradlew check assembleDebug` passes locally and in CI from a clean checkout. The Kotlin compiles for iOS with `-Pthyself.ios=true` on the Mac.
- The debug APK installs on the emulator and shows the placeholder screen.
- `aapt2 dump permissions` (or `apkanalyzer manifest permissions`) on the debug and release APKs lists no permission but the allowlisted one, recorded in the PR.
- On a branch, adding `<uses-permission android:name="android.permission.INTERNET" />` to the manifest fails `check`; so does adding a library that declares a permission (shown with a throwaway local library module, not a real dependency); so does setting `allowBackup="true"`. Each recorded in the PR, and the branch discarded.
- Adding `com.google.android.gms:play-services-base` to a branch fails the build.
- A PR touching `.github/` requires code owner approval; a docs-only PR doesn't.
- The agent merges, approves and applies the ruleset only through `.claude/hooks/maintainer.py`, and the hook refuses any other way, as in Drying Day. The hook tests pass.
- PRs are opened by `frangipanes-bot` and can be approved by `frangipanes`.
- No personal content in the repository: no user's sessions, and nothing about the maintainer's own machine, accounts beyond the public GitHub names, or how they use the app.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 0 | Bootstrap commit straight to `main`: LICENSE, README stub, REVIEW.md, `docs/` (plan, review policy, this spec). Reviewed by the maintainer as files before pushing | high |
| 1 | Gradle skeleton: wrapper, version catalogue, settings, `shared` and `androidApp` modules building a debug APK, the manifest with no permissions and no backup | high |
| 2 | Placeholder screen, first shared test, iOS entry point stub | medium |
| 3 | ktlint, detekt, the non-free check and `checkMergedManifest` in `check` | high |
| 3b | Dependency verification metadata and its script | high |
| 3c | `checkBackupRules`, no backup agent, and both checks without needing `check` | high |
| 4 | CI workflow | high |
| 5a | CODEOWNERS and the `main` ruleset | high |
| 5b | Tier and spec reviewer subagents, the merge gate, `maintainer.py`, the Stop hook, their tests | high |
| 6 | CLAUDE.md, CONTRIBUTING.md, PR template, README | high (CLAUDE.md, `.github/`) |

Bolt 1 is mostly protected paths, so nearly all of it needs the maintainer. Because most of it is a copy, each PR's description lists every line that differs from the Drying Day file it came from, so review is of the differences.

## Before PR 0 is pushed

The maintainer creates the GitHub organisation `thyselfapp`, the public repository `thyselfapp/thyself`, the `risk:*` labels and the agent account's access to the repository. The agent doesn't create organisations, repositories or tokens.
