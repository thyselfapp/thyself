# Bolt 5: history and export

Past sessions can be listed, read and deleted, and one session or several can be shared or copied as Markdown. It builds on bolt 2's renderer, bolt 3's `SessionStore` and bolt 4's flow and design system. Backup is bolt 6.

## Decisions

- **A finished session can't be changed in v1.** So bolt 4's `finish_ask` stays true. It can be deleted, after a question.
- **Only a tap sends words anywhere.** Share and Copy do nothing until tapped.
- **An export is built when it's sent,** from what's stored at that moment, and not kept. So there's no prepared text that could be out of date, or hold a session deleted since.

## In scope

### The pages

- **Start screen:** a **Past sessions** button, shown once there is a finished session, readable or not. While an unfinished session is held, a quiet button, `draft_export`, opens it for sharing. It's shown only when the session isn't empty and nothing is under way.
- **The list,** newest first, under month headings ("December 2026"). A row has the date, the time, and Full session or Short session: nothing the user wrote. One whose offset or mode can't be read has its date, by its start in UTC, and `unreadable_mark`, and no time, because the offset may be what's wrong. At the top, a button to **share several**, if there are any.
- **Reading one,** read only: the date as a heading, the `export_started_*` line, then for each question its stored text and its fragments. A chosen fragment, or any with writing, has its answers, each under **the prompt text stored with it**, and what it comes to. Writing on a fragment that wasn't chosen is marked `left_out`: an export lists the fragment, as bolt 2 has it, but not what was written about it, and nobody could otherwise see that again. The order of the answers comes from one function the renderer uses too (`orderedAnswers`, taken out of `Export.kt`). Buttons: Share, Copy, Delete this session.
- **The unfinished session** is the same page for the session `SessionFlow` holds, with `export_not_finished`, and no Delete, because the start screen has that. It draws `SessionFlow.state`'s session, not a copy. The start screen is only reached once the field is settled, so a word left in it is already in the session. Sharing doesn't wait for the save: what's sent is what's on screen. If `SessionFlow` stops holding that session, the page closes.
- **Sharing several:** a choice of the last 7 days, the last 30 days, everything, or between two dates. From and To each open the list's dates to pick from, so no calendar is needed. They start at the oldest and the newest. A From after To moves To with it, and the other way round. Below: how many sessions that is, counted from the list, then Share and Copy. With none, the two buttons are disabled.

### Which days

A session belongs to its own date, from its start and stored offset, as in bolt 2. `today` is the phone's date now, from `TimeZoneContext.System.currentTimeZone()` as in `AppProcess`. The last 7 days are `today - 6` to `today`, today included, and the last 30 are `today - 29` to `today`. A session started in a zone further east can be dated after `today`, so both go on to the newest session dated at most two days after it. One dated later still, by a wrong clock, is only in everything and between two dates. The days are worked out when drawn and again when Share or Copy is tapped. If they've changed, the tap draws the new count and sends nothing.

### Building and sending

One thing is under way at a time (`underway`: reading, deleting or sending), set by compare-and-set as in bolt 4. While it's set, every tap does nothing, so two taps on Share send once, and nothing is deleted while a file is being written. Back cancels reading, also the reading before something is sent. During a delete, or once the text has gone to the sink, it does nothing.

- **One session** is `renderSession` of the one on the page. Several are `renderRange` of `SessionStore.finishedBetween`, on `Dispatchers.Default`.
- **If some can't be read,** nothing is sent yet: a question says how many would be left out (`left_out_ask_*`, with `left_out_yes` and `cancel`). It remembers whether Share or Copy was tapped. Yes reads again and goes on if it's still that number, and otherwise asks again with the new one. If none can be read, `none_readable`.
- **`finishedBetween` changes:** today it reports a session whose offset or mode can't be read whatever the dates. It's to report only those the list dates within them, by their start in UTC, so the count and the question are about the same sessions.
- **The limit is 40,000 UTF-16 code units** (`String.length`). Android's buffer for handing data to another app is about 1 MB for the whole process ([TransactionTooLargeException](https://developer.android.com/reference/android/os/TransactionTooLargeException)), a unit takes two bytes, and the text can be in an intent more than once. How often isn't documented, so this leaves room for four copies in 320 KB. A session is a few thousand units, so one is nearly always text.

The flow checks the limit for Copy, the sink for Share.

**Share** is `ACTION_SEND`, `text/plain`, through `Intent.createChooser`, started by the activity on screen. If that activity isn't resumed by the time the text is ready, nothing is started and `cannot_share` is shown.

- **Up to the limit,** the text is in `EXTRA_TEXT`.
- **Above it,** it's a file: `thyself-2026-12-08.md`, `thyself-2026-12-08-unfinished.md`, or `thyself-2026-12-01-to-2026-12-08.md`. UTF-8, in `cacheDir/exports/`. The intent has its address in `EXTRA_STREAM` and in `ClipData`, with `FLAG_GRANT_READ_URI_PERMISSION`, and no `EXTRA_TEXT`. The address comes from `ExportFileProvider`, a subclass of `androidx.core.content.FileProvider` as its [documentation](https://developer.android.com/reference/androidx/core/content/FileProvider) advises. It isn't exported: an app can read the one file it was given, for as long as the receiving screen is alive.

**Copy** works up to the limit. Above it, nothing is copied and `copy_too_long` says to share instead. The clip is marked with `ClipDescription.EXTRA_IS_SENSITIVE`, so Android 13 and later don't show the words in the copy preview, and Android shows its own confirmation. Before Android 13 the mark does nothing, so the app says `copied_older`. A copy made from Android's own share sheet is Android's, and may not carry the mark. The app doesn't clear the clipboard later.

**The file stays for a while,** because the other app may still be reading it. `ExportFiles` empties the folder each time something is shared or copied, when `AppProcess` is made, and after any session is deleted, the unfinished one included, because the file may hold it. Writing and emptying take turns behind one lock, off the main thread. A file is written under a temporary name and renamed, so no half-written one is ever shared.

- An app that only kept the address, and reads it after one of those moments, finds nothing. That's accepted: the user can share again, and words left lying around are worse.
- If emptying fails after a delete, the session is still deleted, and the next app start empties the folder again.
- If Thyself is never opened again, the file stays until Android or the user clears the cache, or the app is uninstalled. No other app can read it without a grant, and Android doesn't back up the cache.

### Delete

On the reading page, after `draft_delete_ask`, which is true here too. `SessionStore.delete`, then back to the list with `session_deleted`. The list can be empty then, and Back leads to the start screen. Nothing else in the app deletes a finished session.

## State

`HistoryFlow` is a plain class in shared code with no Compose or Android in it, as `SessionFlow` is: one immutable state in a `StateFlow`, changed by compare-and-set. It's given an internal interface over the store's `history()`, `session()`, `finishedBetween()` and `delete()`, the `SessionFlow`, `today`, the `ExportText`, `onDeleted` and a scope.

- **A tap carries the page its button was drawn for,** `HistoryAt`: the kind of page, the session's ID, and the choice of days. If any has changed, it does nothing.
- **Bolt 4's shield against double taps covers these pages too:** it goes up whenever the page, the session, the choice, a question or a message changes, so a second tap can't press what the first one put there.
- **The session being read is the only writing it holds,** and it's dropped when the page is left.
- **`ExportSink`** has `copy(text)` and `suspend share(text, name)`, and answers with an outcome that has no text in it. `MainActivity` makes it and hands it over with the tap, so the flow keeps no activity. `AndroidExportSink` is the only file that touches the clipboard or a share intent.
- **`history()` is followed only while the start screen or a history page is showing,** because it reads every header again on each write, which a session being written does all the time. If it ends with an error it isn't followed again until `try_again`, until a new file has been started, or until the start screen is shown again, also when the app comes back from the background. Nothing on it says that the read failed.
- **`SessionFlow` gets two small additions:** `fileFailed(kind)`, so a `DAMAGED` or `NEWER` found in the history is on the start screen too, with bolt 4's way on; and `onDeleted`, called once a delete has worked.
- **`loadExportText()`** reads `export.xml` and `practice.xml`. Only tests build an `ExportText` today.

**Back,** the button and the gesture: closes a question; otherwise goes from picking a date to sharing several, from reading or sharing several to the list, and from the list or the unfinished session to the start screen.

**Turning the phone** keeps the page and the choice, which live in the process. Nothing is added to saved state, so once Android has closed the app it opens on the start screen.

### Messages

History pages show only their own message, the first that holds. The start screen shows only bolt 4's.

| What's true | Shown | Button |
|---|---|---|
| The file is damaged | `damaged` | None: Back leads to bolt 4's Start a new file |
| The file is newer | `newer` | None |
| The delete failed | `cannot_delete` | `try_again` |
| The list, a session or the sessions to share couldn't be read | `cannot_open` | `try_again`, which reads but never sends |
| This session can't be read | `reading_unreadable` | Delete this session |
| The session is no longer there | `session_gone`, on the list | None |
| The file couldn't be written | `cache_full` if the cause is `ENOSPC`, otherwise `cannot_share` | None |
| The chooser didn't start | `cannot_share` | None |
| The clipboard refused | `cannot_copy` | None |
| Too long to copy | `copy_too_long` | None |
| None of them can be read | `none_readable` | None |
| Copied, before Android 13 | `copied_older` | None |
| A session was deleted | `session_deleted` | None |

The last seven, and `session_gone`, go away with the next tap. With no app to share to, Android's chooser says so itself.

### The words stay in

The user's words go to the screen, and at a tap to the clipboard, the share intent or the file. Nowhere else: not to logs, saved state, an exception or a `toString`. A failure becomes a kind, without the original error.

## Our own words

In `strings.xml`. Used again as they are: `back`, `cancel`, `start_full`, `start_short`, `draft_delete`, `draft_delete_ask`, `cannot_delete`, `cannot_open`, `try_again`, `damaged`, `newer`, and from `export.xml` `export_started_*`, `export_not_finished`, `export_comes_to` and `export_sessions_*`. Dates are written as in exports.

| Key | Text |
|---|---|
| `history_title` | Past sessions |
| `draft_export` | Share or copy it |
| `unreadable_mark` | Can't be read |
| `reading_unreadable` | This session can't be read. You can delete it, but not share it. |
| `left_out` | You didn't choose this one. If you share or copy, it's listed, but what you wrote about it is left out. |
| `share` / `copy` | Share / Copy |
| `session_delete` | Delete this session |
| `session_deleted` | Session deleted. |
| `session_gone` | That session is no longer there. |
| `range_title` | Share several sessions |
| `range_last7` / `range_last30` | Last 7 days / Last 30 days |
| `range_all` / `range_between` | Everything / Between two dates |
| `range_from` / `range_to` | From / To |
| `left_out_ask_one` | Leave one session out? It can't be read. |
| `left_out_ask_many` | Leave %1$d sessions out? They can't be read. |
| `left_out_yes` | Leave out and go on |
| `none_readable` | None of these sessions can be read. |
| `copy_too_long` | This is too long to copy. Share it instead. |
| `copied_older` | Copied. On this version of Android, other apps may be able to see what you copied. |
| `cannot_share` | Sharing didn't start. |
| `cannot_copy` | It couldn't be copied. |
| `cache_full` | Your phone is out of space, so this couldn't be shared. |

## Accessibility

A row is one button of at least 48 dp that reads out what it shows. Month names, page titles, questions and fragments are headings. The choices are a radio group. The count and the messages are announced. Everything scrolls, and nothing is cut off at 200% text. `left_out` is said in words, not only by colour.

## Tests

On the JVM:

- **`HistoryFlow`,** with a storage that can be held or fail: each page and its Back; every row of the messages table, in order; a late tap after the page, the session or the choice has changed; each of those changes raising the shield; two taps on Share send once; taps during a send do nothing; Back cancels reading but not a delete or a send; the number left out changing between the question and the yes; a delete asks first; the unfinished session finished or deleted under its page; the list ending with an error isn't followed again by itself, but is when the start screen is shown again.
- **What's sent:** one session is exactly `renderSession`, several exactly `renderRange`. Nothing reaches the sink except after a tap on Share or Copy, or a yes to leaving some out. Midnight between drawing and tapping sends nothing.
- **`finishedBetween`:** an unreadable session outside the dates isn't reported, and one inside is.
- **The days:** the first and last of 7 and 30, one and two days ahead, three days ahead, and the same result in two other time zones.
- **The limit:** 40,000 and 40,001 units, with emoji.
- **`ExportFiles`:** exact bytes, only its own folder emptied, writing and emptying at once, a full disk, and emptied after each kind of delete that worked.
- **The words stay in:** a marker word in every field is in no `toString`, exception or message. `NoSavedStateTest` gets new bans, and loses none: `EXTRA_TEXT`, `EXTRA_STREAM`, `ClipboardManager`, `setPrimaryClip` and Compose's own clipboard (`LocalClipboard`, `LocalClipboardManager`, `ClipEntry`) anywhere but `AndroidExportSink.kt`, and `FileProvider` anywhere but there and `ExportFileProvider.kt`. `ScreenStringsTest` gets every key above.

On an emulator (API 36), with invented sessions, recorded in the PR: every page in light, dark and 200% text, turned, and after the app was killed; text shared and copied, with the app's own clip seen to be marked sensitive, and whether one from Android's share sheet is, recorded either way; a file read by a throwaway receiver, with the grant and without it, and by a real app if the image has one that takes files; the file gone after a short share, a copy, a restart and a delete; no app to share to.

Not tested: anything on Android 12 or older, so `copied_older` rests on the documentation.

## Protected changes this spec covers

- **Manifest, one element:** `<provider android:name=".ExportFileProvider" android:authorities="${applicationId}.exports" android:exported="false" android:grantUriPermissions="true">`, with `<meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/export_paths" />`.
- **`androidApp/src/main/res/xml/export_paths.xml`:** one element, `<cache-path name="exports" path="exports/" />`.
- **The user's words outside the database:** the export text, after a tap, in the clipboard, in a share intent, or in one file in `cacheDir/exports/`, as above.
- **No permission, no `<queries>`, no dependency,** and nothing in a build script. `FileProvider` is in `androidx.core`, which `activity-compose` already brings in. If it ever stops, the build fails.

## Out of scope

Changing a finished session, search, statistics, a calendar, clearing the clipboard later. Backup (bolt 6). App lock and hiding the app from recents (bolt 7).

## Acceptance criteria

- A session can be found, read, shared, copied and deleted on the emulator, and so can several be shared.
- Nothing is sent without a tap, and the APK's permissions are unchanged.
- Every sentence on screen is in this table or an earlier bolt's.
- `./gradlew check assembleDebug assembleRelease` passes, and the Kotlin compiles for iOS.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | `loadExportText()`, `orderedAnswers`, the days, the limit, the file names and the change to `finishedBetween` | medium |
| 2 | `HistoryFlow`: the list, reading, deleting, and the two additions to `SessionFlow` | medium |
| 3 | `HistoryFlow`: choosing days, building and sending through `ExportSink` | medium |
| 4 | `ExportFiles`, `ExportFileProvider`, `AndroidExportSink`, the manifest element, the paths file and the source test's new rules | medium, as this spec names the changes |
| 5 | The list and the reading page | medium |
| 6 | Sharing several, the unfinished session, and both start screen buttons | medium |
