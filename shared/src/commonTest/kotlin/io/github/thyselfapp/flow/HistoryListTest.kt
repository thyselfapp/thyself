package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.Question
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.withFragment
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.launch
import kotlinx.datetime.Month
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Following the list: only while told to, and not again by itself once it has ended with an error. */
class HistoryListTest {
    @Test
    fun theListIsFollowedOnlyWhileTold() = historyTest { h ->
        h.rig.load()
        h.settle()
        assertEquals(0, h.storage.follows)
        h.flow.watch(true)
        h.storage.show(listOf(finished("a")))
        h.settle()
        assertEquals(1, h.storage.following)
        assertEquals(listOf("a"), h.state.months!!.flatMap { it.rows }.map { it.id })
        h.flow.watch(true)
        h.settle()
        assertEquals(1, h.storage.follows)
        h.flow.watch(false)
        h.settle()
        assertEquals(0, h.storage.following)
        h.storage.show(listOf(finished("a"), finished("b")))
        h.settle()
        assertEquals(1, h.state.months!!.sumOf { it.rows.size })
        h.flow.watch(true)
        h.settle()
        assertEquals(2, h.state.months!!.sumOf { it.rows.size })
    }

    @Test
    fun itIsFollowedWhileTheStartScreenOrAHistoryPageIsShown() = historyTest { h ->
        val shown = h.rig.scope.launch { h.flow.followWhileShown() }
        h.settle()
        assertEquals(0, h.storage.following)
        h.rig.begin()
        h.settle()
        assertEquals(0, h.storage.following)
        h.rig.add("an invented worry")
        h.rig.flow.back(h.rig.w.at)
        h.settle()
        assertEquals(1, h.storage.following)
        h.flow.showList()
        h.settle()
        assertEquals(1, h.storage.following)
        h.rig.flow.continueDraft(h.rig.state.writing!!.session.id)
        h.settle()
        assertEquals(Screen.WRITING, h.rig.state.screen)
        assertEquals(1, h.storage.following)
        h.flow.back(h.at)
        h.settle()
        assertEquals(0, h.storage.following)
        h.rig.flow.back(h.rig.w.at)
        h.settle()
        assertEquals(1, h.storage.following)
        shown.cancel()
        h.settle()
        assertEquals(0, h.storage.following)
    }

    @Test
    fun thereAreSessionsOnceOneIsFinishedReadableOrNot() = historyTest { h ->
        assertFalse(h.state.hasSessions)
        h.showList()
        assertFalse(h.state.hasSessions)
        h.storage.show(listOf(HistoryEntry.Unreadable("broken", Instant.parse("2026-12-10T10:00:00Z"))))
        h.settle()
        assertTrue(h.state.hasSessions)
    }

    @Test
    fun thereAreNoneOnlyOnceAListWithNoneWasRead() = historyTest { h ->
        assertFalse(h.state.hasNone)
        h.showList()
        assertTrue(h.state.hasNone)
        assertFalse(h.state.copy(listFailed = true).hasNone)
        h.storage.show(listOf(HistoryEntry.Unreadable("broken", Instant.parse("2026-12-10T10:00:00Z"))))
        h.settle()
        assertFalse(h.state.hasNone)
    }

    @Test
    fun theUnfinishedSessionCanBeSharedOnceThereIsSomethingInIt() = historyTest { h ->
        assertFalse(h.rig.state.canShare)
        h.rig.begin()
        assertFalse(h.rig.state.canShare)
        h.rig.add("an invented worry")
        assertTrue(h.rig.state.canShare)
        assertFalse(h.rig.state.copy(underway = Underway.entries.first()).canShare)
    }

    @Test
    fun aTapOnPastSessionsWhileASessionStartsDoesNothing() = historyTest { h ->
        h.rig.load()
        h.rig.flow.start(Mode.FULL)
        assertEquals(Underway.STARTING, h.rig.state.underway)
        h.flow.showList()
        assertNull(h.state.page)
        h.settle()
        assertEquals(Screen.WRITING, h.rig.state.screen)
        h.flow.showList()
        assertNull(h.state.page)
    }

    @Test
    fun aWindowThatClosesDoesNotEndItForAnother() = historyTest { h ->
        val one = h.rig.scope.launch { h.flow.followWhileShown() }
        val other = h.rig.scope.launch { h.flow.followWhileShown() }
        h.rig.load()
        h.flow.showList()
        h.settle()
        assertEquals(1, h.storage.following)
        one.cancel()
        h.settle()
        assertEquals(1, h.storage.following)
        other.cancel()
        h.settle()
        assertEquals(0, h.storage.following)
    }

    @Test
    fun theListFollowsWhatTheStoreSaysAfterwards() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.show(listOf(finished("a"), finished("b", daysAgo = 40)))
        h.settle()
        assertEquals(listOf(Month.DECEMBER, Month.OCTOBER), h.state.months!!.map { it.month })
    }

    @Test
    fun aListThatEndedWithAnErrorIsNotFollowedAgainByItself() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.OTHER)
        h.settle()
        assertTrue(h.state.listFailed)
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        assertEquals(1, h.storage.follows)
        h.storage.show(listOf(finished("a")))
        h.flow.watch(false)
        h.flow.watch(true)
        h.settle()
        assertEquals(1, h.storage.follows)
        assertEquals(0, h.storage.following)
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
    }

    @Test
    fun goingBackToTheStartScreenReadsAFailedListAgain() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.OTHER)
        h.settle()
        h.storage.show(listOf(finished("a"), finished("b")))
        h.flow.back(h.at)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertFalse(h.state.listFailed)
        assertEquals(2, h.state.months!!.sumOf { it.rows.size })
    }

    @Test
    fun comingBackToTheAppOnTheStartScreenReadsAFailedListAgainOnce() = historyTest { h ->
        h.rig.load()
        h.storage.end(Kind.OTHER)
        h.flow.watch(true)
        h.settle()
        h.flow.watch(true)
        h.settle()
        assertEquals(1, h.storage.follows)
        assertTrue(h.state.listFailed)
        h.storage.show(listOf(finished("a")))
        h.flow.watch(false)
        h.flow.watch(true)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertEquals(1, h.storage.following)
        assertEquals(1, h.state.months!!.size)
    }

    @Test
    fun aDamagedFileReadAgainByTheStartScreenIsStillDamaged() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.DAMAGED)
        h.settle()
        h.flow.back(h.at)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertEquals(0, h.storage.following)
        h.flow.showList()
        assertEquals(HistoryMessage.DAMAGED, h.state.message)
        assertEquals(Message.DAMAGED, h.rig.state.message)
    }

    @Test
    fun tryAgainFollowsItAgainAndTheMessageGoes() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.OTHER)
        h.settle()
        h.storage.show(listOf(finished("a"), finished("b")))
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertNull(h.state.message)
        assertEquals(2, h.state.months!!.sumOf { it.rows.size })
    }

    @Test
    fun tryAgainThatFailsAgainShowsTheMessageAgainAndStops() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.OTHER)
        h.settle()
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_OPEN)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertEquals(HistoryMessage.CANNOT_OPEN, h.state.message)
        h.settle()
        assertEquals(2, h.storage.follows)
    }

    @Test
    fun aMessageForAnotherMessageIsNotTriedAgain() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.OTHER)
        h.settle()
        h.flow.tryAgain(h.at, HistoryMessage.CANNOT_DELETE)
        h.settle()
        assertEquals(1, h.storage.follows)
    }

    @Test
    fun aNewFileFollowsItAgainWhateverTheDamageWas() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.DAMAGED)
        h.settle()
        assertEquals(HistoryMessage.DAMAGED, h.state.message)
        assertEquals(Message.DAMAGED, h.rig.state.message)
        h.rig.flow.startNewFile(null)
        h.rig.flow.reply(h.rig.state.ask!!, yes = true)
        h.storage.show(emptyList())
        h.settle()
        assertEquals(1, h.rig.storage.asides)
        assertEquals(2, h.storage.follows)
        assertNull(h.state.message)
        assertEquals(emptyList(), h.state.months)
    }

    @Test
    fun aNewFileWhileNotWatchingIsFollowedWhenWatchingStarts() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.DAMAGED)
        h.settle()
        h.flow.watch(false)
        h.rig.flow.startNewFile(null)
        h.rig.flow.reply(h.rig.state.ask!!, yes = true)
        h.storage.show(listOf(finished("a")))
        h.settle()
        assertEquals(1, h.storage.follows)
        h.flow.watch(true)
        h.settle()
        assertEquals(2, h.storage.follows)
        assertNull(h.state.message)
    }

    @Test
    fun aListThatEndsAfterANewerFileIsNotFollowedAgainByAnythingButTryAgain() = historyTest { h ->
        h.showList(finished("a"))
        h.storage.end(Kind.NEWER)
        h.settle()
        assertEquals(HistoryMessage.NEWER, h.state.message)
        h.flow.tryAgain(h.at, HistoryMessage.NEWER)
        h.settle()
        assertEquals(1, h.storage.follows)
    }

    @Test
    fun theWordsOfASessionHeldAreUntouchedByWhatTheListFinds() = historyTest { h ->
        h.rig.storage.disk = newSession().withFragment(Question.ANXIOUS, "an invented worry").first
        h.showList(finished("a"))
        val held = h.rig.session
        h.storage.end(Kind.DAMAGED)
        h.settle()
        assertEquals(held, h.rig.session)
        assertNotNull(h.rig.state.writing)
        assertEquals(Message.DAMAGED_OPEN, h.rig.state.message)
        assertEquals(HistoryMessage.DAMAGED, h.state.message)
    }
}
