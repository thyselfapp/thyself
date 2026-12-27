# Thyself: plan

A daily notebook for philosophical meditation, a practice from [The School of Life](https://www.theschooloflife.com/) (["Philosophical Meditation"](https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/) in The Book of Life, [archived copy](https://web.archive.org/web/20190818152857/https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/)). Three questions: what am I anxious about, upset about, excited about. For each, tip out fragments without explaining them, then pick one or two and question them until they make sense. The app makes a session quick to start and easy to finish, keeps every session on the phone, and exports what was written as Markdown, to read or share wherever the user chooses.

## Goals

- **A session in one sitting:** one step on screen at a time, with a listing step for each question. Fragments first, entered fast as chips. Then choose one or two and unpack them with that question's prompts. A **full** mode (20 to 30 minutes) and a **short** mode (about 5: one fragment per question, then unpack the one with the most charge).
- **History:** past sessions listed by date and readable in full. An unfinished session is kept and can be resumed.
- **Export, the main point:** one session or a date range as Markdown, through the Android share sheet or copied to the clipboard. The export carries the questions and prompts beside the answers, so a reader coming to it cold understands the structure.
- **Backup and restore:** a full backup file, exported and imported by the user, so nothing is lost when the phone changes. It's the only way the data survives a new phone, by design.
- **Private by design:** no network access at all, no account, no analytics, no cloud backup. Data leaves the device only through an export the user starts.
- Free and open source (GPL-3.0-or-later), published on F-Droid.
- Android first; Kotlin Multiplatform and Compose Multiplatform, so an iOS app needs only a thin wrapper.

## Non-goals for v1

- Any network access, sync or account. Not later either, without a new decision (see Decisions).
- AI or LLMs in the app. Whatever is done with a session after an export happens outside the app.
- Reminders. They're the first thing in Later.
- Search, tags, mood tracking, statistics, streaks. Streaks in particular don't suit a practice that's meant to be forgiving.
- Voice notes, photos, rich text.
- Translations. All text is in string resources so they're possible, but the quoted prompts exist only in English.
- iOS builds.

## The practice in the app

### Quoted from the article

The three questions and the short prompts are quoted from the article, word for word except where noted below, credited to The School of Life with a link, in the app (on the about screen and at the foot of every export) and in the README. Nothing longer is quoted: not the explanations, not the worked examples, not the exercises' framing. The article is [CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/), which F-Droid won't accept for bundled content and which doesn't mix with the GPL, so everything else the app says about the practice is written for this project and is GPL like the code.

| | Question | Prompts for the fragments | Prompts for unpacking |
|---|---|---|---|
| 1 | What am I presently anxious about? | Hints: Work, Relationships, Children/Parents, Health, Money, Things I have to do | Practical: What steps do you need to take? What do others need to do? What needs to happen when? Emotional: Describe the feeling in more detail. What do you feel it points to? The worst case: What are the real dangers? How might I still be OK, even if it all fell apart? |
| 2 | What am I presently upset about? | How have others hurt you? What are you sad, distressed, nostalgic, wounded about? | What is it about these things that bothers you? Go into as much detail as possible. If this had happened to a friend, how would you advise them? What might you say? |
| 3 | What am I presently excited about? | Moments of envy. Day dreams. How nice someone or something was. | Describe your excitement as if to a sympathetic, interested friend. This exciting thing holds a clue to what is missing in your life; what might be missing? If this thing could talk, what might it tell me? If this thing could try to change my life, what changes might it advise? If other parts of my life were more like this, what might they be like? |

The exact list, and which prompts the short mode shows, are set in bolt 2's spec. "The worst case" is our heading, not a quote. One change from the article: "How might we still be OK" becomes "How might **I** still be OK", since this is one person's notebook. The prompts that say "you" are kept as written. Because one prompt is changed, the credit says the questions and prompts are quoted and adapted, not only quoted.

### Written for this project

Short lines of our own, a sentence or two each, shown where they help and never in the way:

- **What each question gives you:** a list of steps, or a fear cut down to size; the real cause, not a general resentment; a direction.
- **The principles:** listing helps before anything is solved. Assume there's an upset, even when you don't feel one (shown when question 2 has no fragments yet). Excitement is information, though easily misread. Expect a mess.
- A short "how this works", three lines under the choice of mode and on the about screen.

### What a session holds

- When it started (an instant and the device's UTC offset then, so it's listed under the date it was started there), its mode, and whether it's finished.
- For each question: its fragments in order, and which were chosen to unpack.
- For each chosen fragment: an answer to each prompt the user filled in, and one closing line, **what it comes to** (steps, the cause, a direction). Empty prompts are fine and aren't exported.
- **The prompt text as it was shown**, stored beside each answer, so an old session still reads and exports correctly if the wording changes later.

## Export

Markdown (decided 2026-12-11), because it reads well as plain text anywhere and needs no parsing. A sample, with invented content:

```markdown
# Philosophical meditation: Tuesday 8 December 2026

Full session, started 07:12.

Three questions, from The School of Life's practice of philosophical meditation. For each, fragments are listed first, without explanation. Then one or two are unpacked with the prompts shown.

## 1. What am I presently anxious about?

Fragments: the boiler, the quarterly report, the party on Saturday

### Unpacked: the quarterly report

**What steps do you need to take?**
Draft the numbers by Thursday and ask for the missing figures today.

**What are the real dangers?**
That it's late, and someone is mildly annoyed.

**What it comes to:** two steps, and the fear is smaller than it felt.

## 2. What am I presently upset about?

Fragments: a curt message, the noise upstairs

…

---
Questions and prompts quoted, with small changes, from "Philosophical Meditation" by The School of Life, https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/
```

- A date range is one document: a line naming the range and the number of sessions, then each session in date order, oldest first.
- **Share sheet:** plain text through `ACTION_SEND`. Above a size limit set in bolt 5 (Android's binder limit is around 1 MB, and some apps refuse far less), it's shared as a `.md` file through a `FileProvider` instead, in a folder of its own in the app's cache, deleted at the next export, at the next app start, and when a session is deleted.
- **Clipboard:** marked sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`), so Android 13 and later don't show it in the copy preview.
- Unfinished sessions are exported only when they're picked on their own, and say so.

## Decisions

- **No network, ever, at the platform level.** The manifest has no `INTERNET` permission, so the app can't open a socket even by mistake through a library. A build check fails if the merged manifest gains any permission not on a short allowlist. Adding network access is never covered by a bolt spec (see How work is done): it's its own high-tier change.
- **Nothing leaves the device except through an export the user starts:** no cloud backup (`allowBackup=false`, `fullBackupContent=false`, data extraction rules excluding every domain, and the database in Android's no-backup directory), no logging of anything the user wrote, no crash reporting, no notification showing their words.
- **Storage: SQLite through [SQLDelight](https://github.com/sqldelight/sqldelight)** (Cash App, Apache-2.0), `app.cash.sqldelight` 2.4.1 on Maven Central (checked 2026-12-10), plugin included, so no Gradle Plugin Portal.
  - Why a database at all: sessions grow every day and are read by date range; one write per keystroke for autosave has to be cheap and atomic. A JSON blob in `multiplatform-settings`, as Drying Day uses for places, would rewrite everything on every keystroke. Each session is one row, its writing one JSON document, because it's always read and written whole.
  - Why SQLDelight over Room KMP: the schema and every migration are plain `.sq` and `.sqm` files, so a schema change is a readable diff, and the plugin checks migrations against the schema in `./gradlew check`. It generates code with its own plugin, without KSP. On Android it uses the platform's SQLite, so no native library ships in the APK, which keeps the APK small and reproducible builds simpler. The iOS driver is part of the same project. Room KMP (`androidx.room` 2.8.5) would do the job too, but needs KSP and, on iOS, a bundled SQLite.
  - `PRAGMA secure_delete = ON`, so a deleted session's text is overwritten in the file rather than left in free pages.
  - No encryption at rest in v1 (decided 2026-12-11). Android's file-based encryption already protects the app's private storage while the phone is locked, and the database never leaves it. [SQLCipher](https://github.com/sqlcipher/sqlcipher-android) (`net.zetetic:sqlcipher-android`, BSD-style, F-Droid friendly) is the option if that changes; it would add a native library.
- **Backup format: one JSON file, encrypted with a passphrase** (decided 2026-12-11), with a format version, every session and the prompt text stored with it. Written and read through the system file picker (`ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT`), so the app needs no storage permission. Import adds sessions it doesn't have, by ID, and never overwrites or deletes one; it shows what it will add before it does. The user chooses the passphrase when exporting and types it again to import. Encryption uses the platform's own cryptography (on Android, `javax.crypto`: AES-256-GCM, with the key derived from the passphrase by a slow key derivation function), so it needs no new dependency; bolt 6's spec names the algorithm, its parameters and the file layout. The passphrase is never stored. A forgotten passphrase means the backup can't be read, and the app says so before writing one.
- **App lock: an option, off by default** (decided 2026-12-11). When on, the app asks for the phone's biometric or its PIN, pattern or password on opening and after it has been in the background for a while, through `androidx.biometric`. That brings the app's only two permissions, `USE_BIOMETRIC` and, on Android 8 only, `USE_FINGERPRINT`. Android gives both without asking. Bolt 7's spec sets the delay.
- **Hidden from screenshots and the recents screen by default** (`FLAG_SECURE`), with a setting to turn it off, for example to take screenshots for the store listing. Always on while the app lock is.
- **A finished session can't be changed in v1** (decided in bolt 5). It can be read, exported and deleted, after a question.
- **Reminders: later** (decided 2026-12-11). v1 has no permission that Android asks the user about.
- **F-Droid compatible from the first commit.** No Google Play Services, Firebase or proprietary libraries; the build fails if one appears. FLOSS JDK (Temurin). Builds from the command line on Linux. Store metadata in `fastlane/metadata/android/`. Aim for reproducible builds.
- **No personal content in the repository.** Fixtures, tests, screenshots and the export sample use invented content only, written to be obviously invented.
- **Name: Thyself,** from "know thyself". It names the aim, not something the app does: the app only holds what's written, and the thinking is the user's. On GitHub it's `thyselfapp/thyself`, because the plain `thyself` is someone's account.
- **App ID:** `io.github.thyselfapp`.
- **Stack:** Kotlin, Compose Multiplatform, SQLDelight, kotlinx.serialization (backup), kotlinx-datetime. Manual dependency wiring, no DI framework, no navigation library. Versions pinned in `gradle/libs.versions.toml`, every artifact pinned by SHA-256 in `gradle/verification-metadata.xml`.

## How work is done

As in Drying Day, adapted where its rules were about weather and location.

Work is split into **bolts**: coherent slices of hours to a day or two, each with a spec in `docs/bolts/`. A bolt ships as several **small PRs**, each reviewable in about ten minutes (aim for under ~300 changed lines, not counting generated files and fixtures).

For each PR:

1. Branch `bolt/NN-short-name` (one per PR), in its own git worktree when bolts run in parallel.
2. Tests first, then code. A Stop hook runs `./gradlew check` and won't let the agent finish while it fails.
3. Review round 1: `/code-review` in a fresh context (bugs).
4. Review round 2: a fresh subagent reviews the diff against the bolt spec, skipping style.
5. Review round 3, for storage, export, backup, permissions, manifest, dependencies and release changes: `/security-review`.
6. Fix confirmed findings only; record each finding and what was done in the PR description. Re-run checks.
7. Risk tier assigned and the PR merged or flagged per [review-policy.md](review-policy.md). The agent merges low and medium PRs; the maintainer is asked only for decisions, which mostly means the bolt's spec.

A spec names each protected change the bolt needs precisely enough to be checked against a diff. What the spec names, the implementing PRs can ship without another approval. Protected paths (build scripts, CI, the guardrails, the specs themselves) go in their own small PRs, apart from the feature.

### What changes from Drying Day's rules

Bolt 1 copies Drying Day's review policy, REVIEW.md, hooks, subagents, CI, CODEOWNERS, PR template, ruleset and dependency verification script, then changes only this:

- **Dropped:** the weather source, location, the reference set and its fetch script, Open-Meteo attribution, time zones of a forecast location, drying thresholds.
- **Protected changes, added:**
  - Anything that writes the user's words anywhere but the app's private database: logs, files, the clipboard, share intents, notifications.
  - The database schema and migrations (`.sq`, `.sqm`) and the backup format: a mistake there loses someone's journal.
  - The quoted text from the article and its credit, because what may be quoted is a licence decision.
  - App lock and screen privacy behaviour.
- **Never covered by a spec, always high:** adding network access in any form (the `INTERNET` permission, a networking library), as well as Drying Day's two: deleting or weakening tests, and loosening a check (a lint rule switched off on one declaration, with its reason beside it, isn't loosening: see the review policy).
- **REVIEW.md's "Important":** data loss (a lost draft, an import that overwrites, a migration that drops a column), data leaving the device, a crash, a session listed under the wrong date, an export that pairs an answer with the wrong prompt, a new permission, F-Droid breakage, personal content in the repository, and article text beyond the agreed quotes.
- **`maintainer.py` and the merge gate:** the account names, the gh config directory and the repository change; the list of files that are never low gains the SQLDelight schema and migrations.

## Bolts

| # | Bolt | Delivers |
|---|---|---|
| 0 | Toolchain | JDK, Android SDK, `gh` on the dev machine (done, no PR) |
| 1 | Walking skeleton | Project builds, tests, lints and runs a placeholder screen; the no-permissions manifest check; CI; risk-tier machinery; contributor docs |
| 2 | The practice | Pure shared code: the questions and prompts (quoted, credited) and our own explanations as resources; the session model; full and short mode rules; the Markdown renderer for one session and a range, tested against golden files |
| 3 | Storage | SQLDelight schema; a repository for sessions; autosave on every change; one unfinished session at a time; delete with `secure_delete`; migration checks in `check` |
| 4 | Session flow | Start screen (full or short, resume a draft); a listing step for each question, with fragments as chips, then unpacking steps: choose one or two, answer the prompts, what it comes to; finish. Picks the design system |
| 5 | History and export | Past sessions by month, read one, delete one (a finished session can't be changed); export one, several or the unfinished session through the share sheet or the clipboard, file sharing above the size limit |
| 6 | Backup and restore | Full backup through the file picker, import that only adds, round-trip tests, reading older format versions; passphrase encryption |
| 7 | Privacy controls and about | App lock, hiding the app from screenshots and recents, asking the keyboard not to learn, settings and about screens with the credit |
| 8 | Release | Icon, fastlane metadata, screenshots of invented sessions, release signing, privacy policy, reproducibility check, draft fdroiddata metadata, `v1.0.0` |

Once bolt 2's first PR (the session types) is merged, the rest of bolt 2 and bolt 3 can run in parallel. Once bolt 3 is merged, bolts 4, 5 and 6 can. Bolt 7 follows 4.

## Later

- A daily reminder at a time the user picks (`POST_NOTIFICATIONS`, an exact or inexact alarm, re-armed after reboot). The notification never shows anything written.
- Carry an unresolved fragment into the next session.
- Search across sessions.
- iOS app.
- Markdown import, for sessions written on paper or elsewhere.
