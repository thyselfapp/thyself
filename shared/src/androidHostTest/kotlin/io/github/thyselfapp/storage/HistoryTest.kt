@file:Suppress("MagicNumber", "InjectDispatcher")

package io.github.thyselfapp.storage

import io.github.thyselfapp.session.Mode
import io.github.thyselfapp.session.newSession
import io.github.thyselfapp.session.startSession
import io.github.thyselfapp.session.texts
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class HistoryTest : StoreTest() {
    @Test
    fun historyIsFinishedSessionsByDateThenStartNewestFirstWithTheirOwnOffsets() {
        fun make(at: String, hours: Int) = startSession(texts, Mode.SHORT, Instant.parse(at), UtcOffset(hours = hours))
        val sameDayLater = make("2026-12-07T10:00:00Z", 0)
        val sameDayEarlier = make("2026-12-07T09:00:00Z", 0)
        val nextDayByOffset = make("2026-12-07T20:00:00Z", 13)
        val earlierDayByOffset = make("2026-12-08T02:00:00Z", -5)
        val store = store()
        for (s in listOf(sameDayEarlier, earlierDayByOffset, nextDayByOffset, sameDayLater)) {
            run { store.start(s) }
            run { store.save(s.finished()) }
        }
        run { store.start(newSession()) }
        val history = run { store.history().first() }
        assertEquals(
            listOf(nextDayByOffset, earlierDayByOffset, sameDayLater, sameDayEarlier).map { it.id },
            history.map { it.id },
        )
        val first = assertIs<HistoryEntry.Finished>(history.first())
        assertEquals(LocalDate(2026, 12, 8), first.date)
        assertEquals(UtcOffset(hours = 13), first.offset)
        assertEquals(Mode.SHORT, first.mode)
    }

    @Test
    fun historyFollowsChangesAndEndsWhenAnotherCallFindsDamage() = runBlocking {
        val store = store()
        val seen = Channel<List<String>>(Channel.UNLIMITED)
        val end = async(Dispatchers.IO) {
            runCatching { store.history().collect { list -> seen.send(list.map { it.id }) } }.exceptionOrNull()
        }
        withTimeout(10.seconds) {
            assertEquals(emptyList(), seen.receive())
            val s = newSession()
            store.start(s)
            store.save(s.finished())
            while (seen.receive() != listOf(s.id)) Unit
            file.writeBytes(file.readBytes().also { for (i in 4096 until it.size) it[i] = 0x7f })
            assertFailsWith<StorageException> { store.session(s.id) }
            assertEquals(Kind.DAMAGED, assertIs<StorageException>(end.await()).kind)
            store.setAside()
            assertEquals(emptyList(), store.history().first())
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun historyAskedForWhileAFileIsBeingSetAsideFollowsTheNewOne() = runTest {
        file.writeBytes(ByteArray(300) { 7 })
        val store = storeOn(StandardTestDispatcher(testScheduler))
        assertFailsWith<StorageException> { store.draft() }
        val seen = mutableListOf<List<HistoryEntry>>()
        launch { store.setAside() }
        val following = launch { store.history().collect { seen += it } }
        runCurrent()
        assertTrue(following.isActive)
        assertEquals(listOf(emptyList()), seen)
        following.cancel()
    }

    @Test
    fun finishedBetweenGivesWholeSessionsByTheirOwnDates() {
        val inside = rich(offset = UtcOffset(hours = 13)).withId("in").finished()
        val outside = rich(offset = UtcOffset.ZERO).withId("out").finished()
        val store = store()
        run { store.start(inside.copy(finishedAt = null)) }
        run { store.save(inside) }
        run { store.start(outside.copy(finishedAt = null)) }
        run { store.save(outside) }
        // t0 is 2026-12-08 07:12 UTC: that's the 8th at +13 and the 8th at UTC, so move the second one.
        val earlier = outside.copy(startedAt = Instant.parse("2026-12-07T23:00:00Z"))
        sql("UPDATE session SET startedAtMillis = ? WHERE id = 'out'", earlier.startedAt.toEpochMilliseconds())
        val export = run { store.finishedBetween(LocalDate(2026, 12, 8), LocalDate(2026, 12, 8)) }
        assertEquals(listOf(inside), export.sessions)
        assertEquals(emptyList(), export.unreadable)
        assertEquals(
            listOf("in", "out"),
            run { store.finishedBetween(LocalDate(2026, 12, 7), LocalDate(2026, 12, 8)) }.sessions.map { it.id },
        )
    }
}
