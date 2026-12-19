# Bolt 3: storage

Every session is kept on the phone, saved as it's written, and lost only when the user deletes it. No screens: bolt 4 uses what this bolt builds.

## In scope

### Where the file is

`thyself.db`, SQLite, in Android's **no-backup directory** (`Context.getNoBackupFilesDir()`, through the driver's `useNoBackupDirectory`). Android leaves that directory out of backups whatever the rules say. `allowBackup="false"` alone isn't enough: on some phones it doesn't stop a transfer from one phone to another, and Android's documentation says a kind of transfer an app has no rules for is fully on. The one to an iPhone (Android 16 QPR2) is such a kind, and its section can't be written without an iOS app's details. ([Auto Backup](https://developer.android.com/identity/data/autobackup), checked 2026-12-19.) The data extraction rules stay as they are.

### The schema, version 1

In `shared/src/commonMain/sqldelight/io/github/thyselfapp/db/`, for the SQLite 3.18 that Android 8 has (SQLDelight's default dialect):

```sql
CREATE TABLE session (
  id TEXT NOT NULL PRIMARY KEY,
  startedAtMillis INTEGER NOT NULL,
  offsetSeconds INTEGER NOT NULL,
  mode TEXT NOT NULL,
  finishedAtMillis INTEGER
);

CREATE TABLE questionNotes (
  sessionId TEXT NOT NULL REFERENCES session(id) ON DELETE CASCADE,
  question TEXT NOT NULL,
  text TEXT NOT NULL,
  PRIMARY KEY (sessionId, question)
);

CREATE TABLE fragment (
  id TEXT NOT NULL PRIMARY KEY,
  sessionId TEXT NOT NULL,
  question TEXT NOT NULL,
  position INTEGER NOT NULL,
  text TEXT NOT NULL,
  chosen INTEGER NOT NULL,
  comesTo TEXT NOT NULL,
  FOREIGN KEY (sessionId, question) REFERENCES questionNotes(sessionId, question) ON DELETE CASCADE
);

CREATE TABLE answer (
  fragmentId TEXT NOT NULL REFERENCES fragment(id) ON DELETE CASCADE,
  promptId TEXT NOT NULL,
  promptText TEXT NOT NULL,
  position INTEGER NOT NULL,
  text TEXT NOT NULL,
  PRIMARY KEY (fragmentId, promptId)
);

CREATE INDEX fragmentSession ON fragment(sessionId);
CREATE INDEX sessionStarted ON session(startedAtMillis);
```

- `mode` is `full` or `short`, and `question` is `anxious`, `upset` or `excited`: fixed words in the code, not the enum names, so renaming one can't break stored data.
- Instants are kept to the millisecond. `startSession` and finishing round to it, so a session read back equals the one saved.
- The session's date isn't stored. It's worked out from the start and the offset.

### The connection

Set every time the database opens, before anything else: `foreign_keys = ON`, and `secure_delete = ON`, so deleted text is overwritten in the file. The write-ahead log stays off, because deleted text could stay in it.

**A damaged database is never deleted.** Android's default is to delete a file SQLite calls corrupt, which would silently lose every session. The app's callback overrides `onCorruption` to leave the file alone. If the database can't be opened or read, for that or any other reason, the store says so, and nothing writes over the file. Bolt 4 shows it.

### `SessionStore`

In `io.github.thyselfapp.storage`, an interface with one implementation on SQLDelight. All its functions suspend and run on one background thread, so writes happen in order.

- `draft()`: the unfinished session, or null.
- `save(session)`: in one transaction, makes the rows match the session, writing only those that changed. Saving a new draft while a different one exists fails: **there's one draft at a time**, and the caller finishes or deletes the first.
- `session(id)`, and `finished()`, a `Flow` of every finished session's ID, start, offset and mode, newest date first. It holds nothing the user wrote.
- `finishedBetween(from, to)`: the full sessions, for exporting a range.
- `delete(id)`.

Each returns or throws one kind of error, `StorageException`, whose message never has user text in it. SQLite's own message can quote a value, so the original is not attached as its cause.

### `DraftSaver`

Saves the draft as it's written, so a screen only has to hand over each new `Session`.

- Each change is saved straight away, off the main thread. If changes come faster than they're written, only the newest is written next. Nothing waits for a pause in typing.
- It runs in a scope that outlives the screen, so leaving doesn't cancel a save. `flush()` waits until the newest change is written, for finishing and for when the app goes to the background.
- **If a save fails,** the session stays in memory, the state becomes `Failed`, and the next change or `retry()` tries again. Bolt 4 shows it. Nothing is dropped quietly.

### Migrations

There are none yet, but the way they're checked is set now:

- `verifyMigrations` is on, and the schema of each released version is kept as a `.db` file beside the `.sq` files. `./gradlew check` fails if the migrations don't lead from each of them to the current schema.
- From `v1.0.0` on, a schema change needs a `.sqm` migration, a new `.db` file and a test that opens an old database with invented content and reads every field back. Until then, version 1 can change freely.
- No migration may drop a column or table that holds the user's words.

### Tests

On the JVM, with SQLDelight's JDBC driver and the same connection settings:

- A round trip for every field: both modes, drafts and finished, unchosen fragments with writing, unknown prompt IDs, emoji, very long text, line breaks and quotes.
- Saving a changed session changes only the rows it has to, and removes rows for what was removed. Order is kept.
- A second draft is refused, and the first is untouched.
- Deleting removes every row of that session and no others. Its text is no longer anywhere in the file's bytes.
- `DraftSaver`: fast changes end with the newest saved; a failure keeps the session and the next try saves it; `flush()` waits; cancelling the screen's scope doesn't cancel a save.
- A damaged file, and one from a newer version, give an error and keep their bytes.
- An exception's message and causes never contain a marker word that was being saved.

On the emulator, recorded in the PR because CI has none: the file is in the no-backup directory, `adb shell bmgr` and a device transfer leave it out as far as the emulator can show, and a session survives the process being killed right after a change.

## Protected changes this spec covers

- **Schema:** version 1 exactly as above.
- **Dependencies** (Maven Central, Apache-2.0), each at the version the PR checks:
  - `app.cash.sqldelight:gradle-plugin` (the `app.cash.sqldelight` plugin), `app.cash.sqldelight:coroutines-extensions`, `app.cash.sqldelight:android-driver`, and, for iOS builds, `app.cash.sqldelight:native-driver`.
  - `org.jetbrains.kotlinx:kotlinx-coroutines-core`, which Compose already brings in, and `org.jetbrains.kotlinx:kotlinx-coroutines-test` for tests.
  - For tests only, `app.cash.sqldelight:sqlite-driver`, which brings `org.xerial:sqlite-jdbc`. It has native libraries and never goes in the APK.

The user's words are written to `thyself.db` and nowhere else.

## Out of scope

Screens, including what a storage error looks like (bolt 4). Exports (bolt 5). The backup file, and adding sessions from one (bolt 6). Encryption at rest: not in v1, as the plan says.

## Acceptance criteria

- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.
- The release APK has no native library from this bolt, and its permissions are unchanged.
- Killing the app right after typing loses at most the change being written.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The dependencies, the plugin and `verifyMigrations` in the build, checksums, and the schema it needs to build | high (build scripts) |
| 2 | `SessionStore`, the drivers and the connection settings | medium |
| 3 | `DraftSaver` | medium |
