package io.github.thyselfapp.flow

import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.Draft
import io.github.thyselfapp.storage.DraftStorage
import io.github.thyselfapp.storage.SessionStore

/** What [SessionFlow] needs of the store, so that tests can hold a call or make it fail. */
internal interface FlowStorage : DraftStorage {
    suspend fun draft(): Draft?

    suspend fun start(session: Session)

    suspend fun setAside()
}

internal fun SessionStore.forFlow(): FlowStorage {
    val store = this
    return object : FlowStorage {
        override suspend fun draft() = store.draft()

        override suspend fun start(session: Session) {
            store.start(session)
        }

        override suspend fun setAside() = store.setAside()

        override suspend fun save(session: Session) {
            store.save(session)
        }

        override suspend fun delete(id: String) {
            store.delete(id)
        }
    }
}
