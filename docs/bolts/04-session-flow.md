# Bolt 4: the session flow

The screens for starting, writing, leaving, picking up again and finishing a session, on top of bolt 2's rules and bolt 3's storage. After this bolt a whole session can be done on a phone. Reading it back comes in bolt 5.

## In scope

### The design system

**Compose's foundation layer and a few components of our own, with no new dependency.** The app needs text, text fields, buttons, chips, a progress bar and a dialog, and foundation has the parts for all of them. Material 3 would bring a second library to keep in step with Compose, and it has no stable version made for Compose 1.12.

In `io.github.thyselfapp.ui`:

- A theme with one light and one dark set of colours, following the phone's setting. Text has a contrast of at least 4.5:1 in both, and so do the edges of fields and chips at 3:1. A test works the ratios out from the colours.
- Type in `sp` from a short scale, with the system font. Every screen scrolls, so nothing is cut off at the largest font size.
- Anything that can be tapped is at least 48 dp high and has a role (button, checkbox, text field) and, where the text isn't enough, a spoken label.
- The content clears the system bars, the display cutout and the keyboard, and the field being typed in stays in view. On a wide screen the column is at most 640 dp.

### The steps

A session is a row of steps, one on screen at a time, with **Back** and **Next** and a bar showing how far along it is.

- **Full:** for each question in turn, a listing step and then an unpacking step.
- **Short:** a listing step for each question, then one unpacking step for all three.
- Back and Next always work, whatever has been filled in. An unpacking step with no fragments to choose from is passed over in both directions.
- The last step has **Finish** in place of Next. If there are no fragments at all, the last step is the last listing one.

**The step isn't stored.** While the app is alive it stays where it was. When a draft is picked up after that, it opens at the furthest step with something in it: an unpacking step if a fragment there is chosen or has writing, otherwise the listing step of the last question with a fragment, otherwise the first.

### The listing step

- The question, the help line (`fragments_help`; for upset, `fragments_help_upset` until there's a fragment), the hints, a one-line field, and the fragments as chips in the order they were added.
- The keyboard's action key and an **Add** button both add what's typed, clear the field and keep the keyboard open. A blank field does nothing.
- Tapping a chip opens a dialog to change its text or remove it. Removing one that has writing asks first, and says the writing goes too.
- In short mode the field is there only until the question has its fragment.
- **Nothing typed is dropped:** text still in the field is added as a fragment on Next, Back, Finish, leaving for the start screen, and when the app goes to the background.

### The unpacking step

- The help line (`unpack_help` or `unpack_help_short`) and the fragments as chips, which are now chosen and un-chosen by tapping. In short mode they're grouped by question.
- Full mode: when two are chosen, the others are disabled until one is put back. Short mode: choosing another moves the choice.
- An unchosen fragment that has writing is marked, in words for a screen reader too.
- Below, for each chosen fragment: its text as a heading, a field under each prompt the mode shows, in bolt 2's order and with the anxious headings in full mode, then the field for what it comes to.
- A prompt that already has an answer is shown with the text stored beside it, not today's.
- Every change to a field goes through bolt 2's functions and then `DraftSaver.change`. The fields hold exactly what was typed.

### Start, resume, finish, discard

- **The start screen** offers a full and a short session, with how long each takes. With an unfinished session, it offers only to continue it, with the day it was started, or to delete it, which asks first. Starting another means finishing or deleting that one, because there's only ever one.
- **The first time,** when there's no session at all, the three `how_it_works` lines are above the choice. They aren't in the way, so there's nothing to skip or remember.
- **Finish** asks first, because a finished session can't be changed. It then calls `DraftSaver.finish` and goes back to the start screen only once that has worked, with a line saying it's saved. A session that `isEmpty` is discarded instead, without asking.
- **The system's back gesture** does what Back does, and on the first step goes to the start screen. The draft stays.

### When saving goes wrong

Nothing a user wrote leaves the screen because of an error. One line under the bar shows `DraftSaver`'s status: nothing while `Saved` or `Saving`, and on `Failed` what happened with a **Try again** button, until it works.

| When | What's shown |
|---|---|
| `Failed(FULL)` | The phone is out of space, the writing is still here but not saved, try again |
| `Failed` of any other kind | The writing is still here but not saved, try again |
| The draft is unreadable | It can't be read, and can be deleted, with a question first. Until then no other session can start |
| `DAMAGED`, at any point | The file is damaged. **Start a new file** keeps the damaged one on the phone, unchanged, and starts empty. Asks first, and says the sessions in it won't be shown any more |
| `NEWER` | The file is from a newer version of Thyself: update the app. Nothing to tap |
| `OTHER` on opening | It couldn't be opened, try again |

If `DAMAGED` comes up during a session, the session stays on screen with the failed line. Its text can still be selected and copied before the user chooses to start a new file from the start screen.

### Where the state lives

- `SessionFlow`, a plain class in shared code with no Compose in it, holds the open session, the step, the text in the listing field and its `DraftSaver`, and has every rule above. The screens only draw its state and call it, so the rules are tested without a screen.
- One `SessionStore`, one `SessionFlow` and one scope (`SupervisorJob` with a background dispatcher) live as long as the process, made on first use. Turning the phone, or closing the activity, loses nothing and cancels nothing.
- The screens load the texts from resources and give them to `SessionFlow` when a session starts.

### The user's words stay in the app

- **Not in saved instance state,** which Android keeps outside the app: no text field may use `rememberSaveable` or `rememberTextFieldState`. After the process is killed, everything comes from the database.
- **Not to autofill or Android's content capture:** the activity's root view is marked `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS` and, on Android 11 and later, `IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS`. On Android 10, where the second doesn't exist, content capture is turned off through its manager.
- Not in logs, as everywhere.
- What the keyboard may learn, and screenshots, are bolt 7's.

### Our own words

In `composeResources/values/strings.xml`, all ours:

| Key | Text |
|---|---|
| `start_full` / `start_full_time` | Full session / 20 to 30 minutes |
| `start_short` / `start_short_time` | Short session / About 5 minutes |
| `draft_continue` / `draft_started` | Continue your session / Started on %1$s |
| `draft_delete` / `draft_delete_ask` | Delete it / Delete this session? What you wrote in it will be gone. |
| `back` / `next` / `add` / `finish` | Back / Next / Add / Finish |
| `finish_ask` | Finish this session? You won't be able to change it afterwards. |
| `finished` | Session saved. |
| `fragment_edit` / `fragment_remove` | Change this / Remove |
| `fragment_remove_ask` | Remove this? What you wrote about it will be gone too. |
| `fragment_has_writing` | You wrote about this |
| `pick_first` | Pick something above to start. |
| `not_saved_full` | Your phone is out of space, so this isn't saved yet. What you wrote is still here. |
| `not_saved` | This isn't saved yet. What you wrote is still here. |
| `try_again` | Try again |
| `draft_unreadable` | Your unfinished session can't be read. You can delete it and start another. |
| `damaged` | The file with your sessions is damaged and can't be opened. |
| `damaged_new` | Start a new file |
| `damaged_ask` | Start a new file? The damaged one stays on this phone, but the sessions in it won't be shown here any more. |
| `newer` | Your sessions were saved by a newer version of Thyself. Update the app to open them. |
| `cannot_open` | Your sessions couldn't be opened. |

Dialogs use the words of the action and `cancel`, Cancel. The step bar is read out as `step_of`, "Step %1$d of %2$d".

### Tests

On the JVM, for `SessionFlow` with a store on a real file and one that can be made to fail:

- The steps of each mode, with and without fragments, forwards and backwards. Picking up a draft at every possible furthest step.
- Text left in the field becomes a fragment on each of the ways out listed above, once and not twice.
- Every rule that asks first does, and nothing is lost when the user says no.
- Finish with an empty session, a failed finish with the session still open, two quick taps on Finish, on Next and on starting a session.
- Each row of the error table, `DAMAGED` in the middle of a session and after `setAside()`.
- A new `SessionFlow` on the same file, as after a kill, has everything that was saved.
- `practice.xml` has exactly one prompt for each `Prompt` ID, and `strings.xml` every key above.
- The contrast of every pair of colours used together.
- A check on the source that no screen uses `rememberSaveable` or `rememberTextFieldState`.

On the emulators, recorded in the PR with screenshots of invented content: a full and a short session from start to finish; turning the phone, going to the background and being killed at each kind of step; the largest font size; light and dark; a small phone with the keyboard open; TalkBack's labels, read from the accessibility tree; and that the saved instance state, autofill and content capture get none of the text.

## Protected changes this spec covers

- **Manifest, the activity only:** `android:theme="@style/Theme.Thyself"`, whose parent is the platform's `Theme.Material.Light.NoActionBar` (`Theme.Material.NoActionBar` at night), and `android:windowSoftInputMode="adjustResize"`.
- **No dependency,** no permission, no schema change and no build script line.
- The user's words go to the screen and to `thyself.db`, and nowhere else. The user can select and copy text as in any field.

## Out of scope

History, reading a finished session and exports (bolt 5). Backup (bolt 6). App lock, screenshots, the keyboard's learning, settings and about (bolt 7). The icon (bolt 8).

## Acceptance criteria

- Both modes can be done from start to finish on the emulator, and the stored session is what was typed.
- Killing the app at any step loses at most what bolt 3 allows, plus text in the listing field that was typed since the app last went to the background.
- `./gradlew check assembleDebug assembleRelease` passes, the Kotlin compiles for iOS, and the APK's permissions are unchanged.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | `SessionFlow`: the steps, picking up a draft, finishing and discarding | medium |
| 2 | The theme and components | medium |
| 3 | The start and listing screens, wired to the store; the manifest attributes | medium |
| 4 | The unpacking screen, the dialogs and the error states | medium |
