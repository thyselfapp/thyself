# Bolt 8: release

The app ships. It gets an icon, a small release build, a store listing, a privacy policy and a signing key. `v1.0.0` goes on GitHub as a signed APK that F-Droid can rebuild byte for byte and publish under the same signature.

After this bolt the app is on GitHub Releases, and a merge request for F-Droid's `fdroiddata` is ready for the maintainer to open.

## Decisions for the maintainer

Approving this spec approves these four.

1. **The quoted questions and F-Droid.** The article is CC BY-NC-ND 4.0. F-Droid's [list of anti-features](https://f-droid.org/docs/Anti-Features/) (read 2026-12-27) gives "Non-Free Assets" to apps with media under a licence with a non-commercial or no-derivatives restriction. It speaks of images, sounds and music, not of short quotes, so it may or may not apply. Its [inclusion policy](https://f-droid.org/docs/Inclusion_Policy/) is looser for what isn't code, but the reviewers decide, and **they could refuse the app**. GitHub Releases would then be the only place to get it. **The recipe claims the label itself**, with one line that says why, and the merge request asks the reviewers. The other ways are to leave it out and wait to be asked, or to write questions of our own, which would be another app.
2. **R8 is on** for the release, which makes the APK smaller (9.3 MB without it on 2026-12-27) and can break what works in a debug build. So the release build goes through every part of the app on the emulator before it ships.
3. **The icon,** as below.
4. **One signing key,** made and kept by the maintainer. The agent never sees it or its password.

## The icon

An adaptive icon in vectors only. `minSdk` is 26, so every phone the app runs on draws those.

Three rounded lines, one under the other and of different lengths, like words jotted down. The middle one is picked out, as a fragment is when it's chosen. No letter, no head, no lotus.

- `androidApp/src/main/res/mipmap-anydpi/ic_launcher.xml` with three layers, each a vector in `res/drawable/` on the 108 dp canvas, with everything inside the 66 dp safe circle:
  - `ic_launcher_background.xml`: the light theme's accent, `#2F5D50`;
  - `ic_launcher_foreground.xml`: the first and last line in the dark theme's accent, `#9CCBB9`, and the middle one in the light theme's page colour, `#F6F7F4`, and thicker;
  - `ic_launcher_monochrome.xml`, for themed icons: the three lines in one colour.
- Each line has a contrast of at least 3:1 with the background, recorded in the PR.
- The one manifest change: `android:icon="@mipmap/ic_launcher"` on `<application>`.
- The source is `art/icon.svg`. `fastlane/metadata/android/en-US/images/icon.png` (512 × 512) is rendered from it.

## The release build

`./gradlew assembleRelease` builds `androidApp-release-unsigned.apk`. Gradle never signs a release: there's no `signingConfig` for one, and no key or password in the repository or CI.

In `androidApp/build.gradle.kts`:

```kotlin
buildTypes {
    release {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
}
```

- `proguard-rules.pro` starts empty. Each rule added later is in its PR with the message or the crash that asked for it. No `-keep class **`, and no `-dontwarn` without the class it's for.
- If R8 or lint need artifacts that `gradle/verification-metadata.xml` doesn't have, they come from `scripts/update-verification-metadata.py` and are listed in the PR.
- The checks on the APK's manifest and dependencies run on this build too, as now.
- `versionName = "1.0.0"`, `versionCode = 1`: nothing was released under that code. Each later release adds one. The tag is `v1.0.0`.

What R8 is most likely to break, so it's tried on the minified build itself: the passphrase check, which reads its word lists from the APK by name; reading and writing a backup, which goes through serialization; the database; the file provider; and the fingerprint prompt.

## The same bytes from the same commit

The unsigned release APK is built with `./gradlew --no-build-cache assembleRelease` on a fresh clone of one commit, by CI and twice on the maintainer's machine at two paths. All three must have one SHA-256. CI already does its part on every push to `main` and for every tag.

This is tried in PR 3 on a commit of `main`, and again by the release script on the tagged commit before anything is signed. If they differ, the PR lists the entries of the APK that do. A fix changes a build script, so it's a high PR of its own.

## Signing and the release script

`scripts/release.py`, its tests and `docs/releasing.md` are Drying Day's, with the names changed: `thyself-<version>.apk`, the certificate `CN=Thyself`, and this repository.

```
python3 scripts/release.py 1.0.0 --keystore PATH --alias NAME [--build-tools DIR]
python3 scripts/release.py --dry-run COMMIT [--build-tools DIR]
```

- **The key:** a PKCS #12 keystore, RSA 4096, valid for 30 years, made with `keytool` by the maintainer and kept outside the repository, with a backup somewhere else. Without it no update can ever reach an installed copy. It's another key than Drying Day's. The certificate is public in every APK, so it names no one.
- **The script** checks the tag, the version and the changelog, builds twice, waits for CI's APK and stops unless all have one hash. Then it checks the alignment, asks for the password with `getpass`, signs with schemes v2 and v3, verifies with `apksigner` and `apksigcopier compare`, prints the certificate's fingerprint and makes the GitHub release with the APK and its `.sha256`. Any failure stops it with nothing published.
- **`--dry-run`** does the same with a throwaway key and stops before publishing. The agent can run it. The agent never runs it for real.
- **`apksigner` from build-tools 34.0.0**, because F-Droid says that `apksigcopier` can't verify what newer ones make.

## The store listing

In `fastlane/metadata/android/en-US/`:

- `title.txt`: Thyself
- `short_description.txt`, 80 characters at most: "Three questions a day to work out what's on your mind. Private, and offline."
- `full_description.txt`, 4000 at most: what a session is; that the app can't use the internet, and has no account, ads or tracking; hiding, the lock, and backups with a passphrase; that Android's own backup is off, so **the user's backup file is the only copy**; that the questions are quoted from The School of Life's article, with a link, and that they didn't make or endorse the app; and that it isn't medical care or a replacement for it. It doesn't quote the questions.
- `changelogs/1.txt`: "First release." It comes with the version, in PR 5.
- `images/phoneScreenshots/1.png` to `5.png`: the start screen, a listing step, an unpacking step in dark, the history, and the settings. From the release build on the emulator, with invented sessions that name no one, the clock and the icons at the top set by Android's demo mode, and hiding turned off. They show the questions and prompts as the app does, and the full description has their credit.

A test in `scripts/` holds F-Droid's limits on each text that's there. It comes in PR 3, before the texts do.

## Privacy policy

`PRIVACY.md`, linked from the README and the full description. In plain words, and nothing beyond what the app does:

- The app can't use the internet. No account, analytics, ads or crash reports. Its developer receives nothing.
- What's written is kept in the app's own storage on the phone, and isn't encrypted by the app itself. Android's backup and its transfer to a new phone leave it out. Uninstalling the app deletes it. A long export is also a file in the app's own cache until the next export, the next start or a deletion.
- What leaves the app, and only when the user asks: shared or copied text, which the other app or the clipboard then has; selected text that they send to another app from the menu on it; a backup file, encrypted with their passphrase, which nobody can recover; and a link on the about page, which opens their browser with nothing of theirs in it.
- The keyboard sees what's typed. The app asks it not to learn from it, and can't make it.
- Deleting: a deleted session is overwritten in the database. The app can't promise anything about what the phone's storage keeps underneath, about backups already made, or about what was shared.
- Hiding and the lock: what each does, that the lock doesn't encrypt anything, that it locks after a minute away and not at once, that anyone who can pass the phone's own check can open the app, and that it opens without asking if the phone has no PIN, pattern or password.
- The app never sees a fingerprint, a face or a PIN. Android only says yes or no.
- Where the app was installed from may have its own policy. Questions go to the issue tracker, with a warning not to post anything from a session there.
- Dated, and changed only by PR.

## The F-Droid recipe

`docs/fdroid/io.github.thyselfapp.yml`, a draft that the maintainer submits from their own GitLab account. It follows Drying Day's, which already has the lines that install JDK 21 and the same `AuthorName`, the public GitHub account `frangipanes`:

- `Categories`: Meditation, Mental Health and Writing, each of which is in `fdroiddata`'s `config/categories.yml` (read 2026-12-27);
- `AntiFeatures`: `NonFreeAssets`, with the reason: "The three questions and their short prompts are quoted from an article under CC BY-NC-ND 4.0.";
- `Binaries` and `AllowedAPKSigningKeys`, so that F-Droid publishes only a build that matches the signed APK.

The YAML doesn't show that the recipe works. The merge request's pipeline does.

## Tests

- `scripts/`: the release script's functions, that a real run reads the password through `getpass` and passes it on standard input, and the listing's limits.
- `--dry-run` on a commit of `main`: one hash from three builds, signed, verified, nothing published and nothing left behind.
- On an emulator (API 36), with the **minified release build**, signed with a throwaway key: a full and a short session from start to finish; the app killed in the middle and nothing lost; sharing and copying; deleting; a weak and a strong passphrase; a backup saved, then read on a new install; a backup made by the debug build read by the release build; both settings kept after a restart; the lock with a PIN and a fingerprint; each page in light, dark and 200% text; the icon in light, dark and themed.
- The merged manifest of the release differs from bolt 7's only in `android:icon` and the version.

Not tested by the agent: a real phone, and Android 15 or older. **The maintainer tries the release build on a real phone before the tag,** because an update can't bring back a journal that was lost. It's CI's unsigned APK for PR 5's commit on `main`, signed with the real key by a command in `docs/releasing.md`. So the same app can be updated later, and nothing written in it has to be thrown away.

## Protected changes this spec covers

- **`android:icon`** in the manifest, and nothing else there.
- **The credit** to The School of Life in the full description: "The questions and prompts are quoted, with small changes, from "Philosophical Meditation" by The School of Life", with the article's address, and "Thyself isn't made or endorsed by The School of Life." No new text from the article.
- **The quoted questions and prompts in the screenshots,** exactly as the app shows them.
- Signing, build scripts, CI, versions and changelogs are protected paths, so their PRs are high whatever this spec says.
- No new permission, dependency or network access, and no change to what the app does.

## Out of scope

Opening the merge request at `fdroiddata`, Google Play, app bundles, iOS, translations, a feature graphic, and any change to what the app does.

## Acceptance criteria

- `./gradlew check assembleDebug assembleRelease` passes in CI.
- One SHA-256 from three builds, for a commit of `main` in PR 3 and for `v1.0.0` in PR 6.
- Everything on the list above works in the minified build.
- `v1.0.0` is on GitHub Releases with its SHA-256, and `apksigner verify --print-certs` on the download shows `CN=Thyself`.
- Nothing personal in the listing, the screenshots, the policy or the certificate.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The icon | medium, as this spec names the change |
| 2 | R8, `proguard-rules.pro`, and the whole app tried on the minified build | high: a build script |
| 3 | `scripts/release.py`, the tests, `docs/releasing.md`, and the comparison of three builds | high: `scripts/**` |
| 4 | The listing without its changelog, the screenshots, `PRIVACY.md` and the README's link to it | medium: the credit and the quoted text |
| 5 | Version 1.0.0, the changelog and the README's status. Then the maintainer tries it on a phone, tags it and runs the script | high: a version |
| 6 | The F-Droid recipe with the commit and the fingerprint, and the three hashes | low |
