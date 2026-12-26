package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.Export
import io.github.thyselfapp.storage.HistoryEntry
import io.github.thyselfapp.storage.SessionStore
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/** What [HistoryFlow] needs of the store, so that tests can hold a call, make it fail or end the list. */
internal interface HistoryStorage {
    fun history(): Flow<List<HistoryEntry>>

    suspend fun session(id: String): Session?

    suspend fun finishedBetween(from: LocalDate, to: LocalDate): Export

    suspend fun delete(id: String)
}

internal fun SessionStore.forHistory(): HistoryStorage {
    val store = this
    return object : HistoryStorage {
        override fun history() = store.history()

        override suspend fun session(id: String) = store.session(id)

        override suspend fun finishedBetween(from: LocalDate, to: LocalDate) = store.finishedBetween(from, to)

        override suspend fun delete(id: String) {
            store.delete(id)
        }
    }
}
