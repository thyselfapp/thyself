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

SQLDelight checks this schema against SQLite 3.18 when it builds, so a SQLDelight version that can't read the index fails the build. Replacing the index changes the schema above, so this spec is changed first; before v1.0.0 that needs no migration (see Migrations).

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
- Every field is always written, false and empty ones included. Reading is strict: anything that can't be turned into a `Session` makes that session unreadable (below), never half read. That covers unknown words or fields, missing or null ones, wrong types, an impossible offset, and anything bolt 2's `Session` refuses to be made from. The mode rules (how many fragments may be chosen) aren't checked again, so changing them later can't make old sessions unreadable.
- Instants are kept to the millisecond. `startSession` and `finish` from bolt 2 round down to it (PR 2 adds that), so a session read back equals the one saved.
- The session's date isn't stored. It's worked out from the start and the offset.
- No index holds anything the user wrote.

### The connection

- `secure_delete` is turned on in the open helper's `onConfigure`, so deleted text is overwritten in the file, and read back after opening. The helper turns the write-ahead log off and `journal_mode` is set to `DELETE`, because deleted text could stay in a log or a kept journal. If any of these isn't as it should be, opening fails with `OTHER`.
- This overwrites the database file. It can't promise anything about what the phone's flash storage keeps underneath, and the privacy policy (bolt 8) won't say it does.
- **A damaged database is never deleted.** Android's default is to delete a file SQLite calls corrupt, which would silently lose every session. The app's callback overrides `onCorruption` to leave the file alone.
- **The file is checked before it's opened,** the same way on every platform, by reading its header: if it isn't an SQLite file it's damaged, and if its version is above this app's it's from a newer one. Either way it's left alone and opening fails. If there's a journal beside it, a write was cut short: SQLite repairs the file from it as it opens, so only SQLite decides whether that one is damaged. An empty file is treated as new: SQLite leaves one if the app is killed while first creating the database, and there's nothing in it to lose.

### `SessionStore`

In `io.github.thyselfapp.storage`: the only way in or out of the database. One class on SQLDelight, whose functions suspend, run one at a time on one background thread, and either finish or throw.

- `start(session)` adds a new unfinished session. It fails if there's already one, if the ID is known, or if the session is finished.
- `save(session)` **only ever updates a row that's there and unfinished.** If it's finished or deleted, nothing is written and the call fails with `GONE`. So no late or stale write can reopen a finished session or bring back a deleted one, even after a restart. Finishing is a `save` of the finished session.
- `delete(id)` deletes the row, finished or not, readable or not. If there's none, it has nothing to do and succeeds.
- `draft()`: the unfinished session, an unreadable one's ID, or null.
- `session(id)`: one whole session.
- `history()`: a `Flow` of every finished session's ID, start, offset and mode, by date and then start, newest first. It holds nothing the user wrote.
- `finishedBetween(from: LocalDate, to: LocalDate)`: whole sessions, for exporting a range. The dates are compared in Kotlin, with each session's own offset. Unreadable sessions are left out and their IDs returned alongside, so an export can say so.
- Long documents are read in pieces of 256K characters, at most 1 MB each, in one transaction, because Android refuses a row over about 2 MB.

**An unreadable session** doesn't hide the others. It's in `history()`, which reads only the columns, so it marks the ones with an impossible offset or an unknown mode and places them by their start in UTC. Writing that can't be read shows up when the session is opened or exported. Nothing writes to its row by itself, and it can be deleted. The one exception is a `save` from a screen that still has that session whole in memory, which puts the writing right; `save` only changes an unfinished row, so this is for a draft only. An unreadable finished session can only be deleted.

**Errors** are one type, `StorageException`, with a kind:

| Kind | When |
|---|---|
| `FULL` | SQLite says the disk is full |
| `DAMAGED` | The header check, or SQLite saying the file is corrupt or not a database, at any point |
| `NEWER` | The header check |
| `UNREADABLE` | That one session can't be read |
| `DRAFT_EXISTS` | `start` while another session is unfinished |
| `GONE` | `save` to a row that's finished or not there |
| `OTHER` | Anything else |

After `DAMAGED` or `NEWER`, every call fails the same way until the app restarts. Updating the app fixes `NEWER`. For `DAMAGED`, `setAside()` renames the file and its journal, keeping every byte, and opens a new database. Only the user can choose that, on a screen in bolt 4 that says what it means; without it, they could never use the app again without clearing it. `history()` ends with the exception, also when the file is set aside, and can be collected again. Nothing is ever renamed over an older set-aside copy. Running out of memory, and other failures of the app itself, aren't storage errors and pass through `SessionStore` unchanged. `DraftSaver` turns them into `OTHER`, so that the writing stays in memory and can be tried again. The message never has user text in it, and the original isn't attached as the cause: SQLite's message can quote a value, and the JSON library's quotes its input.

### `DraftSaver`

Saves one open session, so a screen doesn't wait for each keystroke. There's a new one for each session that's started or picked up again, so nothing meant for one session can reach another. Everything it does runs in a scope that outlives the screens: leaving a screen never cancels a write, a finish or a discard, only the waiting for it.

- `change(session)` returns at once. It's written as soon as the last write is done, and if several changes come meanwhile only the newest is written.
- `status` is a `StateFlow`: `Saved`, `Saving`, `Failed` with the kind, or `Closed`. A failed change stays in memory, where the screen can still show it, and the next change or `retry()` tries again.
- `finish(at)` waits for any write that's running, saves the newest version as finished, and returns once it's on disk.
- `discard()` waits for any write that's running, and deletes the session.
- If `finish` or `discard` fails, it throws and nothing is dropped: the session is still open and unfinished with its newest version in memory, `status` is `Failed`, and the user can carry on writing, finish or discard.
- Once one has worked, `status` is `Closed`. Later changes are ignored, and calling either again does nothing. Bolt 4 starts another session only then.

### Migrations

There are none yet, but the way they're checked is set now:

- `verifyMigrations` is on, and the schema of each released version is kept as a `.db` file beside the `.sq` files. `./gradlew check` fails if the migrations don't lead from each of them to the current schema.
- From `v1.0.0` on, a schema change needs a `.sqm` migration, a new `.db` file and a test that opens an old database with invented content and reads every field back. Until then, version 1 can change freely.
- A change to the shape of `notes` counts as a schema change, with a new version and the same test.
- No migration may lose anything the user wrote. Its test compares every session, and their number, before and after.

### Tests

On the JVM, with SQLDelight's JDBC driver on a real file, with `secure_delete` given as a connection property:

- A round trip for every field: both modes, drafts and finished, unchosen fragments with writing, unknown prompt IDs, emoji, half an emoji (escaped in the JSON), quotes and line breaks. One golden `notes` document, so its shape can't change by accident.
- `start` is refused while there's an unfinished session, by the store and by the database itself.
- `save` to a finished session, and to a deleted one, changes nothing and fails with `GONE`, also from a new store on the same file. `start` with a known ID or a finished session fails.
- `DraftSaver`, with a store that can be made to fail: fast changes end with the newest saved; a failed write keeps the change and `retry()` saves it; a change that's waiting when `finish` is called is in the finished session, and nothing is written after `Closed`; `finish` and `discard` each fail and then work, with nothing lost between; the caller being cancelled during any of them leaves the saver in a state that matches the file; calling `finish` twice is fine.
- `setAside()` keeps the damaged file's bytes and the app can save again.
- Deleting removes the row, and its text is in neither the database file nor its journal.
- An unreadable session is listed, gives an error, doesn't change and can be deleted, and the others still read: one case for each way of being unreadable. A `save` of an unreadable draft puts it right; one of an unreadable finished session fails with `GONE`.
- A file that isn't a database, one with a damaged page and one from a newer version give the right kind of error and keep their bytes. An empty file opens as new.
- A document of several pieces, with an emoji where two meet, reads back whole.
- A marker word that was being saved or read is never in an exception's message or causes.

On an emulator (API 36), recorded in the PR because CI has none: the settings are as they should be when read back; the file is in the no-backup directory; a 3 MB answer, not all ASCII, reads back; a damaged file, and one from a newer version, are kept and give the right error; and a session survives the process being killed right after a change is reported `Saved`, and right after `finish` and `discard` return.

Nothing runs on Android 8's own SQLite before release. SQLDelight checks the statements against the 3.18 dialect when it builds, which covers their syntax but not how that version behaves. The PRs say so.

## Protected changes this spec covers

- **Schema:** version 1 exactly as above, the shape of `notes` included, and the `.db` copy of it that migrations are checked against.
- **Dependencies** (Apache-2.0, from Maven Central except where noted), each at the version the PR checks:
  - `app.cash.sqldelight:gradle-plugin` (the `app.cash.sqldelight` plugin), `app.cash.sqldelight:coroutines-extensions`, `app.cash.sqldelight:android-driver`, and, for iOS builds, `app.cash.sqldelight:native-driver`. The Android driver brings `androidx.sqlite:sqlite` and `sqlite-framework` from Google Maven.
  - `org.jetbrains.kotlinx:kotlinx-serialization-json` and Kotlin's own serialization plugin, `org.jetbrains.kotlin.plugin.serialization` (artifact `org.jetbrains.kotlin:kotlin-serialization`), at the same version as Kotlin, for `notes`. Its plugin marker is on Maven Central, so it needs no Gradle Plugin Portal.
  - `org.jetbrains.kotlinx:kotlinx-coroutines-core`, which Compose already brings in, and `org.jetbrains.kotlinx:kotlinx-coroutines-test` for tests.
  - For tests only, `app.cash.sqldelight:sqlite-driver`, which brings `org.xerial:sqlite-jdbc`. It has native libraries and never goes in the APK.

The user's words are written to `thyself.db` and nowhere else.

## Out of scope

Screens, including what a storage error looks like (bolt 4). Exports (bolt 5). The backup file, and adding sessions from one (bolt 6). Encryption at rest: not in v1, as the plan says.

## Acceptance criteria

- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.
- The release APK has no native library from this bolt, and its permissions are unchanged.
- On the emulator, once a change is saved it survives the process being killed, as do a finish and a discard (the emulator checks above).

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The dependencies, the plugin and `verifyMigrations` in the build, checksums, and the schema it needs to build | high (build scripts) |
| 2 | Opening the database safely, the `notes` format, and `SessionStore` | medium |
| 3 | `DraftSaver` | medium |
