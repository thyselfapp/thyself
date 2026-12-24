# Bolt 4: the session flow

The screens for starting, writing, leaving, picking up again and finishing a session, on top of bolt 2's rules and bolt 3's storage. After this bolt a whole session can be done on a phone. Reading it back comes in bolt 5.

## In scope

### The design system

**Compose's foundation layer and a few components of our own, with no new dependency.** The app needs text, text fields, buttons, chips, a progress bar and a question box, and foundation has the parts for all of them. Material 3 would bring a second library to keep in step with Compose, and it has no stable version made for Compose 1.12.

In `io.github.thyselfapp.ui`:

- A theme with one light and one dark set of colours, following the phone's setting. The colours used together are listed in one place as pairs: text has a contrast of at least 4.5:1, and the edges of fields and chips 3:1. A test works the ratios out from that list.
- The system font, in `sp`. Every screen scrolls, and nothing is cut off with the phone's font size at 200%.
- Anything that can be tapped is at least 48 dp high and wide and has a role, and a spoken label where its text isn't enough. Nothing is shown by colour alone: a chosen chip has a tick.
- Content is padded with `safeDrawing` and `imePadding`, and the field being typed in stays in view. `MainActivity` calls `enableEdgeToEdge()`, so every Android version lays out alike, with bar icons that suit the theme. The column is at most 640 dp wide, centred.
- **Questions** ("Delete this session?") are drawn over the screen in the app's own window, not in a separate one. Back or a tap outside means no. While one is open, what's behind is held (see One thing at a time), the keyboard is closed, and its semantics are cleared, so a screen reader can't reach it.

### The steps

A session is a row of steps, one on screen at a time, with **Back** and **Next**.

- **Full:** for each question in turn, a listing step and then an unpacking step.
- **Short:** a listing step for each question, then one unpacking step for all three.
- Back and Next work whatever has been filled in. An unpacking step with no fragments to choose from is passed over in both directions.
- The last step has **Finish** in place of Next. If there's nothing to unpack there, the last step is the last listing one, and Next turns into Finish or back as fragments come and go.
- Back on the first step goes to the start screen.
- The bar shows which of the three questions this is, or the last part of a short session, so it doesn't change as steps are passed over.

**The step isn't stored.** While the app is alive it stays where it was. When a draft is picked up after that, it opens at the latest step, in the order above, with something in it: a listing step has something if its question has a fragment, an unpacking step if one of its fragments is chosen or has writing. With nothing anywhere, it's the first.

### The listing step

- The question, the help line (`fragments_help`; for upset, `fragments_help_upset` until there's a fragment), all the hints at once on one quiet line (spec 2's "one by one" means that each hint is its own item), a one-line field labelled `fragment_field`, and the fragments as chips in the order they were added.
- The keyboard's action key and an **Add** button both add what's typed and clear the field. A blank field does nothing. In full mode the keyboard stays open for the next one. In short mode the field goes once the question has its fragment, and the keyboard closes.
- **Tapping a chip edits it in the same field,** with **Save**, **Remove** and **Cancel** in place of Add, also in short mode. Cancel leaves the fragment as it was. Removing one that has writing asks first.
- **Nothing typed is dropped.** The field is settled on Next, Back, Finish, Start a new file, tapping a chip, leaving for the start screen, and when the app goes to the background. Settling means one thing: while a fragment is being edited, the text is saved to that fragment; otherwise it's added as a new one; a blank does neither. It comes before anything else the tap does, so a session with one word still in the field isn't empty, and a question is asked only once the field is settled. Remove is the exception: its question leaves the edit in the field, in case the answer is no. Text the keyboard is still composing counts. Turning the phone doesn't count as going to the background, and leaves the field as it is.

### The unpacking step

- The help line (`unpack_help` or `unpack_help_short`) and the fragments as chips, which are now chosen and un-chosen by tapping. In short mode they're grouped by question.
- Full mode: when two are chosen, the others are disabled and `two_chosen` says why. Short mode: choosing another moves the choice, and the chips are read out as one choice out of several.
- An unchosen fragment that has writing is marked with `fragment_has_writing`.
- Below, for each chosen fragment: its text as a heading, a field under each prompt the mode shows, in bolt 2's order and with the anxious headings in full mode, then the field for what it comes to.
- A prompt that already has an answer is shown with the text stored beside it, not today's.
- Every change to a field goes through bolt 2's functions and then `DraftSaver.change`. `SessionFlow` keeps each field's text as typed while the session is open, because bolt 2 removes a blank answer: a space or a new line at the start must not vanish under the cursor.

### Start, resume, finish, discard

- **`SessionFlow` holds at most one session, and that one counts, not the file.** Going back to the start screen keeps holding it, with its `DraftSaver`, saved or not. Only with nothing held is `draft()` read: as the app starts, and after a file couldn't be opened. So the screen never shows an older version, and a session that couldn't be saved can't be replaced by a new one.
- **The start screen** waits until that's known before it offers anything. With nothing held: a full and a short session, with how long each takes. With a session held, only to continue it, with the day it was started, or to delete it, which asks first and calls `DraftSaver.discard`. Starting another means finishing or deleting that one, because there's only ever one.
- **An empty session is never kept.** Leaving one for the start screen deletes it without asking, and so does finding one when it's read from the file. It's let go of only once it's deleted. If that fails, there's no message of its own: it's still held, so Continue and Delete it (here without asking) are offered, and it's tried again the next time the app starts. So a tap on the wrong mode costs nothing.
- **How it works:** the three `how_it_works` lines are under the choice of mode, each time. They're short and in nobody's way, so there's nothing to skip or remember (the plan had them once and skippable, and is changed to match). Bolt 7 puts them on the about screen too.
- **Finish** asks first, because a finished session can't be changed. (If bolt 5 allows editing, it changes this text.) It goes back to the start screen only once `DraftSaver.finish` has worked, with `finished`. An empty session is deleted instead, without asking and without that message.
- **One thing at a time.** While a question is open, or a start, finish, delete or new file is under way, the fields are read only, though their text can still be selected and copied, the buttons and Back do nothing, and going to the background settles nothing. So no writing can arrive too late to be saved. A tap carries the action, the step, the session and the fragment being changed that its button was drawn for, and does nothing if any of them has changed, so a second quick tap never reaches the next one.
- **The system's back gesture** does what Back does on a step, and closes a question or an edit first if one is open. On the start screen the app doesn't handle it. The handler is `androidx.activity.compose.BackHandler`, which `androidApp` already has, passed into `App`.

### When something goes wrong

Nothing a user wrote is let go of because of an error. **One message is shown at a time, worked out from what's true at that moment** and not remembered, so it can't be out of date. The first row that holds is shown, wherever the user is, and announced to a screen reader when it appears.

| What's true | Shown | Try again does |
|---|---|---|
| The file is `DAMAGED`, with a session held that isn't empty | `damaged_open` | **Start a new file** instead, which asks `damaged_ask_open` |
| The file is `DAMAGED`, otherwise | `damaged` | **Start a new file** instead, which asks `damaged_ask` |
| The file is `NEWER` | `newer` | Nothing to tap |
| The session isn't in the file, and isn't empty | `not_saved`, or `not_saved_full` after `FULL` | Puts it back |
| The last finish failed, and nothing was changed or left since | `cannot_finish` | Finishes |
| The last delete failed, and nothing else was done since | `cannot_delete` | Deletes |
| The last save failed, none has worked since, and the session isn't empty | `not_saved`, or `not_saved_full` after `FULL` | `DraftSaver.retry` |
| The last start failed, and nothing else was done since | `cannot_start` | Starts |
| The draft in the file is `Unreadable` | `draft_unreadable` | **Delete it** instead, which asks first |
| The file couldn't be opened | `cannot_open` | Opens |
| The last thing done was finishing a session | `finished` | Nothing to tap |

`DraftSaver` says `Failed` after a finish or a delete that failed too. So `SessionFlow` calls `retry()` at once, before it says anything, and shows no save message while anything is under way. From then on the status is about saving only, and `not_saved` never shows for writing that is saved.

**Putting a session back** is one action, for every way a session can be held and not be in the file: a save or a finish that failed with `GONE`, and a new file. It calls `SessionStore.start` with the session as it is on screen, still unfinished, and makes a new `DraftSaver`. The old one must no longer be `Saving`, and once the session is back it's never called again, so it can't write an older version later. The user goes on where they were, and finishes again if that's what failed.

**A new file,** in this order:

1. Everything is held, as above, until the old `DraftSaver` is no longer `Saving`.
2. `SessionStore.setAside()`. If it fails, nothing has changed: the message is still there and it can be chosen again.
3. The session, unless it's empty, is put back. If that fails, only this is tried again, because the new file is already there.

If the phone kills the app between 2 and 3, what was only on screen is lost. Nothing can prevent that, and it takes a moment.

### Where the state lives

- `SessionFlow`, a plain class in shared code with no Compose in it, holds the session, the step, the text of every field (the listing field and the fragment being edited included), any question being asked, what failed, and the `DraftSaver`, and has every rule above. Its state is one immutable value in a `StateFlow`, changed one step at a time, because taps and results come from different threads. The screens only draw it and call it, so the rules are tested without a screen.
- It's given: the store, behind a small internal interface that tests can hold or make fail; a function for the time and one for the UTC offset at that time, both called when a session starts, so travelling or a clock change while the app is alive can't give a wrong date; and the question and prompt texts as plain values, which the screens load from resources.
- One `SessionStore`, one `SessionFlow` and one scope (`SupervisorJob` with a background dispatcher) live as long as the process, in an object in `androidApp` made on first use. Turning the phone, or closing the activity, loses nothing and cancels nothing.
- `MainActivity.onStop` tells `SessionFlow` that the app goes to the background, unless `isChangingConfigurations`.

### The user's words stay in the app

- **Not in saved instance state,** which Android keeps outside the app: no screen uses `rememberSaveable`, `rememberTextFieldState`, a `Saver`, `SavedStateHandle` or `onSaveInstanceState`. After the process is killed, everything comes from the database.
- **Not to autofill or Android's content capture.** `MainActivity.onCreate` sets `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS` on the window's decor view and, from Android 11, `IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS`. That isn't enough for content capture, because Compose hands its text to the service itself, whatever the window says. So from Android 10 on it also calls `ContentCaptureManager.setContentCaptureEnabled(false)`, with its deprecation warning suppressed on that line: it's deprecated only from API 37. The fields' text menu has no Autofill item: asked for from there, Android would give a service the field in spite of the window's setting. Bolt 7's `FLAG_SECURE` comes on top.
- Not in logs, as everywhere.
- The clipboard, and whatever else Android offers for selected text, gets only what the user selects and sends there themself, as in any app. The app never writes to it in this bolt. REVIEW.md's rule on the sensitive flag is about what the app copies, which starts in bolt 5.
- What the keyboard may learn, and screenshots, are bolt 7's.

### Our own words

In `composeResources/values/strings.xml`, all ours:

| Key | Text |
|---|---|
| `start_full` / `start_full_time` | Full session / 20 to 30 minutes |
| `start_short` / `start_short_time` | Short session / About 5 minutes |
| `draft_continue` / `draft_started` | Continue your session / Started on %1$s |
| `draft_delete` / `draft_delete_ask` | Delete it / Delete this session? What you wrote in it will be gone. |
| `back` / `next` / `add` / `save` / `finish` / `cancel` | Back / Next / Add / Save / Finish / Cancel |
| `part_of` / `part_last` | Question %1$d of 3 / Last part |
| `finish_ask` | Finish this session? You won't be able to change it afterwards. |
| `finished` | Session saved. |
| `fragment_edit` / `fragment_remove` | Change "%1$s" / Remove |
| `fragment_remove_ask` | Remove this? What you wrote about it will be gone too. |
| `fragment_has_writing` | You wrote about this |
| `fragment_field` | A word or two |
| `two_chosen` | That's two. To choose another, put one back. |
| `not_saved_full` | Your phone is out of space, so your latest changes aren't saved yet. They're still here. |
| `not_saved` | Your latest changes aren't saved yet. They're still here. |
| `cannot_start` | The session couldn't be started. |
| `cannot_finish` | The session couldn't be finished. What you wrote is still here. |
| `cannot_delete` | The session couldn't be deleted. |
| `cannot_open` | Your sessions couldn't be opened. |
| `try_again` | Try again |
| `draft_unreadable` | Your unfinished session can't be read. You can delete it and start another. |
| `damaged` | The file with your sessions is damaged and can't be opened. |
| `damaged_open` | The file with your sessions is damaged, so your latest changes can't be saved to it. They're still here. |
| `damaged_new` | Start a new file |
| `damaged_ask` | Start a new file? Thyself can't open the damaged one, so the sessions in it won't be shown any more. It stays on this phone until you uninstall Thyself or clear its data. |
| `damaged_ask_open` | Start a new file? This session goes on in it. Thyself can't open the damaged one, so the older sessions won't be shown any more. It stays on this phone until you uninstall Thyself or clear its data. |
| `newer` | Your sessions were saved by a newer version of Thyself. Update the app to open them. |

The date in `draft_started` is written as in exports, "Tuesday 8 December 2026", because the app is in English only.

### Tests

On the JVM, for `SessionFlow` with a store on a real file and one that can be held or made to fail:

- The steps of each mode, with and without fragments, forwards and backwards, and as the last fragment comes and goes. Picking up a draft at each possible latest step, with gaps before it.
- Text in the field, new or an edit, is kept on each of the ways out listed above, once and not twice, and in the right fragment when a chip is tapped during an edit. Cancel and turning the phone change nothing.
- Everything that asks first does, and nothing changes when the user says no.
- While a question is open, or a finish, start, delete or new file is held, typing, Back, Next and a second tap do nothing. A late tap meant for one step or session never acts on another.
- An empty session is deleted on leaving and on opening, without a question, and stays held if that fails.
- With a session held that isn't on disk, the start screen offers to continue or delete it and never to start another. Continuing uses the same `DraftSaver`.
- A session started after the clock's offset has changed has the new one.
- Each row of the error table: what's shown, when it goes, which comes first when two hold, and that Try again does the right thing. `GONE` from a save and from a finish.
- `DAMAGED` in the middle of a session: after a new file, the session is in it whole and goes on saving, with a write held in the old `DraftSaver`, with a finish that failed, with a failure at each of the steps above, and chosen from each screen.
- A new `SessionFlow` on the same file, as after a kill, has everything that was saved.
- An answer that starts with a space or a new line keeps its field as typed.
- `practice.xml` has exactly one prompt for each `Prompt` ID, and `strings.xml` every key above.
- The contrast of every listed pair.
- No screen's source has any of the names ruled out under "Not in saved instance state".

On an emulator (API 36), recorded in the PR with screenshots of invented content:

- A full and a short session from start to finish.
- Turning the phone, going to the background and being killed, at each kind of step.
- Font size at 200%, light and dark, and a small phone with the keyboard open.
- The accessibility tree: every control has a role and a label.
- **The words stay in,** each checked with a marker word typed in every field: the activity's saved state, written out as a parcel in a debug harness that isn't committed, doesn't have it; a test autofill service is offered no fields, by itself or from the text menu; and a test content capture service gets no events, while it does get the words with the protection taken out.

## Protected changes this spec covers

- **Manifest, the activity only:** `android:theme="@style/Theme.Thyself"` and `android:windowSoftInputMode="adjustResize"`. The style is in `androidApp`'s `res/values/themes.xml`, with the platform's `Theme.Material.Light.NoActionBar` as parent, and in `res/values-night/themes.xml`, with `Theme.Material.NoActionBar`. Each sets one attribute, `android:windowBackground`, to the app's own background colour, so the start doesn't flash in another one.
- **No dependency,** no permission, no schema change, and nothing in a build script, the version catalogue or the checksums.
- The user's words go to the screen and to `thyself.db`, and nowhere else, except where they send selected text themself.

## Out of scope

History, reading a finished session and exports (bolt 5). Backup (bolt 6). App lock, screenshots, the keyboard's learning, settings and about (bolt 7). The icon (bolt 8).

## Acceptance criteria

- Both modes can be done from start to finish on the emulator, and the stored session is what was typed.
- Killing the app at any step loses at most what bolt 3 allows, plus text in the listing field typed since the app was last in the background.
- `./gradlew check assembleDebug assembleRelease` passes, the Kotlin compiles for iOS, and the APK's permissions are unchanged.

## PRs

The first needs bolt 2's session rules and bolt 3's `DraftSaver`. The screens also need `practice.xml` (bolt 2, PR 3) and the date format from the export (bolt 2, PR 4).

| PR | Contents | Expected tier |
|---|---|---|
| 1 | `SessionFlow`: the steps, the fields, picking up a draft | medium |
| 2 | `SessionFlow`: finishing, deleting, errors and a damaged file | medium |
| 3 | The theme and components | medium |
| 4 | The start and listing screens, wired to the store; the manifest attributes; what keeps the words in | medium |
| 5 | The unpacking screen, the questions and the error messages | medium |
