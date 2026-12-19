# Bolt 3: storage

Every session is kept on the phone, saved as it's written, and lost only when the user deletes it. No screens: bolt 4 uses what this bolt builds.

## In scope

### Where the file is

`thyself.db`, SQLite, in Android's **no-backup directory** (`Context.getNoBackupFilesDir()`, through the driver's `useNoBackupDirectory`). Android leaves that directory out of backups whatever the rules say. `allowBackup="false"` alone isn't enough: on some phones it doesn't stop a transfer from one phone to another, and Android's documentation says a kind of transfer an app has no rules for is fully on. The one to an iPhone (Android 16 QPR2) is such a kind, and its section can't be written without an iOS app's details. ([Auto Backup](https://developer.android.com/identity/data/autobackup), checked 2026-12-19.) The data extraction rules stay as they are.

### The schema, version 1

One row for each session, in `shared/src/commonMain/sqldelight/io/github/thyselfapp/db/Session.sq`, for the SQLite 3.18 that Android 8 has (SQLDelight's default dialect):

```sql
CREATE TABLE session (
  id TEXT NOT NULL PRIMARY KEY,
  startedAtMillis INTEGER NOT NULL,
  offsetSeconds INTEGER NOT NULL,
  mode TEXT NOT NULL,
  finishedAtMillis INTEGER,
  notes TEXT NOT NULL
);

-- At most one unfinished session.
CREATE UNIQUE INDEX oneDraft ON session(finishedAtMillis IS NULL) WHERE finishedAtMillis IS NULL;
```

`notes` is everything the user wrote and the text it was written under, as one JSON document:

```json
[
  {
    "question": "anxious",
    "text": "What am I presently anxious about?",
    "fragments": [
      {
        "id": "5f0c…",
        "text": "the boiler",
        "chosen": true,
        "answers": [
          { "prompt": "anxious_steps", "promptText": "What steps do you need to take?", "text": "Ring the plumber." }
        ],
        "comesTo": "One phone call."
      }
    ]
  }
]
```

- **Why one document and not a table for each kind of thing:** a session is always written and read whole. One row can't be half saved, lose its children to a cascade, or mix them with another session's. It's a few kilobytes, so writing it on every change is cheap. Bolt 6's backup can use the same shape.
- `mode` is `full` or `short`, and `question` is `anxious`, `upset` or `excited`: fixed words in the code, not the enum names, so renaming one can't break stored data.
- Every field is always written, false and empty ones included. Reading is strict: an unknown word, a missing field or a missing question makes the session unreadable (below), never half read.
- Instants are kept to the millisecond. `startSession` and finishing round down to it, so a session read back equals the one saved.
- The session's date isn't stored. It's worked out from the start and the offset.
- No index holds anything the user wrote.

### The connection

- `secure_delete` is turned on in the open helper's `onConfigure`, so deleted text is overwritten in the file, and read back after opening. The write-ahead log stays off, because deleted text could stay in it. If either isn't as it should be, opening fails.
- This overwrites the database file. It can't promise anything about what the phone's flash storage keeps underneath, and the privacy policy (bolt 8) won't say it does.
- **A damaged database is never deleted.** Android's default is to delete a file SQLite calls corrupt, which would silently lose every session. The app's callback overrides `onCorruption` to leave the file alone.
- **A database from a newer version of the app** is left alone too. On Android the callback's `onDowngrade` throws the store's own error. Elsewhere the store reads the file's version before opening it, because SQLDelight's JDBC driver ignores a newer one.
- **An empty file** where the database should be counts as damaged. SQLite would otherwise treat it as new.

### `SessionStore`

In `io.github.thyselfapp.storage`: the only way in or out of the database. One class on SQLDelight, with one background thread that does all its reading and writing in order.

**Writing.** A screen hands over each new `Session` and doesn't wait:

- `keep(session)` remembers it as the newest version of that session and returns at once. The store writes it as soon as the thread is free. If changes come faster than they're written, only the newest **of each session** is written next. Finishing is the same call with a finished session, so starting another can't overtake it: sessions are written in the order they were first handed over.
- A finished session never changes. Once a finished version has been handed over, written or still waiting, any later `keep` for that ID is dropped, so an old screen can't reopen it.
- `delete(id)` drops anything waiting for that session, deletes the row, and ignores any later `keep` for that ID, so a deleted session can't come back.
- `flush()` waits until nothing is waiting, or fails if a write did. Screens call it when finishing and when the app goes to the background.
- It runs in a scope that outlives the screens, so leaving one doesn't cancel a write.

**When a write fails,** nothing is dropped: the session stays in memory as waiting, `status` becomes `Failed` with the kind of problem, and the next `keep` or `retry()` tries again. Each waiting session is tried in turn, so one that can't be written doesn't hold up the rest. `delete` still runs, so a full disk can't stop the user freeing space. `status` is a `StateFlow` of `Saved`, `Saving` or `Failed`.

**Reading** sees what's waiting as well as what's written:

- `draft()`: the unfinished session, or null. It's null as soon as that session's finished version is handed over.
- `session(id)`, and `history()`, a `Flow` of every finished session's ID, start, offset and mode, by date and then start, newest first. It holds nothing the user wrote. It emits again when a finished session is handed over, not only once it's written.
- `finishedBetween(from: LocalDate, to: LocalDate)`: whole sessions, for exporting a range. The dates are compared in Kotlin, with each session's own offset. Unreadable sessions are left out and their IDs returned alongside, so an export can say so.
- Long documents are read in pieces of 256K characters, at most 1 MB each, because Android refuses a row over about 2 MB.

**An unreadable session** doesn't hide the others. It's still in `history()`, marked unreadable and with no mode if that's the unknown part. Reading it gives an error, its row is never written to, and it can be deleted. An unreadable draft is reported as one, and stays until the user deletes it. Until then a new draft can't be written: it waits in memory and `status` is `Failed` with `DRAFT_IN_THE_WAY`, so bolt 4 has to offer deleting the old one before starting.

**Errors** are one type, `StorageException`, with a kind: `FULL` (no space), `DAMAGED`, `NEWER` (a newer app wrote it), `UNREADABLE` (one session), `DRAFT_IN_THE_WAY`, `OTHER`. Once the database is `DAMAGED` or `NEWER`, the store stops trying until the app restarts. What's waiting stays in memory and can still be read, so the user can copy it out, but it's lost when the app closes. The message never has user text in it, and the original isn't attached as the cause: SQLite's message can quote a value, and the JSON library's quotes its input.

### Migrations

There are none yet, but the way they're checked is set now:

- `verifyMigrations` is on, and the schema of each released version is kept as a `.db` file beside the `.sq` files. `./gradlew check` fails if the migrations don't lead from each of them to the current schema.
- From `v1.0.0` on, a schema change needs a `.sqm` migration, a new `.db` file and a test that opens an old database with invented content and reads every field back. Until then, version 1 can change freely.
- A change to the shape of `notes` counts as a schema change, with a new version and the same test.
- No migration may lose anything the user wrote. Its test compares every session, and their number, before and after.

### Tests

On the JVM, with SQLDelight's JDBC driver on a real file, with `secure_delete` given as a connection property:

- A round trip for every field: both modes, drafts and finished, unchosen fragments with writing, unknown prompt IDs, emoji, quotes and line breaks. One golden `notes` document, so its shape can't change by accident.
- A second draft is refused by the database itself.
- Finishing a session and starting another at once saves both. A late draft doesn't reopen a finished session, whether the finished one is written or still waiting. Deleting while a write is waiting leaves nothing.
- A failed write keeps the session, `flush()` reports it, and the next try saves it. Fast changes end with the newest saved. One session that can't be written doesn't stop another, and deleting works while writes fail. Cancelling a screen's scope doesn't cancel a write.
- Deleting removes the row, and its text is in neither the database file nor its journal.
- An unreadable session is listed, gives an error, doesn't change and can be deleted, and the others still read.
- A damaged file, and one from a newer version, give the right kind of error and keep their bytes.
- A marker word that was being saved or read is never in an exception's message or causes.

On the emulators (API 26 and a current one), recorded in the PR because CI has none: the settings are as they should be when read back; the file is in the no-backup directory; a 3 MB answer, not all ASCII, reads back; a damaged file, and one from a newer version, are kept and give the right error; the statements run on Android 8's SQLite; and a session survives the process being killed right after a change.

## Protected changes this spec covers

- **Schema:** version 1 exactly as above, the shape of `notes` included, and the `.db` copy of it that migrations are checked against.
- **Dependencies** (Apache-2.0, from Maven Central except where noted), each at the version the PR checks:
  - `app.cash.sqldelight:gradle-plugin` (the `app.cash.sqldelight` plugin), `app.cash.sqldelight:coroutines-extensions`, `app.cash.sqldelight:android-driver`, and, for iOS builds, `app.cash.sqldelight:native-driver`. The Android driver brings `androidx.sqlite:sqlite` and `sqlite-framework` from Google Maven.
  - `org.jetbrains.kotlinx:kotlinx-serialization-json` and Kotlin's own serialization plugin, for `notes`.
  - `org.jetbrains.kotlinx:kotlinx-coroutines-core`, which Compose already brings in, and `org.jetbrains.kotlinx:kotlinx-coroutines-test` for tests.
  - For tests only, `app.cash.sqldelight:sqlite-driver`, which brings `org.xerial:sqlite-jdbc`. It has native libraries and never goes in the APK.

The user's words are written to `thyself.db` and nowhere else.

## Out of scope

Screens, including what a storage error looks like (bolt 4). Exports (bolt 5). The backup file, and adding sessions from one (bolt 6). Encryption at rest: not in v1, as the plan says.

## Acceptance criteria

- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.
- The release APK has no native library from this bolt, and its permissions are unchanged.
- Killing the app right after typing loses at most the changes not yet written.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The dependencies, the plugin and `verifyMigrations` in the build, checksums, and the schema it needs to build | high (build scripts) |
| 2 | Opening the database safely, the `notes` format, reading and writing one session | medium |
| 3 | `SessionStore`: the queue, history, deleting, errors | medium |
