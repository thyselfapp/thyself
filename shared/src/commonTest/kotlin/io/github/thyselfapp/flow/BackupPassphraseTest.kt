package io.github.thyselfapp.flow

import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** The two fields for a new backup's passphrase. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupPassphraseTest {
    @Test
    fun whatsStillWrongIsToldUntilItWillDo() = backupTest { b ->
        b.showSaving()
        assertNull(b.state.problem)
        b.flow.passphraseTyped(b.at, "short", "")
        assertEquals(PassphraseProblem.CHECKING, b.state.problem)
        b.settle()
        assertEquals(PassphraseProblem.EASY, b.state.problem)
        b.type(HARD, "")
        assertEquals(PassphraseProblem.DIFFERS, b.state.problem)
        assertEquals(false, b.state.canSave)
        b.flow.repeatTyped(b.at, HARD, HARD)
        assertNull(b.state.problem)
        assertTrue(b.state.canSave)
        b.type("", "")
        assertNull(b.state.problem)
        assertEquals(false, b.state.canSave)
    }

    @Test
    fun itsCheckedOnlyOnceTypingPauses() = backupTest { b ->
        b.showSaving()
        for (n in 1..HARD.length) {
            b.flow.passphraseTyped(b.at, HARD.take(n), "")
            advanceTimeBy(100.milliseconds)
        }
        assertEquals(emptyList(), b.checked)
        b.settle()
        assertEquals(listOf(HARD), b.checked)
    }

    @Test
    fun anAnswerAboutAnOlderTextChangesNothing() = backupTest { b ->
        b.showSaving()
        b.check = {
            // Typed while the check is busy.
            if (it == HARD) b.flow.passphraseTyped(b.at, "short", "short")
            it == HARD
        }
        b.flow.passphraseTyped(b.at, HARD, HARD)
        advanceTimeBy(500.milliseconds)
        assertEquals(PassphraseProblem.CHECKING, b.state.problem)
        b.settle()
        assertEquals(PassphraseProblem.EASY, b.state.problem)
    }

    @Test
    fun aCheckThatThrowsAnErrorSaysSoAndCanBeTriedAgain() = backupTest { b ->
        b.showSaving(stored("a"))
        val works = b.check
        b.check = { throw NotImplementedError(INVENTED) }
        b.type()
        assertEquals(PassphraseProblem.UNCHECKED, b.state.problem)
        b.save()
        assertEquals(PassphraseProblem.UNCHECKED, b.state.problem)
        assertEquals(emptyList(), b.storage.calls)
        b.check = works
        b.flow.checkAgain(b.at, HARD, HARD)
        assertEquals(PassphraseProblem.CHECKING, b.state.problem)
        b.settle()
        assertTrue(b.state.canSave)
    }

    @Test
    fun bothWaysToTypeAnAccentAreTheSame() = backupTest { b ->
        b.showSaving()
        b.type("$HARD caf\u00E9", "$HARD cafe\u0301")
        assertTrue(b.state.canSave)
        b.type("$HARD cafe\u0301", "$HARD caf\u00E9")
        assertEquals(setOf("$HARD caf\u00E9"), b.checked.toSet())
    }

    @Test
    fun savingRefusesByItselfWhateverTheButtonDid() = backupTest { b ->
        b.showSaving(stored("a"))
        b.type()
        b.save("short")
        assertEquals(PassphraseProblem.EASY, b.state.problem)
        b.type()
        b.save(HARD, "$HARD.")
        assertEquals(PassphraseProblem.DIFFERS, b.state.problem)
        b.save("", "")
        assertEquals(emptyList(), b.storage.calls)
        assertEquals(emptyList(), b.files.calls)
        assertTrue(b.state.idle)
    }

    @Test
    fun savingAnswersTheCheckItCancelled() = backupTest { b ->
        b.showSaving(stored("a"))
        b.storage.fail("allFinished", Kind.OTHER)
        b.flow.passphraseTyped(b.at, HARD, HARD)
        b.save()
        assertEquals(BackupMessage.CANNOT_OPEN, b.state.message)
        assertNull(b.state.problem)
        assertTrue(b.state.canSave)
    }

    @Test
    fun turningThePhoneEmptiesTheFieldsAndClosesTheQuestion() = backupTest { b ->
        b.showSaving(stored("a"))
        b.storage.unreadable += "x"
        b.type()
        b.save()
        assertEquals(1, b.state.leaveOut)
        b.flow.fieldsGone(b.at)
        assertNull(b.state.leaveOut)
        assertNull(b.state.problem)
        assertEquals(false, b.state.canSave)
        assertEquals(BackupPage.SAVING, b.state.page)
    }

    @Test
    fun neitherThePassphraseNorTheWordsAreInTheState() = backupTest { b ->
        val file = FakeFile()
        val seen = mutableListOf<String>()
        b.showSaving(stored("a", INVENTED))
        b.type("$INVENTED $HARD")
        seen += b.state.toString()
        b.save("$INVENTED $HARD")
        seen += b.state.toString()
        b.flow.newPicked(file)
        b.settle()
        b.storage.sessions.clear()
        b.pick(file)
        b.open("$INVENTED $HARD")
        assertEquals(1, b.state.numbers?.fresh)
        seen += b.state.toString()
        for (s in seen) assertEquals(false, s.contains(INVENTED), s)
    }
}
