# Bolt 2: the practice

The questions and prompts, what a session holds, what the two modes allow, and the Markdown a session turns into. All of it is pure shared code and resources: no storage (bolt 3) and no screens (bolt 4).

## In scope

### The quoted text

In `composeResources/values/practice.xml`, word for word as below. "Quoted" means The School of Life's words; nothing else of theirs is in the app. The one change of wording is "I" for "we" in `anxious_ok`. Two of the `hints_excited` stop before the rest of their line in the article, and all three end with a full stop.

| Key | Text |
|---|---|
| `question_anxious` | What am I presently anxious about? |
| `question_upset` | What am I presently upset about? |
| `question_excited` | What am I presently excited about? |

Hints for the fragments, shown one by one. Each is a string array; the dots here only separate its items:

| Key | Hints, quoted |
|---|---|
| `hints_anxious` | Work · Relationships · Children/Parents · Health · Money · Things I have to do |
| `hints_upset` | How have others hurt you? · What are you sad, distressed, nostalgic, wounded about? |
| `hints_excited` | Moments of envy. · Day dreams. · How nice someone or something was. |

Prompts for unpacking. The key is the prompt's ID, stored with every answer, so it never changes meaning and is never reused. **S** marks the ones short mode shows.

| Key | Prompt, quoted | |
|---|---|---|
| `anxious_steps` | What steps do you need to take? | S |
| `anxious_others` | What do others need to do? | |
| `anxious_when` | What needs to happen when? | |
| `anxious_feeling` | Describe the feeling in more detail. | |
| `anxious_points_to` | What do you feel it points to? | |
| `anxious_dangers` | What are the real dangers? | S |
| `anxious_ok` | How might I still be OK, even if it all fell apart? | |
| `upset_bothers` | What is it about these things that bothers you? Go into as much detail as possible. | S |
| `upset_friend` | If this had happened to a friend, how would you advise them? What might you say? | S |
| `excited_describe` | Describe your excitement as if to a sympathetic, interested friend. | |
| `excited_missing` | This exciting thing holds a clue to what is missing in your life; what might be missing? | S |
| `excited_talk` | If this thing could talk, what might it tell me? | |
| `excited_change` | If this thing could try to change my life, what changes might it advise? | S |
| `excited_like_this` | If other parts of my life were more like this, what might they be like? | |

The anxious prompts are shown under three headings. `anxious_practical`, "Practical" (the first three), and `anxious_emotional`, "Emotional" (the next two), are quoted. `anxious_worst_case`, "The worst case" (the last two), is ours.

### The credit

`credit` is plain text, at the foot of every export and, from bolt 7, on the about screen. (The README has its own, longer credit already.)

> Questions and prompts quoted, with small changes, from "Philosophical Meditation" by The School of Life, https://www.theschooloflife.com/thebookoflife/philosophical-meditation-2/

### Our own words

Written for this project, in the same file under their own comment.

| Key | Text |
|---|---|
| `fragments_help` | Just list them. A word or a name is enough, and nothing needs solving yet. |
| `fragments_help_upset` | Assume something did upset you, even if nothing comes to mind. Small things count. |
| `unpack_help` | Pick the one or two that matter most. Skip any prompt that doesn't help. |
| `unpack_help_short` | Pick the one that matters most, from any of the three questions. |
| `comes_to_anxious` | What it comes to: a few steps, or a fear that's now a known size. |
| `comes_to_upset` | What it comes to: what actually hurt. |
| `comes_to_excited` | What it comes to: something you'd like more of. |
| `how_it_works_1` | Three questions, in order: what you're anxious, upset and excited about. |
| `how_it_works_2` | For each one, first write down whatever comes up, in a word or two. Then pick one or two of those and work through a few prompts. |
| `how_it_works_3` | Expect it to be messy. You can skip prompts, stop whenever you like and finish later. |

### The session

In `io.github.thyselfapp.session`, immutable types:

- `Question`: `ANXIOUS`, `UPSET`, `EXCITED`, in that order. `Mode`: `FULL`, `SHORT`.
- `Session`: `id` (a random UUID as text), `startedAt` (an `Instant`), `offset` (the device's UTC offset at that moment), `mode`, `finishedAt` (an `Instant`, or null for a draft) and one `QuestionNotes` per question, in order. `date` and `time` come from `startedAt` and `offset`, never from the device's current zone.
- `QuestionNotes`: the question, its text as shown when the session started, and its fragments in order.
- `Fragment`: `id` (a UUID), `text`, `chosen`, its `Answer`s and `comesTo`, the closing line.
- `Answer`: the prompt's ID, **the prompt's text as it was shown** and what was written.

**An offset, not a zone name.** It's all that's needed to show when a session started, and it can't go wrong later: a zone name may be missing on an older phone a backup is restored to, and a zone's rules can be corrected and move an old session to another day.

No type's `toString`, and no exception message, contains anything the user wrote.

"Blank" means empty or only white space, everywhere in this spec. A fragment **has writing** if any of its answers or its `comesTo` isn't blank, whether or not it's chosen.

### What the modes allow

Pure functions on `Session`, each returning a new one. **A call that isn't allowed returns the session unchanged**, and there's a question to ask first where a screen needs one (`canAddFragment`, `canChoose`). A session that lacks a question, or has a blank fragment, two fragments with one ID or two answers to one prompt, can't be made at all: it throws. So storage and restoring have to refuse one, and no rule has to guess.

A session's mode never changes, and nothing changes a finished session.

- **Adding a fragment:** trimmed, line breaks turned into spaces, blank ones not allowed. Full mode takes any number. Short mode takes one per question; a second isn't allowed, so it can't replace the first. Editing a fragment's text follows the same rules.
- **Choosing:** full mode allows up to two per question, and a third isn't allowed until one is put back. Short mode allows one in the whole session, and choosing another moves the choice.
- **Un-choosing keeps what was written** on that fragment, so a change of mind loses nothing. It comes back when the fragment is chosen again. Exports leave it out, so bolt 4 marks an unchosen fragment that has writing, and the user can see it's there.
- **Removing a fragment** removes what was written on it. `hasWriting` lets bolt 4 ask first.
- **Answering** takes a chosen fragment, a prompt and the text, and replaces any earlier answer to that prompt. The prompt must belong to the fragment's question and be shown in the session's mode. A prompt is one value holding its ID and its text, so they can't be paired wrongly. The text is stored exactly as typed; a blank one removes the answer.
- **What it comes to** is set on a chosen fragment, and stored exactly as typed.
- **Finishing:** allowed at any time, once. A session with no fragments is `isEmpty`, and bolt 4 discards it instead of finishing it.

### The export

`io.github.thyselfapp.export`, pure: a session or a list of them in, a `String` out. Its fixed words come from `composeResources/values/export.xml`, passed in, so the renderer does no loading. Dates and times are in English and 24-hour form, like the text around them.

**One session**, laid out as in [PLAN.md](../PLAN.md#export):

- Title `# Philosophical meditation: Tuesday 8 December 2026`, then `Full session, started 07:12.` or `Short session, started 07:12.`, with ` Not finished.` added to a draft.
- One paragraph saying what the practice is and how to read what follows, worded for the mode:
  - Full: "Three questions, from The School of Life's practice of philosophical meditation. For each, fragments are listed first, without explanation. Then one or two are unpacked with the prompts shown."
  - Short: "Three questions, from The School of Life's practice of philosophical meditation. For each, one fragment is noted, without explanation. Then one of the three is unpacked with the prompts shown."
- `## 1. What am I presently anxious about?` and so on, all three always, with the text stored in the session.
- `Fragments: one, two, three`. If any fragment of that question has a comma in it, `Fragments:` and then one `- ` line for each. `Nothing written.` when there are none.
- For each chosen fragment that has writing, `### Unpacked: the fragment`, then each answer under its prompt in bold, in the order of the table above, then `**What it comes to:** …`. A blank `comesTo` has no line. Prompts are printed with their stored text. An answer whose prompt ID isn't known goes after the known ones, in the order it was stored.
- A rule and the credit.

**A range** takes two dates and the sessions, and picks for itself: finished sessions whose `date` is in the range, both ends included, ordered by `date` and then `startedAt`. Title `# Philosophical meditation: 1 December 2026 to 8 December 2026` (one date when both are the same), then `3 sessions.`, `1 session.` or `No sessions.`, then one paragraph explaining both modes. Each session follows with every heading one level down and its `Full session, started 07:12.` line, but without its own paragraph. The credit comes once, at the end.

- Range paragraph: "Each session asks three questions, from The School of Life's practice of philosophical meditation. Fragments are listed first, without explanation. Then one or two are unpacked with the prompts shown. A short session has one fragment for each question and unpacks one of the three."

**What's stored can't change the structure.** Every stored string is made safe as it's printed, whether it was typed or came from a backup. `\r\n`, `\r`, U+0085, U+2028 and U+2029 count as line breaks.

- **On one line** (fragments, question and prompt text): line breaks become spaces, and a run of `#` at the end (spaces after it don't count) gets a backslash in front, or a heading would swallow it. A fragment on a `- ` line also follows the next rule.
- **Over several lines** (answers and what it comes to): blank lines at the start and end are dropped. A line gets a backslash in front of its first character that isn't a space or tab when it starts with one to six `#` and then a space, a tab or nothing; starts with three or more backticks or tildes; or is made only of `-`, `=`, `*` or `_`, with or without spaces between them.
- **Everywhere:** a `<` followed by a letter, `/`, `!` or `?` gets a backslash, because HTML, a comment above all, could hide the rest of the document. Backslashes already right before it are doubled, or they would cancel the new one.

A prompt text with no letter or digit in it, which only a damaged backup could hold, is left out and its answer kept, because the bold marks around it would make a rule.

Nothing else is changed, so lists, quotes, emphasis and line breaks stay as typed. A heading or a rule inside the user's own list or quote stays too: it can't reach past it.

### Tests

- The quoted text: the file has three sections, each under a comment: quoted, credit, and ours. A JVM test reads `practice.xml` and checks that the quoted section holds exactly the keys above and the text of each, word for word.
- The modes: each rule above and each call that isn't allowed, including that un-choosing and choosing again gives the writing back, and that a finished session never changes.
- The export: golden files in `shared/src/androidHostTest/resources/testdata/export/`, with invented content that reads as invented. Full, short, draft, nothing written, commas in fragments, an unknown prompt ID, prompt text that differs from today's, a range with both modes and a draft left out, an empty range, and sessions at different offsets whose order by instant and by date differ.
- The structure: text chosen to break it (every case in the rules above, in every field) is rendered, and the headings, the rules and the last line are exactly the expected ones.
- The zone: a session started at 00:30 at UTC+13 exports the same with the test's default zone set to two others.
- A marker word in every text field never shows up in `toString` or in the message of any exception these types throw.

## Protected changes this spec covers

- **Quoted text and credit:** exactly the tables and the credit above, in `practice.xml`.
- **Dependency:** `org.jetbrains.kotlinx:kotlinx-datetime` (Apache-2.0, Maven Central), as `api` of `shared`, for dates and offsets; 0.7 or later, which uses Kotlin's own `Instant`. `kotlin.time.Instant` and `kotlin.uuid.Uuid` come with Kotlin, opted into in the file that uses them if they're still marked experimental.

Nothing here writes the user's words anywhere: the renderer returns a string, and bolt 5 decides where it goes.

## Out of scope

Saving (bolt 3), screens (bolt 4), the share sheet, clipboard and file sizes (bolt 5), the backup format (bolt 6). Editing a finished session: bolt 5's spec says whether that's allowed.

## Acceptance criteria

- `./gradlew check assembleDebug` passes, and the Kotlin compiles for iOS.
- A full session rendered from the test's content reads like the sample in PLAN.md to someone who hasn't seen the app.
- No string from the article is in the repository beyond the tables above.
- The APK's permissions are unchanged.

## PRs

| PR | Contents | Expected tier |
|---|---|---|
| 1 | `kotlinx-datetime`: catalogue, build script, checksums | high (build script) |
| 2 | The session types and what the modes allow | medium |
| 3 | `practice.xml` and its test | medium |
| 4 | The Markdown renderer, `export.xml` and golden files | medium |
