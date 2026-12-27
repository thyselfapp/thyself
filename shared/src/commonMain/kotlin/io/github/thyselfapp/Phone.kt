package io.github.thyselfapp

import io.github.thyselfapp.export.ExportSink
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.lock.Asker

/**
 * What the screens need from the phone. All but [version], the app's own, belongs to the activity on screen and goes
 * along with a tap: [asker] with one that needs the PIN or fingerprint, [sink] with one that sends something, and
 * [files] with one that needs a file.
 */
class Phone(val asker: Asker, val sink: ExportSink, val files: BackupFiles, val version: String)
