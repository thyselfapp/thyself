@file:Suppress("MagicNumber", "InjectDispatcher", "TooManyFunctions") // Test helpers and one test each.

package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Prompt
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.t0
import io.github.thyselfapp.session.texts
import io.github.thyselfapp.storage.Draft
import io.github.thyselfapp.storage.StoreTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.UtcOffset
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [SessionFlow] on a real file. A new flow on the same file is the app after being killed. */
class FlowFileTest : StoreTest() {
    private val prompts = Prompt.entries.associateWith { "Shown ${it.id}" }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun flow(): SessionFlow = SessionFlow(store(), {
        t0
    }, { UtcOffset(hours = 2) }, PracticeTexts(texts, prompts), scope)

    private fun SessionFlow.waitFor(what: String = "state", until: (FlowState) -> Boolean) = runBlocking {
        withTimeout(10_000) { state.first(until) }.also { assertTrue(until(it), what) }
    }

    private fun eventually(check: () -> Boolean) = runBlocking {
        withTimeout(10_000) {
            while (!check()) delay(5)
        }
    }

    private fun SessionFlow.opened(): SessionFlow {
        load()
        waitFor { it.screen == Screen.START }
        return this
    }

    private fun SessionFlow.writing() = checkNotNull(state.value.writing)

    @org.junit.After
    fun stop() = scope.cancel()

    private fun SessionFlow.typeAndAdd(text: String) {
        val at = writing().at
        listingTextChanged(at, text)
        addOrSave(at)
    }

    @Test
    fun aSessionStartedAndWrittenIsInTheFile() {
        val flow = flow().opened()
        flow.start(Mode.SHORT)
        flow.waitFor { it.screen == Screen.WRITING }
        assertEquals(UtcOffset(hours = 2), flow.writing().session.offset)
        flow.typeAndAdd("an invented thing")
        val written = flow.writing().session
        eventually { (run { store().draft() } as? Draft.Open)?.session == written }
    }

    @Test
    fun pickingUpAfterAKillGivesBackWhatWasSavedOnTheLatestStep() {
        val first = flow().opened()
        first.start(Mode.FULL)
        first.waitFor { it.screen == Screen.WRITING }
        first.typeAndAdd("one")
        first.next(first.writing().at)
        val id = first.writing().session.fragments().single().id
        first.toggleChosen(first.writing().at, id)
        first.answer(first.writing().at, id, Prompt.ANXIOUS_STEPS, " spaced")
        val saved = first.writing().session
        eventually { (run { store().draft() } as? Draft.Open)?.session == saved }

        val second = flow().opened()
        val state = second.state.value
        assertEquals(saved, state.writing?.session)
        assertEquals(Step(Step.Kind.UNPACKING, io.github.thyselfapp.session.Question.ANXIOUS), state.writing?.step)
        second.continueDraft(saved.id)
        assertEquals(" spaced", second.writing().text(FieldKey(id, Prompt.ANXIOUS_STEPS)))
    }

    @Test
    fun anEmptySessionInTheFileIsDeletedWhenTheAppOpens() {
        run { store().start(newSession()) }
        val flow = flow().opened()
        assertNull(flow.state.value.writing)
        assertNull(run { store().draft() })
    }

    @Test
    fun anEmptySessionLeftIsDeletedFromTheFile() {
        val flow = flow().opened()
        flow.start(Mode.FULL)
        val at = checkNotNull(flow.waitFor { it.screen == Screen.WRITING }.writing).at
        flow.back(at)
        flow.waitFor { it.underway == null && it.writing == null }
        assertNull(run { store().draft() })
    }

    @Test
    fun threadsChangingFieldsAtOnceEndWithTheNewestInTheFile() {
        val flow = flow().opened()
        flow.start(Mode.FULL)
        flow.waitFor { it.screen == Screen.WRITING }
        repeat(4) { flow.typeAndAdd("fragment $it") }
        flow.next(flow.writing().at)
        val ids = flow.writing().session.fragments().map { it.id }
        ids.take(2).forEach { flow.toggleChosen(flow.writing().at, it) }
        val prompt = listOf(Prompt.ANXIOUS_STEPS, Prompt.ANXIOUS_OTHERS)
        val threads = ids.take(2).mapIndexed { i, id ->
            thread {
                repeat(300) { n ->
                    val at = flow.writing().at
                    flow.answer(at, id, prompt[i], "answer $i-$n")
                    flow.comesTo(at, id, "closing $i-$n")
                }
            }
        }
        threads.forEach { it.join() }
        val final = flow.writing().session
        assertEquals("answer 0-299", final.fragments()[0].answers.single().text)
        assertEquals("closing 1-299", final.fragments()[1].comesTo)
        eventually { (run { store().draft() } as? Draft.Open)?.session == final }
    }

    private fun io.github.thyselfapp.session.Session.fragments() = notes.first().fragments
}
