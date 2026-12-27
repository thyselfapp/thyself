package io.github.thyselfapp.storage

import io.github.thyselfapp.db.SessionQueries
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.StorageException.Kind

// What backing up and restoring need of the store. Restoring only ever inserts.

/** What the database has of a session with some ID. [DIFFERENT] is also one there that can't be read. */
enum class Presence { ABSENT, SAME, DIFFERENT }

/** By ID, and whether there's an unfinished session, readable or not. */
data class Comparison(val presence: Map<String, Presence>, val hasUnfinished: Boolean)

/** Every finished session, newest first, and the IDs of those that can't be read. */
suspend fun SessionStore.allFinished(): Export = inTransaction { finished { true } }

/** How [sessions] compare with what's here. One at a time, so that the database's are never all in memory. */
suspend fun SessionStore.compare(sessions: List<Session>): Comparison = inTransaction {
    Comparison(sessions.associate { it.id to presence(it) }, draftId().executeAsOneOrNull() != null)
}

/**
 * Adds those whose ID isn't here, and an unfinished one only if there's none here. A row that's there stays exactly as
 * it is. All of them are added or, if anything fails, none is. Gives the IDs of those added.
 */
suspend fun SessionStore.add(sessions: List<Session>): List<String> = inTransaction {
    val added = mutableListOf<String>()
    for (session in sessions) {
        val known = selectRow(session.id).executeAsOneOrNull() != null
        val second = session.finishedAt == null && draftId().executeAsOneOrNull() != null
        if (!known && !second) {
            insertSession(session.toRow())
            added += session.id
        }
    }
    added
}

private fun SessionQueries.presence(session: Session): Presence = try {
    when (read(session.id)) {
        null -> Presence.ABSENT
        session -> Presence.SAME
        else -> Presence.DIFFERENT
    }
} catch (e: StorageException) {
    if (e.kind != Kind.UNREADABLE) throw e
    Presence.DIFFERENT
}
