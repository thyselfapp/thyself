# Review instructions

Thyself is a private notebook for a daily reflective practice. Losing someone's writing is the bug that matters most; their writing leaving the device without them choosing it is the one that matters second.

## What Important means here

Reserve Important for findings that would:

- Lose or corrupt what someone wrote: a draft not saved, a migration that drops data, an import that overwrites or deletes a session, a backup that can't be read back
- Let the user's words leave the app's private database other than through an export they started: logs, exception messages, files outside the app's private storage, the clipboard without the sensitive flag, notifications
- Add network access of any kind, or any permission
- Crash, or show the wrong session
- List a session under the wrong date, or show a time in an offset other than the one stored with it
- Pair an answer with the wrong prompt or fragment in the app, an export or a backup
- Break F-Droid compatibility: a non-free dependency, Google Play Services, Firebase, a proprietary build step, or a dependency from outside Maven Central and Google Maven
- Put personal content in the repository: real sessions, names, anything about the maintainer's own setup
- Quote text from The School of Life beyond the agreed questions and prompts, or drop their credit

Style, naming and refactoring suggestions are Nit at most.

## Cap the nits

Report at most three Nits per review.

## Do not report

- Anything CI already enforces: ktlint, detekt, compiler warnings, the merged manifest check
- `gradle/wrapper/**`, generated code, lockfiles
- Golden export files and backup fixtures under `**/testdata/**`, except personal content in them
- Store screenshots under `fastlane/**/images/**`

## Always check

- Changes to the schema, the export format or the backup format come with tests: a migration test, a golden file, a round trip, and reading every older backup version
- Shared code in `commonMain` doesn't use Android or iOS APIs
- No log calls on anything the user wrote, and no user text in exception messages or `toString`
- Times are shown in the UTC offset stored with the session, with kotlinx-datetime, never the device's current zone
- User-facing text is in string resources, not hard-coded
- The quoted questions and prompts match the list in the approved bolt spec, word for word, and the credit to The School of Life is shown where the spec says
- Test content is invented and reads as invented

## Evidence

Every finding cites `file:line`. Claims about behaviour need a citation in the source or a failing test, not an inference from a name.
