# Bolt 7: privacy controls and about

An app lock, off by default. The app hidden from screenshots and recent apps, on by default. The keyboard asked not to learn from what's typed. A settings page for the first two, and an about page with the credits and licences.

## Decisions

- **`androidx.biometric` 1.4.0 asks for the PIN or fingerprint,** as the plan named it, through `registerForAuthenticationResult`. It's Android's own library for this, and 1.4.0 is from December 2026. Android's older way without a library, `KeyguardManager.createConfirmDeviceCredentialIntent`, has been deprecated since Android 10, and the app avoids deprecated calls. The library still uses it by itself on Android 8 to 10, where there's no full replacement.
- **It costs the app its first two permissions,** `USE_BIOMETRIC` and `USE_FINGERPRINT`. Android gives both without asking the user, and neither lets the app see a fingerprint. `USE_FINGERPRINT` is itself deprecated and only Android 8 needs it, so the manifest limits it to that with `android:maxSdkVersion="27"`. Android 9 and 10 take `USE_BIOMETRIC` in its place (`canUseFingerprint` in 9's `FingerprintService`, `checkUseBiometricPermission` in 10's). There's still no `INTERNET`.
- **Android's own prompt without the library** (`android.hardware.biometrics.BiometricPrompt`) would need only `USE_BIOMETRIC`, but can ask for a PIN without deprecated calls only from Android 11. Phones with Android 8 to 10 would have no lock.
- **The lock is a door, not encryption.** It keeps out someone holding the unlocked phone. It does nothing against someone who can read the phone's storage, and the settings page doesn't suggest that it does.
- **It locks after one minute away.** Shorter would ask again after most trips to another app, such as a password manager for a backup's passphrase. Longer would leave the app open on a phone that's been handed over. Closing the app from recent apps doesn't lock it sooner: Android often keeps it running, and then it opens again without asking for the rest of the minute.
- **With the lock on, the app is always hidden too.** Otherwise recent apps would show the page that the lock is there to cover, and Android would show it for a moment on the way back in.
- **Nobody is locked out of their own writing.** If the phone has no PIN, pattern or password any more, or the prompt can't be started, the app opens without asking. A lock that fails shut would leave clearing the app's data as the only way on, and that deletes every session. Android wants the old PIN before it removes it, so that isn't a way round the lock. For the same reason, the lock can be turned off without asking when there's nothing to ask with.
- **If Android can't read the app's settings, the lock is off** and the hiding is on, as on a new install. That's for the same reason.
- **The word lists in nbvcxz stay as they are,** with their likely origins credited. nbvcxz is published under the MIT licence and doesn't say where its lists are from (see Credits and licences).
- **Backup stays on the start screen.** Bolt 6 left open whether it moves to the settings. It's the only way to a new phone, and it has to be found there with no sessions yet.
- **Asking the keyboard not to learn has no setting.** It's a request, and it's up to the keyboard. The about page says so.

## In scope

### The pages

- **Start screen:** a quiet **Settings** button, last of the buttons, while nothing is under way. It's there too when the database can't be opened, because the settings don't need it.
- **Settings:** two switches, **Ask before opening** and **Hide from screenshots**, each with a line saying what it does. Then **About Thyself**.
- **About:** the name and version; `how_it_works_1` to `3`; `about_private` and `about_keyboard`; `credit` from `practice.xml`, word for word, with **Open the article** and **Open an archived copy**; `about_not_endorsed`; `about_licence` with **Open the source code**; and **Licences**.
- **Licences:** what the app is built with, as in the table below, then the full texts of the GPL 3.0, the Apache License 2.0 and the MIT License.

Back goes from Licences to About, to Settings, to the start screen.

### The lock

`AppLock` is a plain class in shared code. It's given the time, the setting and what Android answers, and says whether the app is locked. `AndroidLock` is the only place that uses `androidx.biometric` and `KeyguardManager`. Its state lives as long as the process.

It asks for a Class 2 biometric with the PIN, pattern or password as the fallback, the same everywhere in the app. The library's default stays, that a face needs a tap to confirm. There's **one launcher for each activity,** registered as it's made, because the library gives answers only to the last one registered. So `AppLock` knows what was asked for, not the launcher.

1. **It locks, only with the setting on,** when the process starts, and when the app comes to the front after a minute or more with none of its activities started. The time is `SystemClock.elapsedRealtime`, which goes on while the phone sleeps and doesn't change with the clock. Turning the phone takes far less than a minute, so it needs no rule of its own.
2. **While it's locked,** the pages aren't drawn at all, not covered: nothing of them is there for a screen reader or a screenshot. There's the app's name, `lock_locked` and **Unlock**. Back leaves the app.
3. **It asks by itself** once each time it locks, when the app's activity is resumed and no answer has come first. After that, only **Unlock** asks, so leaving the prompt doesn't bring it straight back.
4. **A yes always unlocks,** whatever it was asked for and however long it took, because Android gives it only when someone has just confirmed that it's them. It also starts the minute again. On Android 8 to 10 the PIN is a screen of its own, and its answer can come just before the app is in front again.
5. **Any other answer leaves the lock as it is,** except the three in 7. Leaving the app or switching the screen off closes the prompt, and that's such an answer. The separate PIN screen on Android 8 to 10 may give none, and then 6 holds. A finger that isn't recognised is no answer yet: the prompt stays.
6. **A tap on Unlock always asks,** whatever became of an ask before it. So a lost answer never leaves the button dead.
7. **If there's nothing to ask with,** it opens without asking. That's when the phone has no PIN, pattern or password (`isDeviceSecure` is false), when starting the prompt throws, or when the answer is `ERROR_NO_BIOMETRICS`, `ERROR_NO_DEVICE_CREDENTIAL` or `ERROR_HW_NOT_PRESENT`. The setting stays on, so it asks again once it can.

**Turning it on or off asks first.** On, so that it's never on without having worked once. Off, so that nobody else does it. If there's nothing to ask with, it can't be turned on, and a tap turns it off without asking. The change waits in `SettingsFlow` for its answer: a yes makes it, any other answer drops it, and a new tap replaces it. One of the three errors in 7, or a start that throws, turns it off without asking, or leaves it off with `lock_failed`. If the process was closed meanwhile it's dropped, and if the app has locked meanwhile too, so an answer for **Unlock** never changes the switch.

**Two known limits.** On Android 8 to 10, if Android closes the activity behind its separate PIN screen, for want of memory, the library drops the answer, and **Unlock** has to be tapped again. And `ERROR_HW_UNAVAILABLE` doesn't open the app, because it's meant for a sensor that's busy for a moment, and opening then could be a way round the lock. **Unlock** tries again. A phone that gave it every time would keep the user out, but the PIN is offered too, so that would take a fault in Android itself.

**What goes on behind the lock:** saving, encrypting, and reading a file picked before it locked. Its page is there after unlocking. What was typed in a session is in the flow already, so nothing is lost. A passphrase typed for a backup is gone, as when its page is left, and so is the place in a list.

**Nothing new opens over the locked page.** Someone can leave while a backup is being encrypted, and the app can be locked when that's done. So `AndroidBackupFiles` waits with its picker until the app is unlocked, as it already waits for an activity in front. `AndroidExportSink` starts no share sheet while it's locked, and it's `cannot_share`, as when the activity isn't resumed.

**Nothing stays open over it either.** The share sheet shows the first words of what's shared, and it's still there if the screen goes off and on again. So it's started with `FLAG_ACTIVITY_NEW_TASK`, whether the lock is on or not. Then Android closes it as soon as it's left, and the app picked from it opens beside Thyself, not on top of it. All of this was tried on Android 16. That app shows what it was given, and the lock has no say in that. The same goes for an app opened from the menu on selected text, such as a translator, and that one can stay on top of Thyself.

### Hidden from screenshots

`WindowManager.LayoutParams.FLAG_SECURE` is on the activity's window when **Hide from screenshots** or the lock is on. It's set in `onCreate`, before anything is drawn, and every activity of the app follows the setting, so it changes at once in both of two windows. It also keeps the app out of screen recordings and screens shared with another device. Android's text menu and the keyboard are windows of their own and aren't covered, so a recording can still show the keys and the words the keyboard suggests. Android's screens for sharing and picking files are other apps, and the share sheet can show the first words of what's shared.

It's also what Android recommends since Android 17 for keeping an app out of its content capture, in place of `setContentCaptureEnabled(false)`. The app calls that already, for the reason in [bolt 4](04-session-flow.md), and it's **the one deprecated call that stays**: with **Hide from screenshots** off there's no other way to keep the user's words from that service. Whether Android 17 still listens to it isn't checked.

### The keyboard

`EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING` is added for every field, the passphrase's too. Compose has no option for it, so `InterceptPlatformTextInput` around the whole app adds it when a field gets its keyboard. That's in `shared`'s Android code, and is experimental in Compose, so the opt-in is on that one function with its reason. Tried on Android 16: the keyboard is given the flag.

### What's stored

Two booleans in the app's `SharedPreferences`, in a file named `settings`: `lock`, `false` if missing, and `hide`, `true` if missing. Nothing the user wrote, and not in a backup. They're read once, before the first page is drawn. The data extraction rules leave them out of Android's own backups already.

A change counts once it's written (`commit`), and until then the switch does nothing. If writing fails, the switch stays as it was, with `setting_failed`. If Android can't read the file, both are as if missing.

### State

`SettingsFlow` is a plain class in shared code like `HistoryFlow`: the page, the two settings, one thing under way at a time, and taps that carry the page they were drawn for. Waiting for Android's answer doesn't count as under way, so a lost answer doesn't leave the switch dead. It's in `Flows`. The shield goes up when the page, a message or the lock changes.

### Links

A tap on one of the three buttons gives its address to the user's browser with `ACTION_VIEW`, through Compose's `LocalUriHandler`. The app itself still can't use the network. The addresses are fixed in the code, nothing is added to them, and there are no others:

- `https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/`
- `https://web.archive.org/web/20190818152857/https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/`
- `https://github.com/thyselfapp/thyself`

If no app opens it, `link_failed` shows the address.

### Messages

Only the first that holds is shown.

| What's true | Shown | Where |
|---|---|---|
| The setting couldn't be written | `setting_failed` | Settings |
| The prompt couldn't be started for the switch, or gave one of the three errors, although there's a PIN, pattern or password | `lock_failed`, after a tap that would have turned it on. A tap that turns it off does that, with no message | Settings |
| The phone has no PIN, pattern or password | `lock_no_pin`. The switch can't be turned on. If it's on, a tap turns it off without asking | Settings |
| No app opened the link | `link_failed` | About |

## Our own words

In `strings.xml`. Used again as they are: `back`, `app_name`, `how_it_works_1` to `3` and `credit`.

| Key | Text |
|---|---|
| `settings_title` | Settings |
| `setting_on` / `setting_off` | On / Off |
| `lock_title` | Ask before opening |
| `lock_about` | Asks for your fingerprint, face, PIN, pattern or password when Thyself starts, and when you come back after a minute or more. |
| `lock_no_pin` | Your phone has no PIN, pattern or password, so there's nothing to ask for. You can set one in Android's settings. |
| `hide_title` | Hide from screenshots |
| `hide_about` | Keeps Thyself out of screenshots, screen recordings and the list of recent apps. Your keyboard can still show in a recording. |
| `hide_with_lock` | Always on while Thyself asks before opening. |
| `setting_failed` | That couldn't be saved, so nothing has changed. |
| `lock_locked` | Thyself is locked. |
| `lock_unlock` | Unlock |
| `lock_ask` | Unlock Thyself |
| `lock_ask_change` | Confirm it's you |
| `lock_failed` | Android couldn't ask for your PIN or fingerprint, so Thyself can't ask before opening. |
| `about_title` | About Thyself |
| `about_version` | Version %1$s |
| `about_private` | Thyself keeps what you write on this phone. It can't use the internet, has no account and collects nothing. It hands your words to other apps only when you share them, copy them, save a backup or use the menu on selected text. |
| `about_keyboard` | Your keyboard sees what you type. Thyself asks it not to learn from that, but what it does is up to the keyboard. |
| `about_article` | Open the article |
| `about_archived` | Open an archived copy |
| `about_not_endorsed` | Thyself isn't made or endorsed by The School of Life. |
| `about_licence` | Thyself is free software under the GNU General Public License, version 3 or later. It comes with no warranty. |
| `about_source` | Open the source code |
| `link_failed` | No app on this phone opened the link. The address is %1$s |
| `licences_title` | Licences |
| `licences_about` | Thyself is built with these. |

## Credits and licences

On the Licences page, one line each. These are names, so they're in the code beside the page, not in `strings.xml`.

| What | Whose | Licence |
|---|---|---|
| AndroidX and Jetpack Compose | The Android Open Source Project | Apache 2.0 |
| Compose Multiplatform | JetBrains and contributors | Apache 2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.datetime, kotlinx.serialization and JetBrains annotations | JetBrains and contributors | Apache 2.0 |
| SQLDelight | Square, Inc. | Apache 2.0 |
| Guava's ListenableFuture | The Guava Authors | Apache 2.0 |
| JSpecify | The JSpecify Authors | Apache 2.0 |
| nbvcxz | Copyright (c) 2017, Adam Brusselback | MIT |
| zxcvbn, the likely origin of most of nbvcxz's word lists | Copyright (c) 2012-2016 Dan Wheeler and Dropbox, Inc. | MIT |
| EFF's long word list, in nbvcxz | Electronic Frontier Foundation, https://www.eff.org/copyright | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |

nbvcxz doesn't say where its lists are from. Compared with zxcvbn 4.4.2's, all of its first names and surnames are there, and most of its English words. zxcvbn is MIT as a whole. It names US census data for the names and Wiktionary's frequency lists for the words. PR 5 checks every line of the table against each project's own licence file, and the table against the release build's list of dependencies.

The three texts are in `licences.xml` beside `strings.xml`, one item for each paragraph: the GPL as in this repository's `LICENSE`, the other two as published, word for word. As an `.xml` it's already among the files that make the tests run again, so no build script changes. The MIT text is there once for each of its two copyright lines.

## Accessibility

Page titles are headings. Each switch is one thing for a screen reader, with its name, its line, its role and On or Off, and the whole row can be tapped. On and off differ in shape and word, not only in colour. Messages and `lock_locked` are announced. Everything scrolls at 200% text.

## Tests

On the JVM:

- **`AppLock`:** never locked with the setting off, also after a cancelled ask of more than a minute; locked at the start with it on; 59 seconds away and 60; the phone turned, also behind the prompt; two windows, one left and both left; asks once by itself; an ask without an answer, and **Unlock** after it; each answer in time, after the app has locked again, and to a new `AppLock`; a yes just before the app is in front again; a change that waits when the app locks, then **Unlock**; no PIN on the phone, each of the three errors, `ERROR_HW_UNAVAILABLE`, and a start that throws; turning it on and off with each of these.
- **`SettingsFlow`:** each page and Back; every row of the messages table; late and double taps; a write that fails.
- **Hidden:** the four combinations of the two settings.
- **The pages:** the texts in `strings.xml` as in this spec, the three addresses, and the words of the three licence texts, by checksum.
- **`NoSavedStateTest`** gets new rules: `androidx.biometric` and `KeyguardManager` only in `AndroidLock.kt`, `createConfirmDeviceCredentialIntent` nowhere, `LocalUriHandler`, `openUri` and `ACTION_VIEW` only in the about page's file, `SharedPreferences` and `getSharedPreferences` only in the settings' store, and `clearFlags` and `FLAG_SECURE` only where the window is set.

On an emulator (API 36), recorded in the PRs: unlocking with the PIN and a fingerprint; leaving the prompt with Back, with Home and by the screen going off; the phone turned behind it; the app swiped away behind it and opened again; the PIN with "Don't keep activities" on; the process killed behind it; each setting kept once the app is closed, and the defaults on a new install; a share sheet left open for a minute by Home and by the screen going off, then the app opened from its icon and from recent apps; an app picked from the sheet, which stays open; a backup that's encrypted while the app is away and locks, whose picker waits for the unlocking; two windows, with each setting changed in one; a minute away on the start screen, in a session, behind a picker and behind the share sheet, with nothing typed lost; the phone's PIN removed with the lock on; a screenshot and recent apps with each combination of the settings; nothing of a session in the first frames after coming back, from a screen recording with the hiding taken out for that test only; the keyboard's flag on every kind of field; each link; every page in light, dark, 200% text and turned.

`androidApp` has no tests of its own, and gets none here because that takes a build script change. So what's in `AndroidLock`, `AndroidBackupFiles`, `AndroidExportSink` and the settings' store is checked on the emulator, and holds as few rules as it can.

Not tested: a real phone, face unlock, Android 15 or older, where the library asks in other ways, Android 17, and which keyboards do as they're asked.

## Protected changes this spec covers

- **App lock and screen privacy,** as above: when it locks, what unlocks it, what opens it without asking, and when `FLAG_SECURE` is on. `IME_FLAG_NO_PERSONALIZED_LEARNING` on every field.
- **The credit** to The School of Life on the about page: `credit`, word for word as it is in `practice.xml`. No new text from the article.
- **Sharing:** `FLAG_ACTIVITY_NEW_TASK` on the share sheet's intent. What's in it doesn't change.
- **Nothing the user wrote goes anywhere new.** The links carry the three fixed addresses.
- **Two permissions,** `android.permission.USE_BIOMETRIC`, and `android.permission.USE_FINGERPRINT` with `android:maxSdkVersion="27"`. Both come from the library, and `AndroidManifest.xml` adds only the limit: `<uses-permission android:name="android.permission.USE_FINGERPRINT" android:maxSdkVersion="27" />`. The merged manifest's allowlist gets the two names, and the check fails if `USE_FINGERPRINT` is there without that limit.
- **One dependency,** `androidx.biometric:biometric:1.4.0`, in `androidApp` only. It brings 13 more AndroidX libraries, among them `fragment` 1.6.2 and `appcompat` 1.2.0, all with checksums in `gradle/verification-metadata.xml`. It adds no activity, service, receiver or provider to the manifest.
- **No other manifest or build script change.**

## Out of scope

Encrypting the database, a PIN of the app's own, a choice of how long until it locks, locking single sessions, a theme or text size setting, a widget or shortcut. The privacy policy and the icon (bolt 8).

## Acceptance criteria

- Once it has locked, nothing the user wrote can be seen in the app or read by a screen reader before Android says it's them, unless there's nothing to ask with.
- With the default settings, screenshots and recent apps show nothing of the app.
- The APK has the two permissions above and no other new one.
- The app's own code has no new deprecated call.
- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The settings' store, `FLAG_SECURE` on by default, and the keyboard's flag | medium, as this spec names the changes |
| 2 | `SettingsFlow`, the settings page with **Hide from screenshots**, and the start screen's button | medium, as this spec names the changes |
| 3 | `androidx.biometric`, its checksums, the two permissions and the allowlist | high: a build script and a dependency |
| 4 | `AppLock`, `AndroidLock`, the locked page, the lock's switch, and the lock in `AndroidBackupFiles` and `AndroidExportSink` | medium, as this spec names the changes |
| 5 | The about and licences pages | medium, as this spec names the changes |
