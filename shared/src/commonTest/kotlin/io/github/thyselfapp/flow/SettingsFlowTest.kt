package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.settings.Settings
import io.github.thyselfapp.settings.SettingsStore
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Remembers what it's given, can be made to fail, and can be held in the middle of a write. */
internal class FakeSettings(var kept: Settings = Settings()) : SettingsStore {
    var fails = false
    var gate: CompletableDeferred<Unit>? = null
    val writes = mutableListOf<Settings>()

    override fun read() = kept

    override suspend fun write(settings: Settings): Boolean {
        writes += settings
        gate?.await()
        if (!fails) kept = settings
        return !fails
    }
}

class SettingsFlowTest {
    private val store = FakeSettings()

    private fun settings(body: suspend (Rig, SettingsFlow) -> Unit) = test { rig ->
        rig.load()
        body(rig, SettingsFlow(store, rig.flow, rig.scope))
    }

    private val SettingsFlow.now get() = state.value
    private val SettingsFlow.at get() = checkNotNull(now.at)

    @Test
    fun itOpensFromTheStartScreenAndBackCloses() = settings { _, flow ->
        assertNull(flow.now.page)
        flow.show()
        assertEquals(SettingsPage.SETTINGS, flow.now.page)
        flow.back(flow.at)
        assertNull(flow.now.page)
    }

    @Test
    fun theSettingsAreThoseThatWereKept() {
        store.kept = Settings(lock = true, hide = false)
        settings { _, flow -> assertEquals(Settings(lock = true, hide = false), flow.now.settings) }
    }

    @Test
    fun itOpensWithADatabaseThatCantBeUsedButNotInASession() = test { rig ->
        rig.storage.fail("draft", Kind.NEWER)
        rig.load()
        assertEquals(Kind.NEWER, rig.state.file)
        val flow = SettingsFlow(store, rig.flow, rig.scope)
        flow.show()
        assertEquals(SettingsPage.SETTINGS, flow.now.page)
    }

    @Test
    fun itOpensWhenTheSessionsCouldntBeRead() = test { rig ->
        rig.storage.fail("draft", Kind.OTHER)
        rig.load()
        assertTrue(rig.state.readFailed)
        assertTrue(rig.state.canSet)
    }

    @Test
    fun itDoesntOpenBeforeItsLoadedWhileSomethingIsUnderWayOrInASession() = test { rig ->
        val flow = SettingsFlow(store, rig.flow, rig.scope)
        flow.show()
        assertNull(flow.now.page, "loading")
        rig.load()
        rig.storage.hold("start")
        rig.flow.start(Mode.SHORT)
        rig.settle()
        flow.show()
        assertNull(flow.now.page, "under way")
        rig.storage.release("start")
        rig.settle()
        assertEquals(Screen.WRITING, rig.state.screen)
        flow.show()
        assertNull(flow.now.page, "in a session")
    }

    @Test
    fun aChangeCountsOnceItsWritten() = settings { rig, flow ->
        store.gate = CompletableDeferred()
        flow.show()
        flow.hide(flow.at, on = false)
        rig.settle()
        assertTrue(flow.now.settings.hide, "Not yet written")
        store.gate?.complete(Unit)
        rig.settle()
        assertFalse(flow.now.settings.hide)
        assertFalse(flow.now.settings.hidden)
        assertFalse(flow.now.writing)
        flow.hide(flow.at, on = true)
        rig.settle()
        assertTrue(flow.now.settings.hide)
        assertEquals(listOf(false, true), store.writes.map { it.hide })
    }

    @Test
    fun aSecondTapBeforeItsWrittenDoesNothing() = settings { rig, flow ->
        store.gate = CompletableDeferred()
        flow.show()
        flow.hide(flow.at, on = false)
        rig.settle()
        flow.hide(flow.at, on = false)
        flow.hide(flow.at, on = true)
        store.gate?.complete(Unit)
        rig.settle()
        assertEquals(1, store.writes.size)
        // Drawn before the change and tapped after it: it asks for what already is.
        flow.hide(flow.at, on = false)
        rig.settle()
        assertEquals(1, store.writes.size)
    }

    @Test
    fun aWriteThatFailsLeavesTheSwitchAndSaysSo() = settings { rig, flow ->
        store.fails = true
        flow.show()
        flow.hide(flow.at, on = false)
        rig.settle()
        assertTrue(flow.now.settings.hide)
        assertEquals(SettingsMessage.FAILED, flow.now.message)
        store.fails = false
        flow.hide(flow.at, on = false)
        assertNull(flow.now.message, "It goes with the next tap")
        rig.settle()
        assertFalse(flow.now.settings.hide)
        assertNull(flow.now.message)
    }

    @Test
    fun aChangeStillCountsWhenItsPageIsLeftAndAFailureIsSaidNextTime() = settings { rig, flow ->
        store.gate = CompletableDeferred()
        flow.show()
        flow.hide(flow.at, on = false)
        flow.back(flow.at)
        store.gate?.complete(Unit)
        rig.settle()
        assertFalse(flow.now.settings.hide)

        store.gate = CompletableDeferred()
        store.fails = true
        flow.show()
        flow.hide(flow.at, on = true)
        flow.back(flow.at)
        store.gate?.complete(Unit)
        rig.settle()
        assertFalse(flow.now.settings.hide)
        assertFalse(flow.now.writing)
        flow.show()
        assertEquals(SettingsMessage.FAILED, flow.now.message)
        flow.back(flow.at)
        flow.show()
        assertNull(flow.now.message, "Said once")
    }

    @Test
    fun aTapFromAnEarlierVisitDoesNothing() = settings { rig, flow ->
        flow.show()
        val earlier = flow.at
        flow.back(earlier)
        flow.hide(earlier, on = false)
        flow.show()
        flow.hide(earlier, on = false)
        flow.back(earlier)
        rig.settle()
        assertEquals(SettingsPage.SETTINGS, flow.now.page)
        assertEquals(emptyList(), store.writes)
    }

    @Test
    fun withTheLockOnTheHidingCantBeChanged() {
        store.kept = Settings(lock = true, hide = false)
        settings { rig, flow ->
            flow.show()
            assertFalse(flow.now.canHide)
            assertTrue(flow.now.settings.hidden)
            flow.hide(flow.at, on = true)
            rig.settle()
            assertEquals(emptyList(), store.writes)
        }
    }

    @Test
    fun aPageAndAMessageAreAnotherLayoutAndASwitchIsnt() = settings { rig, flow ->
        val closed = flow.now.layout
        flow.show()
        val open = flow.now.layout
        assertNotEquals(closed, open)
        flow.hide(flow.at, on = false)
        rig.settle()
        assertEquals(open, flow.now.layout)
        store.fails = true
        flow.hide(flow.at, on = true)
        rig.settle()
        assertNotEquals(open, flow.now.layout)
    }

    @Test
    fun backGoesUpOnePageAtATime() = settings { _, flow ->
        flow.show()
        flow.open(flow.at, SettingsPage.LICENCES)
        assertEquals(SettingsPage.SETTINGS, flow.now.page, "Not past the page between")
        for (page in listOf(SettingsPage.ABOUT, SettingsPage.LICENCES)) {
            val before = flow.at
            flow.open(before, page)
            flow.open(before, page)
            assertEquals(page, flow.now.page)
        }
        for (page in listOf(SettingsPage.ABOUT, SettingsPage.SETTINGS, null)) {
            val before = flow.at
            flow.back(before)
            flow.back(before)
            assertEquals(page, flow.now.page)
        }
    }

    @Test
    fun aLinkThatDoesntOpenShowsItsAddressUntilAnotherTapOrPage() = settings { _, flow ->
        flow.show()
        flow.open(flow.at, SettingsPage.ABOUT)
        assertNull(flow.now.message)
        flow.linkTapped(flow.at, failed = "https://a.example")
        assertEquals(SettingsMessage.LINK_FAILED, flow.now.message)
        assertEquals("https://a.example", flow.now.link)
        flow.linkTapped(flow.at, failed = null)
        assertNull(flow.now.message)
        flow.linkTapped(flow.at, failed = "https://a.example")
        val once = flow.now.layout
        flow.linkTapped(flow.at, failed = "https://a.example")
        assertNotEquals(once, flow.now.layout, "The same one again takes the page back up to the message")
        flow.back(flow.at)
        assertNull(flow.now.message)
        flow.open(flow.at, SettingsPage.ABOUT)
        assertNull(flow.now.message)
    }

    @Test
    fun theSettingsMessagesAreOnlyOnTheirOwnPage() = settings { rig, flow ->
        store.fails = true
        store.gate = CompletableDeferred()
        flow.show()
        flow.hide(flow.at, on = false)
        flow.open(flow.at, SettingsPage.ABOUT)
        store.gate?.complete(Unit)
        rig.settle()
        assertNull(flow.now.message)
        flow.phoneCanAsk(false)
        assertNull(flow.now.message)
        flow.open(flow.at, SettingsPage.LICENCES)
        flow.back(flow.at)
        flow.back(flow.at)
        assertEquals(SettingsMessage.FAILED, flow.now.message)
        flow.open(flow.at, SettingsPage.ABOUT)
        flow.back(flow.at)
        assertEquals(SettingsMessage.NO_PIN, flow.now.message)
    }

    @Test
    fun theStartScreensButtonComingIsAnotherLayout() {
        // With a database that can't be used, it's the only button that comes and goes.
        val start = FlowState(screen = Screen.START, file = Kind.DAMAGED)
        assertTrue(start.canSet)
        for (underway in Underway.entries) {
            val busy = start.copy(underway = underway)
            assertFalse(busy.canSet)
            assertNotEquals(start.layout, busy.layout)
        }
    }
}
