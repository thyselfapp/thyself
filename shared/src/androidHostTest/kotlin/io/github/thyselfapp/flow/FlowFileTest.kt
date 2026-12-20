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
import java.io.File
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TIMEOUT_MILLIS = 10_000L
private const val POLL_MILLIS = 5L
private const val CHANGES = 300
private const val FRAGMENTS = 4

// Of an SQLite file: the first page ends here, and a byte of the change counter in its header.
private const val FIRST_PAGE = 4096
private const val CHANGE_COUNTER = 27
private const val DAMAGE: Byte = 0x7f
private val offset = UtcOffset(hours = 2)

private fun SessionFlow.writing() = checkNotNull(state.value.writing)

private fun SessionFlow.typeAndAdd(text: String) {
    val at = writing().at
    listingTextChanged(at, text)
    addOrSave(at)
}

private fun io.github.thyselfapp.session.Session.fragments() = notes.first().fragments

private fun SessionFlow.waitFor(what: String = "state", until: (FlowState) -> Boolean) = runBlocking {
    withTimeout(TIMEOUT_MILLIS) { state.first(until) }.also { assertTrue(until(it), what) }
}

private fun eventually(check: () -> Boolean) = runBlocking {
    withTimeout(TIMEOUT_MILLIS) {
        while (!check()) delay(POLL_MILLIS)
    }
}

private fun SessionFlow.opened(): SessionFlow {
    load()
    waitFor { it.screen == Screen.START }
    return this
}

private fun SessionFlow.started(mode: Mode = Mode.FULL): SessionFlow {
    opened().start(mode)
    waitFor { it.screen == Screen.WRITING }
    return this
}

private fun SessionFlow.reply(yes: Boolean = true) = reply(checkNotNull(state.value.ask), yes)

private fun FlowState.saveSettled() = writing?.session?.fragments()?.size == 1 && message == null

/** [SessionFlow] on a real file. A new flow on the same file is the app after being killed. */
class FlowFileTest : StoreTest() {
    private val prompts = Prompt.entries.associateWith { "Shown ${it.id}" }

    @Suppress("InjectDispatcher") // Real threads, as in the app: this is where the flow meets a real file.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun flow(): SessionFlow = SessionFlow(store(), {
        t0
    }, { offset }, PracticeTexts(texts, prompts), scope)

    @org.junit.After
    fun stop() = scope.cancel()

    @Test
    fun aSessionStartedAndWrittenIsInTheFile() {
        val flow = flow().opened()
        flow.start(Mode.SHORT)
        flow.waitFor { it.screen == Screen.WRITING }
        assertEquals(offset, flow.writing().session.offset)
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
        repeat(FRAGMENTS) { flow.typeAndAdd("fragment $it") }
        flow.next(flow.writing().at)
        val ids = flow.writing().session.fragments().map { it.id }
        ids.take(2).forEach { flow.toggleChosen(flow.writing().at, it) }
        val prompt = listOf(Prompt.ANXIOUS_STEPS, Prompt.ANXIOUS_OTHERS)
        val threads = ids.take(2).mapIndexed { i, id ->
            thread {
                repeat(CHANGES) { n ->
                    val at = flow.writing().at
                    flow.answer(at, id, prompt[i], "answer $i-$n")
                    flow.comesTo(at, id, "closing $i-$n")
                }
            }
        }
        threads.forEach { it.join() }
        val final = flow.writing().session
        assertEquals("answer 0-${CHANGES - 1}", final.fragments()[0].answers.single().text)
        assertEquals("closing 1-${CHANGES - 1}", final.fragments()[1].comesTo)
        eventually { (run { store().draft() } as? Draft.Open)?.session == final }
    }

    @Test
    fun finishingWritesTheFinishedSessionAndTheNextStartIsFresh() {
        val flow = flow().started()
        flow.typeAndAdd("an invented worry")
        val id = flow.writing().session.id
        while (!flow.writing().isLast) flow.next(flow.writing().at)
        flow.finish(flow.writing().at)
        flow.reply()
        flow.waitFor { it.screen == Screen.START && it.underway == null }
        assertEquals(Message.FINISHED, flow.state.value.message)
        assertNull(run { store().draft() })
        val finished = run { store().session(id) }
        assertNotNull(finished?.finishedAt)
        assertEquals("an invented worry", checkNotNull(finished).fragments().single().text)
    }

    // Later pages are overwritten and the change counter is bumped, so the open connection looks again.
    private fun damageTheFile() {
        val bytes = file.readBytes()
        for (i in FIRST_PAGE until bytes.size) bytes[i] = DAMAGE
        bytes[CHANGE_COUNTER] = (bytes[CHANGE_COUNTER] + 1).toByte()
        file.writeBytes(bytes)
    }

    @Test
    fun aFileDamagedInTheMiddleOfASessionIsReplacedAndTheSessionGoesOn() {
        val flow = flow().started()
        flow.typeAndAdd("an invented worry")
        flow.waitFor { it.saveSettled() }
        damageTheFile()
        flow.typeAndAdd("a second thing")
        flow.waitFor { it.message == Message.DAMAGED_OPEN }
        val onScreen = flow.writing().session
        flow.startNewFile(onScreen.id)
        flow.reply()
        flow.waitFor { it.underway == null && it.message == null }
        assertEquals(onScreen, (run { store().draft() } as Draft.Open).session)
        assertTrue(File(dir, "thyself.db.damaged-1").exists())
        flow.typeAndAdd("a third thing")
        val last = flow.writing().session
        eventually { (run { store().draft() } as? Draft.Open)?.session == last }
        assertEquals(listOf("an invented worry", "a second thing", "a third thing"), last.fragments().map { it.text })
    }
}
