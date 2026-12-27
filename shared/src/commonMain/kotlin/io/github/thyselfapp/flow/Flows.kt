package io.github.thyselfapp.flow

import io.github.thyselfapp.lock.AppLock

/** The four flows the screens draw, and the lock in front of them. */
class Flows(
    val session: SessionFlow,
    val history: HistoryFlow,
    val backup: BackupFlow,
    val settings: SettingsFlow,
    val lock: AppLock,
)
