package io.github.thyselfapp.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SessionRulesTest {
    private fun short() = newSession(Mode.SHORT)

    @Test
    fun addTrimsAndTurnsLineBreaksIntoSpaces() {
        val s = newSession().addFragment(Question.ANXIOUS, "  one\r\ntwo\u2028three\u0085four\rfive\n ", "a")
        assertEquals("one two three four five", s.fragments(Question.ANXIOUS).single().text)
        assertFalse(s.isEmpty())
    }

    @Test
    fun blankFragmentIsNotAllowed() {
        val s = newSession()
        assertFalse(s.canAddFragment(Question.ANXIOUS, " \n\u2029 "))
        assertSame(s, s.addFragment(Question.ANXIOUS, " \n "))
        assertSame(s, s.addFragment(Question.ANXIOUS, ""))
    }

    @Test
    fun fullModeTakesAnyNumber() {
        var s = newSession()
        repeat(5) { s = s.withFragment(Question.ANXIOUS, "item $it").first }
        assertEquals(5, s.fragments(Question.ANXIOUS).size)
    }

    @Test
    fun shortModeTakesOnePerQuestion() {
        val (s, id) = short().withFragment(Question.ANXIOUS, "first")
        assertFalse(s.canAddFragment(Question.ANXIOUS, "second"))
        assertSame(s, s.addFragment(Question.ANXIOUS, "second"))
        assertTrue(s.canAddFragment(Question.UPSET, "other"))
        assertEquals("first", s.fragments(Question.ANXIOUS).single { it.id == id }.text)
    }

    @Test
    fun editFollowsTheSameRules() {
        val (s, id) = newSession().withFragment(Question.UPSET, "old")
        assertEquals("new text", s.editFragment(id, " new\ntext ").fragments(Question.UPSET).single().text)
        assertSame(s, s.editFragment(id, "  "))
        assertSame(s, s.editFragment("missing", "x"))
        val done = s.finish(t0)
        assertSame(done, done.editFragment(id, "x"))
    }

    @Test
    fun fullModeAllowsTwoChosenPerQuestion() {
        var s = newSession()
        val ids = (0..2).map { i ->
            s.withFragment(Question.EXCITED, "e$i").also { s = it.first }.second
        }
        s = s.choose(ids[0]).choose(ids[1])
        assertFalse(s.canChoose(ids[2]))
        assertSame(s, s.choose(ids[2]))
        s = s.unchoose(ids[0])
        assertTrue(s.canChoose(ids[2]))
        assertEquals(listOf(false, true, false), s.fragments(Question.EXCITED).map { it.chosen })
    }

    @Test
    fun fullModeLimitIsPerQuestion() {
        var s = newSession()
        val a = (0..1).map { s.withFragment(Question.ANXIOUS, "a$it").also { p -> s = p.first }.second }
        val (s2, u) = s.withFragment(Question.UPSET, "u")
        s = s2.choose(a[0]).choose(a[1])
        assertTrue(s.canChoose(u))
    }

    @Test
    fun shortModeAllowsOneChoiceInTheWholeSessionAndMovesIt() {
        val (s1, a) = short().withFragment(Question.ANXIOUS, "a")
        val (s2, u) = s1.withFragment(Question.UPSET, "u")
        val s3 = s2.choose(a)
        assertTrue(s3.canChoose(u))
        val s4 = s3.choose(u)
        assertEquals(listOf(false, true), s4.notes.flatMap { it.fragments }.map { it.chosen })
        assertSame(s4, s4.choose(u))
    }

    @Test
    fun unchoosingKeepsWritingAndChoosingAgainRestoresIt() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "money")
        val written = s0.choose(id).answer(id, shown(Prompt.ANXIOUS_STEPS), " step one ").setComesTo(id, "a plan")
        val unchosen = written.unchoose(id)
        assertTrue(unchosen.fragments(Question.ANXIOUS).single().hasWriting())
        assertFalse(unchosen.fragments(Question.ANXIOUS).single().chosen)
        assertEquals(written, unchosen.choose(id))
        assertSame(unchosen, unchosen.unchoose(id))
    }

    @Test
    fun hasWritingIgnoresBlankAndSeesUnchosenFragments() {
        val (s, id) = newSession().withFragment(Question.ANXIOUS, "x")
        val f = s.fragments(Question.ANXIOUS).single()
        assertFalse(f.hasWriting())
        assertFalse(f.copy(comesTo = " \n").hasWriting())
        assertTrue(f.copy(comesTo = "x").hasWriting())
        assertTrue(f.copy(answers = listOf(Answer("gone", "Old", "x"))).hasWriting())
        assertFalse(f.copy(answers = listOf(Answer("gone", "Old", " "))).hasWriting())
        assertFalse(id.isEmpty())
    }

    @Test
    fun removingAFragmentRemovesItsWriting() {
        val (s0, id) = newSession().withFragment(Question.UPSET, "x")
        val s = s0.choose(id).setComesTo(id, "hurt")
        val removed = s.removeFragment(id)
        assertTrue(removed.isEmpty())
        assertSame(removed, removed.removeFragment(id))
    }

    @Test
    fun answerReplacesAnEarlierAnswerInPlaceAndStoresExactText() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "x")
        var s = s0.choose(id)
        s = s.answer(id, shown(Prompt.ANXIOUS_STEPS), "  first\n").answer(id, shown(Prompt.ANXIOUS_DANGERS), "d")
        s = s.answer(id, ShownPrompt(Prompt.ANXIOUS_STEPS, "Changed"), " second ")
        val answers = s.fragments(Question.ANXIOUS).single().answers
        assertEquals(
            listOf(
                Answer("anxious_steps", "Changed", " second "),
                Answer("anxious_dangers", "Shown anxious_dangers", "d"),
            ),
            answers,
        )
    }

    @Test
    fun blankAnswerRemovesTheAnswer() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "x")
        val s = s0.choose(id).answer(id, shown(Prompt.ANXIOUS_STEPS), "a")
        assertTrue(
            s.answer(id, shown(Prompt.ANXIOUS_STEPS), " \n").fragments(Question.ANXIOUS).single().answers.isEmpty(),
        )
        assertSame(s, s.answer(id, shown(Prompt.ANXIOUS_DANGERS), " "))
    }

    @Test
    fun answerNotAllowedCases() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "x")
        assertSame(s0, s0.answer(id, shown(Prompt.ANXIOUS_STEPS), "a"))
        val s = s0.choose(id)
        assertSame(s, s.answer(id, shown(Prompt.UPSET_BOTHERS), "a"))
        assertSame(s, s.answer("missing", shown(Prompt.ANXIOUS_STEPS), "a"))
        val (t0s, tid) = short().withFragment(Question.ANXIOUS, "x")
        val t = t0s.choose(tid)
        assertSame(t, t.answer(tid, shown(Prompt.ANXIOUS_OTHERS), "a"))
        assertEquals(
            1,
            t.answer(tid, shown(Prompt.ANXIOUS_STEPS), "a").fragments(Question.ANXIOUS).single().answers.size,
        )
        assertEquals(
            1,
            s.answer(id, shown(Prompt.ANXIOUS_OTHERS), "a").fragments(Question.ANXIOUS).single().answers.size,
        )
    }

    @Test
    fun comesToNeedsAChosenFragmentAndIsStoredAsTyped() {
        val (s0, id) = newSession().withFragment(Question.EXCITED, "x")
        assertSame(s0, s0.setComesTo(id, "more"))
        val s = s0.choose(id).setComesTo(id, "  more\n")
        assertEquals("  more\n", s.fragments(Question.EXCITED).single().comesTo)
        assertSame(s, s.setComesTo("missing", "x"))
    }

    @Test
    fun finishingHappensOnce() {
        val s = newSession()
        val done = s.finish(t0)
        assertEquals(t0, done.finishedAt)
        assertSame(done, done.finish(t0.plus(kotlin.time.Duration.parse("1h"))))
    }

    @Test
    fun finishedSessionNeverChanges() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "x")
        val (s1, other) = s0.choose(id).withFragment(Question.UPSET, "y")
        val done = s1.finish(t0)
        assertFalse(done.canAddFragment(Question.EXCITED, "z"))
        assertFalse(done.canChoose(other))
        assertSame(done, done.addFragment(Question.EXCITED, "z"))
        assertSame(done, done.editFragment(id, "z"))
        assertSame(done, done.choose(other))
        assertSame(done, done.unchoose(id))
        assertSame(done, done.removeFragment(id))
        assertSame(done, done.answer(id, shown(Prompt.ANXIOUS_STEPS), "a"))
        assertSame(done, done.setComesTo(id, "a"))
    }

    @Test
    fun aChangeTouchesOnlyItsOwnFragment() {
        val (s0, a) = newSession().withFragment(Question.ANXIOUS, "a")
        val (s1, b) = s0.withFragment(Question.ANXIOUS, "b")
        val (s2, c) = s1.withFragment(Question.UPSET, "c")
        val s = s2.choose(a).choose(b).choose(c).setComesTo(b, "b's").setComesTo(c, "c's")
        fun Session.others() = notes.flatMap { it.fragments }.filter { it.id != a }
        val changed = listOf(
            s.editFragment(a, "new"),
            s.unchoose(a),
            s.answer(a, shown(Prompt.ANXIOUS_STEPS), "x"),
            s.setComesTo(a, "a's"),
            s.removeFragment(a),
        )
        for (after in changed) {
            assertNotEquals(s, after)
            assertEquals(s.others(), after.others())
        }
    }

    @Test
    fun anIdInUseIsNotAddedAgain() {
        val (s, id) = newSession().withFragment(Question.ANXIOUS, "x")
        assertSame(s, s.addFragment(Question.UPSET, "y", id))
    }

    @Test
    fun anAnswerToAnUnknownPromptIsKept() {
        val (s0, id) = newSession().withFragment(Question.ANXIOUS, "x")
        val old = Answer("gone", "Old prompt", "kept")
        val s = s0.choose(id).mapFragment(id) { it.copy(answers = listOf(old)) }
        val after = s.answer(id, shown(Prompt.ANXIOUS_STEPS), "new").fragments(Question.ANXIOUS).single()
        assertEquals(listOf("gone", "anxious_steps"), after.answers.map { it.promptId })
        assertEquals(old, after.answers.first())
    }

    @Test
    fun anUnknownFragmentChangesNothing() {
        val s = newSession()
        assertFalse(s.canChoose("missing"))
        assertSame(s, s.choose("missing"))
        assertSame(s, s.unchoose("missing"))
        assertSame(s, s.removeFragment("missing"))
    }
}
