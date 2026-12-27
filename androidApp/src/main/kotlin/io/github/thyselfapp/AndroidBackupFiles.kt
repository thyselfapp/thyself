package io.github.thyselfapp

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.thyselfapp.backup.PickedStreams
import io.github.thyselfapp.flow.BackupFiles
import io.github.thyselfapp.flow.BackupFlow
import io.github.thyselfapp.flow.PickedFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Android's file pickers, and the one file picked. This is the only file that touches either. It lives as long as the
 * process, and opens a picker from whichever activity is in front: encrypting takes seconds, and the phone can be
 * turned meanwhile. If the user has left the app, the picker waits until they're back and the app isn't [locked].
 */
class AndroidBackupFiles(
    private val app: Context,
    private val locked: StateFlow<Boolean>,
    private val io: CoroutineDispatcher,
    private val main: CoroutineDispatcher,
) : BackupFiles {
    private class Pickers(val new: ActivityResultLauncher<String>, val existing: ActivityResultLauncher<Array<String>>)

    /** Of the activities in front, the latest last. With two windows side by side that's both of them. */
    private val inFront = MutableStateFlow(emptyList<Pickers>())

    /**
     * For `onCreate`, each time and always in the same order: Android then gives the answer to the new activity, also
     * if the phone was turned or the app was closed behind the picker.
     */
    fun register(activity: ComponentActivity, flow: BackupFlow) {
        val pickers = Pickers(
            activity.registerForActivityResult(CreateDocument("application/json")) { flow.newPicked(it?.let(::file)) },
            activity.registerForActivityResult(OpenDocument()) { flow.existingPicked(it?.let(::file)) },
        )
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                inFront.update { it - pickers + pickers }
            }

            override fun onPause(owner: LifecycleOwner) {
                inFront.update { it - pickers }
            }
        })
    }

    override suspend fun chooseNew(name: String) = open { it.new.launch(name) }

    // Of any type: what keeps a file doesn't always know that this one is JSON.
    override suspend fun chooseExisting() = open { it.existing.launch(arrayOf("*/*")) }

    // Anything thrown, as without any app that has a picker, means that it didn't open.
    private suspend fun open(launch: (Pickers) -> Unit): Boolean = withContext(main) {
        while (true) {
            val pickers = inFront.combine(locked) { front, locked -> front.lastOrNull().takeIf { !locked } }
                .filterNotNull().first()
            // It can have been left, or have locked, between the two lines.
            if (pickers in inFront.value && !locked.value) {
                launch(pickers)
                break
            }
        }
        true
    }

    // "wt" empties the file first, which "w" doesn't everywhere.
    private fun file(address: Uri): PickedFile = PickedStreams(
        io,
        input = { app.contentResolver.openInputStream(address) },
        output = { app.contentResolver.openOutputStream(address, "wt") },
    )
}
