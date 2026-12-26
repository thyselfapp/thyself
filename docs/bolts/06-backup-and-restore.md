# Bolt 6: backup and restore

Every session can be saved to one encrypted file, in a place the user picks, and added back from it, on this phone or another. It builds on bolt 3's `SessionStore` and bolt 5's pages.

## Decisions

- **A restore only adds.** A session whose ID is already on the phone is left as it is, whatever the file has. Nothing is ever overwritten or deleted. If the backup's copy isn't the same, the app says so, so that nobody throws away a file that has more in it.
- **The unfinished session is in the backup too.** A phone can break in the middle of one. It's added back only if the phone has no unfinished session, readable or not, because there can be one at a time. Otherwise the app says so, and it stays in the file.
- **A passphrase that's hard to guess, typed twice.** [nbvcxz](https://github.com/GoSimpleLLC/nbvcxz) estimates how many guesses it would take, on the phone, from lists of common passwords, words and names, and from patterns such as dates and keyboard rows. The app wants at least 10^14, and suggests four or more random words. There's no rule about length or kinds of characters. It's an estimate: a line from a song can pass and still be a poor choice. There's no way back without it, and the app says so before anything is written.
- **An earlier backup is never written over.** If the user picks a file that has something in it, nothing is written, and the app asks for another name. The app never deletes a file either, so an empty or half-written one can stay behind when saving fails. That's accepted: it opens nowhere, and deleting the wrong file would be worse.
- **The key comes from PBKDF2.** Something that needs a lot of memory too, such as Argon2id, would be harder to guess against, but Android has none and the app takes no dependency for it. So the passphrase itself matters more, hence the check.
- **The format has its own types,** apart from the database's. A change to one doesn't change the other, and version 1 stays readable for good.

## In scope

### The pages

- **Start screen:** a quiet **Backup** button, last of the buttons, while nothing is under way, the database can be used and it's known whether there's an unfinished session. Unlike Past sessions, it's shown with no sessions too, because that's when someone restores. Bolt 7 may move it to the settings.
- **Backup:** what it is in two sentences (`backup_about`), then **Save a backup**, disabled if there's no session with something in it, and **Restore from a backup**.
- **Saving:** `backup_lost`, `backup_words`, two fields for the passphrase, a button to show or hide both, and **Choose where to save it**, enabled when the two are equal and hard enough to guess. What's still wrong is said under the fields.
- **Restoring:** Android's picker first, then one passphrase field and **Open it**. Then how many sessions the file has and how many of them would be added, and **Add them**, if there are any. Nothing is added before that tap.

### Saving

1. The sessions are read, then encrypted, off the main thread, and decrypted once with the same key to see that they come back the same. If some can't be read, `left_out_ask_*` asks first, as for sharing. An unfinished one that can't be read counts too. If none can, `none_readable`, and nothing is written. The passphrase isn't kept while the question is open: yes takes it from the fields again, and turning the phone, which empties them, closes the question. `BackupFlow` itself refuses a passphrase that's too easy to guess or two that differ, whatever the button does.
2. The passphrase is dropped, and only then does Android's picker open (`ACTION_CREATE_DOCUMENT`, `application/json`, `thyself-backup-2026-12-08.json`). While another app is in front, Thyself holds only the encrypted bytes.
3. The file picked is opened first. If it has a single byte in it, it's left alone and `backup_not_empty` is shown. Only a file that was opened and read as empty is written to: if it can't be read, it's `backup_failed`.
4. The bytes are written (mode `wt`), read back and compared. Only when they're equal does the app say it's saved. Otherwise it says that saving failed.

Leaving the picker writes nothing. If Android closed the app behind the picker, the bytes are gone, and the app opens on the Backup page with `backup_failed`. If that happened behind the picker for restoring, nothing is lost: the app reads the file picked and opens on the page for its passphrase. If it was closed while writing, nothing can tell the user, but half a file opens nowhere, and `backup_saved` was never shown.

`backup_working` is shown while encrypting or decrypting, on the page where the passphrase was typed.

**The pickers are registered in `MainActivity.onCreate`,** and what they answer goes to `BackupFlow`, which lives as long as the process and holds the bytes. So turning the phone behind a picker loses nothing, for saving or restoring.

The unfinished session is the one `SessionFlow` holds, as in bolt 5, unless it's empty.

**The limit is 16 MB for the whole file** (16,777,216 bytes), for saving and for restoring, so nothing is saved that couldn't be restored. A session is a few thousand characters, so that's some 3,000 of them. It's checked before the picker opens, and above it `backup_too_big` is shown. PR 1 measures on the emulator that a file of that size can be both saved and opened in a heap of 128 MB, so that a small phone can open what a large one saved. If it can't, the limit goes down in this spec first. PR 4 measures it again with the check's word lists loaded, which stay in memory.

### Restoring

1. The file is read, up to the limit. A larger one is refused with `restore_too_big`, because a later version may have a higher limit, and one that isn't a Thyself backup with `restore_not_backup`, both before a passphrase is asked for.
2. It's decrypted, off the main thread. AES-GCM gives nothing back until the whole file has been checked, so nothing from a damaged or changed file is used. A wrong passphrase and a damaged file look the same, and the message says both.
3. Each session is put in exactly one group, in this order:
   - **bad:** a field missing or of the wrong type, a field this version doesn't know, a `mode` or `question` it doesn't know, an impossible date or offset, or one that breaks `Session`'s own rules. Also a second one with an ID that's already been in the file, and a second unfinished one. The others go on. A prompt's ID it doesn't know is fine, as in the database.
   - **here:** its ID is on the phone, and the session there is equal.
   - **different:** its ID is on the phone, and the session there isn't equal or can't be read.
   - **staying:** it's unfinished, and the phone has an unfinished one: in the database, readable or not, or held by `SessionFlow` and not saved yet.
   - **new:** the rest.
4. The page shows `restore_has_*` with all of them; `restore_new_*` with the new ones, or `restore_new_none` only if every one is here; `restore_different_*`, `restore_bad_*` and `restore_draft_stays` if there are any. **Add them** is there only if something is new.
5. **Add them** calls `SessionStore.add`, one transaction that checks the IDs and the unfinished one again: all that are still new are added, or none is. The message has the number really added. If that's 0, because they were added meanwhile, the page's numbers are worked out again and nothing else is said.
6. If an unfinished session was added, `SessionFlow.draftAdded()` is called. It's new: with nothing held, it reads the draft as at the start of the app, and until it has, that's under way and nothing can be started. If reading fails, it's `readFailed`, as at the start. This adds a third moment to bolt 4's rule for when the draft is read.

What was read from the file is dropped when the page is left and once it's been added.

### The file

UTF-8 JSON, one object, in this order. `version` and `iterations` are JSON numbers, written as digits only. The rest are strings. A reader accepts nothing else for them, so not `"1"` or `6e5`. Base64 is the standard alphabet with `=` at the end and no line breaks.

| Field | Value |
|---|---|
| `format` | `thyself-backup` |
| `version` | `1` |
| `kdf` | `PBKDF2-HMAC-SHA256` |
| `iterations` | `600000` |
| `salt` | 16 random bytes, Base64 |
| `cipher` | `AES-256-GCM` |
| `nonce` | 12 random bytes, Base64 |
| `data` | the encrypted sessions and GCM's 16-byte tag, Base64 |

- **Key:** 32 bytes from [`PBKDF2withHmacSHA256`](https://developer.android.com/reference/javax/crypto/SecretKeyFactory), which Android has from API 26, this app's lowest. 600,000 rounds is what [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) recommends for it.
- **Passphrase:** put in Unicode's NFC, encoded as UTF-8, and given to PBKDF2 as the lowercase hexadecimal digits of those bytes. Android doesn't document how it turns other characters into bytes, and this way there's nothing to turn. NFC, because one keyboard can type `é` as one character and another as two. Spaces count.
- **Salt and nonce** are new for every file, from `SecureRandom`. So each file has its own key, and a nonce is never used twice with one.
- **Checked along with the data** (GCM's additional data): the UTF-8 bytes of the first seven values, the strings as they are once the JSON has been read and the numbers in plain digits, each followed by one line feed (`0x0A`), the last one too: `thyself-backup\n1\nPBKDF2-HMAC-SHA256\n600000\n<salt>\nAES-256-GCM\n<nonce>\n`. So none of them can be changed unnoticed.

Reading goes in this order, and the first that fails decides:

1. It's a JSON object, `format` is `thyself-backup` and `version` is a whole number of at least 1. If not, `restore_not_backup`.
2. `version` is 1. If it's higher, `backup_newer`, whatever else is in the file.
3. Every other field is there, `kdf` and `cipher` are the words above, `iterations` is from 600,000 to 5,000,000, and the salt and nonce have their length. If not, `restore_not_backup`. Fewer rounds isn't from this app, and more could keep the phone busy for minutes. An unknown field is ignored. If a field is there twice, the last one counts, and since it's checked with the data, a changed one opens nothing.
4. It decrypts. If not, `restore_wrong`.
5. What comes out is an object with a list `sessions`. If not, `restore_wrong` too: only a damaged app could have written it.

Inside `data`, UTF-8 JSON: `{"sessions": [...]}`, oldest first. Each has `id`, `startedAtMillis`, `offsetSeconds`, `mode` (`full` or `short`), `finishedAtMillis` (`null` if unfinished) and `questions`. A question has `question` (`anxious`, `upset`, `excited`), `text` and `fragments`; a fragment `id`, `text`, `chosen`, `answers` and `comesTo`; an answer `prompt`, `promptText` and `text`. Half an emoji is written as a `\u` escape, as in the database, because UTF-8 can't hold it.

What the file shows without the passphrase: that it's a Thyself backup, its date by its name, and roughly how much has been written.

### State

`BackupFlow` is a plain class in shared code like `HistoryFlow`: one immutable state, changed by compare-and-set, one thing under way at a time, and taps that carry the page they were drawn for. It's given an interface over the store, the `SessionFlow`, a `BackupCipher`, a `PassphraseCheck`, and with a tap the activity's `BackupFiles`. The Android halves are `AndroidBackupCipher` and `AndroidBackupFiles`.

- **Back** closes a question, then goes back a page, and cancels reading, encrypting and decrypting. While the file is being written or sessions are being added, it does nothing.
- **The passphrase** is in the page's fields and in the call that uses it, and nowhere else: not in the state, saved state, a log, an exception or a `toString`. The fields are emptied when the page is left or the passphrase has been used, except after `restore_wrong`. The app can't wipe it from memory, because Compose's text can't be wiped.
- **How hard it is to guess** is asked of `PassphraseCheck`, an interface in shared code, whose Android half, `AndroidPassphraseCheck`, is the only place that uses nbvcxz. It's given the passphrase after NFC, only the first 100 characters because the time it takes grows fast with length, and says whether the estimate is at least 10^14. It runs off the main thread once typing pauses, and an answer for text that has changed since is dropped. Until there's an answer, `passphrase_checking` is shown and the button stays disabled. If the check fails, `passphrase_unchecked` is shown with `try_again`: anything thrown counts, an `Error` too, because that's what a missing word list gives, and what it says is dropped. nbvcxz stops looking for a better guess after half a second, so its limit is set to 5 seconds, for a slow phone to answer as a fast one does. On a phone set to Turkish or Azeri, a word with a capital I can count as harder to guess than it is. That's accepted. Only yes or no comes back: nbvcxz's own result, which holds the passphrase, isn't kept, and its advice isn't shown.
- **The two fields** are compared after NFC, which is `BackupCipher`'s to do because shared code has nothing for it. **Open it** takes any passphrase, without the check, so that a later version with another check still opens every backup.
- **Its keyboard** is Android's for passwords, so it isn't learned from. Pasting works. The fields' menu has only Paste and Select all, shown or hidden, so not Copy, Cut, Share or another app's action, and text can't be dragged out. Autofill stays off, as everywhere in the app.
- **The shield** goes up when the page, a question or a message changes, as in bolt 5.
- **Turning the phone** keeps the page, and empties the fields.

### Messages

Only the first that holds is shown.

| What's true | Shown | Button |
|---|---|---|
| The database is damaged or newer | `damaged` or `newer` | None: Back leads to bolt 4's way on |
| The sessions couldn't be read | `cannot_open` | `try_again` |
| None of the sessions can be read | `none_readable` | None |
| It would be over the limit | `backup_too_big` | None |
| The file picked has something in it | `backup_not_empty` | None: the passphrase is typed again |
| Encrypting failed, the picker didn't open, or the file couldn't be written, or read back the same | `backup_failed` | None |
| Saved | `backup_saved` | None |
| The picker for restoring didn't open | `restore_no_picker` | None |
| The chosen file can't be read, or there isn't enough memory | `restore_unreadable` | None |
| It isn't a backup | `restore_not_backup` | None |
| It's over the limit | `restore_too_big` | None |
| It's from a newer version | `backup_newer` | None |
| It can't be decrypted, or has no sessions list in it | `restore_wrong` | None: the file and what was typed stay, to try again |
| Adding failed | `restore_failed`, or `restore_full` if the phone is out of space | `try_again` |
| Added | `restore_added_*`, with `restore_different_*` and `restore_draft_stays` where they hold | None |

## Our own words

In `strings.xml`. Used again as they are: `back`, `cancel`, `try_again`, `cannot_open`, `damaged`, `newer`, `left_out_ask_*`, `left_out_yes` and `none_readable`.

| Key | Text |
|---|---|
| `backup_title` | Backup |
| `backup_about` | A backup is one file with all your sessions, locked with a passphrase. Keep it somewhere other than this phone. |
| `backup_save` | Save a backup |
| `restore_start` | Restore from a backup |
| `backup_lost` | Without the passphrase, nobody can open the backup, and that includes you. Thyself doesn't keep it, so write it down somewhere safe. |
| `backup_words` | Four or more random words with spaces between them work well. Avoid names, dates and well-known phrases. |
| `passphrase` / `passphrase_again` | Passphrase / The same passphrase again |
| `passphrase_show` / `passphrase_hide` | Show it / Hide it |
| `passphrase_easy` | That's too easy to guess. Try adding another word or two. |
| `passphrase_checking` | Checking how hard it is to guess. |
| `passphrase_unchecked` | The passphrase couldn't be checked, so the backup can't be saved yet. |
| `passphrase_differs` | The two aren't the same yet. |
| `backup_choose` | Choose where to save it |
| `backup_working` | This takes a few seconds. |
| `backup_saved` | Backup saved. |
| `backup_failed` | The backup wasn't saved. Try again, under a new name. |
| `backup_too_big` | You've written more than one backup can hold, so it wasn't saved. You can still share your sessions from Past sessions. |
| `backup_not_empty` | That file already has something in it, so it was left as it is. Save the backup under a new name. |
| `restore_open` | Open it |
| `restore_no_picker` | Choosing a file didn't start. |
| `restore_unreadable` | That file couldn't be read. |
| `restore_too_big` | That file is too big for this version of Thyself. If it's a backup, update the app to open it. |
| `restore_not_backup` | That file isn't a Thyself backup, or part of it is missing. |
| `backup_newer` | That backup was made by a newer version of Thyself. Update the app to open it. |
| `restore_wrong` | That didn't open it. Either the passphrase is different, or the file is damaged. |
| `restore_has_one` / `restore_has_many` | 1 session in the backup. / %1$d sessions in the backup. |
| `restore_new_none` / `restore_new_one` / `restore_new_many` | They're all on this phone already. / 1 of them isn't on this phone yet. / %1$d of them aren't on this phone yet. |
| `restore_different_one` / `restore_different_many` | 1 isn't the same as the one on this phone, which stays as it is. Keep the backup if you may want its version. / %1$d aren't the same as the ones on this phone, which stay as they are. Keep the backup if you may want its versions. |
| `restore_bad_one` / `restore_bad_many` | 1 can't be read, and won't be added. / %1$d can't be read, and won't be added. |
| `restore_draft_stays` | The unfinished session in the backup can't be added while you have one here. It stays in the backup. |
| `restore_add` | Add them |
| `restore_added_one` / `restore_added_many` | 1 session added. / %1$d sessions added. |
| `restore_failed` | The sessions couldn't be added. Nothing on this phone has changed. |
| `restore_full` | Your phone is out of space, so no sessions were added. |

## Accessibility

Page titles are headings. The fields have their labels, and what's wrong with a passphrase is announced, but not at every key. A screen reader says characters of a hidden passphrase only as Android's own setting has it. The numbers and messages are announced. Everything scrolls at 200% text.

## Tests

On the JVM:

- **Round trip:** sessions with every field, emoji, half an emoji, line breaks, prompts this version doesn't know, no sessions, and 3,000 of them, come back equal.
- **Version 1 for good:** a backup of invented sessions is kept with the tests and has to open in every later version. That file is also opened once by another implementation of the same algorithms, recorded in the PR, so the description above is true.
- **PBKDF2 and AES-GCM** against published test vectors.
- **The passphrase:** both forms of `é` open the same file; a changed letter, space or capital doesn't.
- **The check:** `password1234`, `iloveyou2026!`, `correct horse battery staple`, a keyboard row, one character 40 times and three random words are refused; four random words from a fixed list, with spaces, pass. 1,000 characters are answered in time. An answer that comes after the text has changed changes nothing. A check that throws an `Error` gives its message, and trying again works.
- **A changed file:** one bit of each field, a cut file, an empty one, fields missing or doubled, `iterations` outside the limits, a higher version with other fields. Each step of the reading order. Each gives a message, and nothing else.
- **`add`:** IDs that are there already, twice in the file, an unfinished one with and without one here, one held by `SessionFlow` and not saved, a full disk in the middle, and a row that was there stays exactly as it was.
- **The groups:** unfinished here and finished in the backup, and the other way round; unreadable here; each one alone and all together, with the lines shown for them.
- **`draftAdded()`:** the added session can be continued, and nothing can be started before it's been read.
- **`BackupFlow`:** each page and Back; every row of the messages table; late and double taps; the picker left; the activity gone or made again behind it; the phone turned at the question; sessions added between the numbers and the tap.
- **The words stay in:** a marker word and a marker passphrase are in no `toString`, exception or message, and in no readable part of the file. `NoSavedStateTest` gets new bans: `ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT` and their `ActivityResultContracts`, `openOutputStream`, `openInputStream` and `openFileDescriptor` anywhere but `AndroidBackupFiles.kt`, `javax.crypto` anywhere but `AndroidBackupCipher.kt`, and `me.gosimple` anywhere but `AndroidPassphraseCheck.kt`.

On an emulator (API 36), recorded in the PR: save, clear the app's data, restore, and compare the sessions; the test file opened by Android's own cryptography; how long the key and the check take; the check in the release build, because its word lists are files inside the library; the picker left; the phone turned behind each picker; the app closed behind the picker; a full disk; an earlier backup picked again, unchanged afterwards; a file at the limit saved and opened in a 128 MB heap; every page in light, dark, 200% text and turned.

Not tested: cloud storage apps behind the picker, and Android 15 or older.

## Protected changes this spec covers

- **The backup format,** as above.
- **The user's words outside the database:** encrypted as above, in the one file the user picks. Never unencrypted, also not in a temporary file.
- **Android's pickers:** `ACTION_CREATE_DOCUMENT` with `application/json`, and `ACTION_OPEN_DOCUMENT` with `*/*`, because apps name the type of such a file differently. The app writes only to a file that was empty when it was picked, only reads one picked for restoring, and deletes none.
- **Writing to the database:** `SessionStore.add`, which only inserts. No change to the schema, a migration or a `.sq` file.
- **One dependency:** `me.gosimple:nbvcxz`, version 1.5.1, in `shared`'s Android code. MIT licence, no dependencies of its own, no network, about 0.75 MB, most of it word lists. A line in a build script is a protected path, so its PR is high all the same, and the maintainer approves it.
- **No permission and no manifest change.** The picker needs [no permission](https://developer.android.com/training/data-storage/shared/documents-files).

## Out of scope

Automatic or scheduled backups, more than one file at a time, choosing which sessions, changing a backup's passphrase, restoring from Markdown, any cloud service of its own. Settings (bolt 7).

## Acceptance criteria

- Sessions saved on one install are equal after a restore on an empty one, and a second restore adds nothing.
- Nothing on the phone changes in a restore that fails or is left.
- The APK's permissions are unchanged.
- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | The format, `AndroidBackupCipher` (in `shared`'s Android code, where the tests are), the limit, and the version 1 test file | medium, as this spec names the changes |
| 2 | nbvcxz: the build script's line, the version and its checksums, nothing else | high |
| 3 | `SessionStore`: reading everything, and `add` | medium, as this spec names the changes |
| 4 | `BackupFlow`, `AndroidPassphraseCheck`, and `SessionFlow.draftAdded()` | medium |
| 5 | `AndroidBackupFiles` and the source test's new rules | medium, as this spec names the changes |
| 6 | The pages and the start screen's button | medium |
