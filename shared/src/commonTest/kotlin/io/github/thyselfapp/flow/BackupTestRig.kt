package io.github.thyselfapp.flow

import io.github.thyselfapp.backup.BackupCipher
import io.github.thyselfapp.session.Session
import io.github.thyselfapp.storage.Comparison
import io.github.thyselfapp.storage.Export
import io.github.thyselfapp.storage.Presence
import io.github.thyselfapp.storage.StorageException
import io.github.thyselfapp.storage.StorageException.Kind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.time.Duration.Companion.seconds

internal const val HARD = "four invented random words"

/** No cryptography at all, but it tells another passphrase and a changed file as the real one does. */
internal object FakeCipher : BackupCipher {
    override fun normalise(text: String) = text.replace("e\u0301", "\u00E9")

    override fun randomBytes(size: Int) = ByteArray(size) { it.toByte() }

    override fun key(password: CharArray, salt: ByteArray, iterations: Int) =
        password.concatToString().encodeToByteArray()

    private fun tag(key: ByteArray, plain: ByteArray) =
        (key.contentHashCode() * 31 + plain.contentHashCode()).toString().padStart(16).encodeToByteArray()

    override fun encrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, plain: ByteArray) =
        plain + tag(key, plain)

    override fun decrypt(key: ByteArray, nonce: ByteArray, alsoChecked: ByteArray, encrypted: ByteArray): ByteArray? {
        val plain = encrypted.copyOf(encrypted.size - 16)
        return plain.takeIf { (plain + tag(key, plain)).contentEquals(encrypted) }
    }
}

/** [FakeCipher], until it's [broken]. */
internal class BreakingCipher : BackupCipher by FakeCipher {
    var broken = false
    var keys = 0

    override fun key(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        keys++
        if (broken) throw NotImplementedError(INVENTED)
        return FakeCipher.key(password, salt, iterations)
    }
}

/** Holds calls until they're released, and makes them fail. */
internal open class Holdable {
    private val failures = mutableMapOf<String, Throwable>()
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    val calls = mutableListOf<String>()

    fun fail(op: String, error: Throwable?) {
        if (error == null) failures.remove(op) else failures[op] = error
    }

    fun fail(op: String, kind: Kind) = fail(op, StorageException(kind))

    fun hold(op: String) {
        gates[op] = CompletableDeferred()
    }

    fun release(op: String) {
        gates.remove(op)?.complete(Unit)
    }

    protected suspend fun <T> op(name: String, body: () -> T): T {
        calls += name
        gates[name]?.await()
        failures[name]?.let { throw it }
        return body()
    }
}

/** The database, with the rules of the real one's `add`. */
internal class FakeBackupStorage(private val drafts: FakeFlowStorage) :
    Holdable(),
    BackupStorage {
    val sessions = mutableMapOf<String, Session>()
    val unreadable = mutableSetOf<String>()
    private val hasUnfinished get() = drafts.unreadable != null || drafts.disk?.let { it.finishedAt == null } == true

    // What was there when it was asked, also if the answer is held.
    override suspend fun allFinished(): Export {
        val then = Export(sessions.values.toList(), unreadable.toList())
        return op("allFinished") { then }
    }

    private fun presence(session: Session) = when {
        session.id in unreadable || session.id == drafts.unreadable -> Presence.DIFFERENT

        else -> when (sessions[session.id] ?: drafts.disk?.takeIf { it.id == session.id }) {
            null -> Presence.ABSENT
            session -> Presence.SAME
            else -> Presence.DIFFERENT
        }
    }

    override suspend fun compare(sessions: List<Session>) =
        op("compare") { Comparison(sessions.associate { it.id to presence(it) }, hasUnfinished) }

    override suspend fun add(sessions: List<Session>) = op("add") {
        val new = sessions.filter { presence(it) == Presence.ABSENT && (it.finishedAt != null || !hasUnfinished) }
        for (s in new) if (s.finishedAt == null) drafts.disk = s else this.sessions[s.id] = s
        new.map { it.id }
    }
}

/** The pickers, which only say that they opened. */
internal class FakeBackupFiles :
    Holdable(),
    BackupFiles {
    var opens = true
    val names = mutableListOf<String>()

    override suspend fun chooseNew(name: String) = op("chooseNew") {
        names += name
        opens
    }

    override suspend fun chooseExisting() = op("chooseExisting") { opens }
}

/** One file, with the rules the real one has. */
internal class FakeFile(var bytes: ByteArray = ByteArray(0)) :
    Holdable(),
    PickedFile {
    var tooBig = false

    override suspend fun save(bytes: ByteArray) = op("save") {
        if (this.bytes.isNotEmpty()) return@op FileSaved.NOT_EMPTY
        this.bytes = bytes
        FileSaved.SAVED
    }

    override suspend fun read() = op("read") { if (tooBig) FileRead.TooBig else FileRead.Whole(bytes) }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class BackupRig(private val test: TestScope) {
    val rig = Rig(test)
    val storage = FakeBackupStorage(rig.storage)
    val files = FakeBackupFiles()
    val cipher = BreakingCipher()

    /** What the check was asked, and what it says. */
    val checked = mutableListOf<String>()
    var check: (String) -> Boolean = { it.length > 12 }
    val flow = BackupFlow(storage, rig.flow, cipher, {
        checked += it
        check(it)
    }, { LocalDate(2026, 12, 8) }, rig.scope)
    val state get() = flow.state.value
    val at get() = checkNotNull(state.at)

    /** Long enough for a passphrase to be checked. */
    fun settle() = test.advanceTimeBy(1.seconds)

    fun showBackup() {
        rig.load()
        flow.show()
    }

    fun showSaving(vararg sessions: Session) {
        for (s in sessions) storage.sessions[s.id] = s
        showBackup()
        flow.showSaving(at)
    }

    fun type(first: String = HARD, second: String = first) {
        flow.passphraseTyped(at, first, second)
        settle()
    }

    fun save(first: String = HARD, second: String = first) {
        flow.save(at, first, second, files)
        settle()
    }

    /** From the page for saving to the file. */
    fun saveTo(file: FakeFile) {
        type()
        save()
        flow.newPicked(file)
        settle()
    }

    /** From the first page to the one for the file's passphrase. */
    fun pick(file: FakeFile) {
        flow.restore(at, files)
        settle()
        flow.existingPicked(file)
        settle()
    }

    fun open(passphrase: String = HARD) {
        flow.open(at, passphrase)
        settle()
    }

    fun add() {
        flow.add(at)
        settle()
    }
}

/** A backup of [sessions], with [HARD] as its passphrase. */
internal fun backupOf(vararg sessions: Session) =
    FakeFile(checkNotNull(io.github.thyselfapp.backup.writeBackup(sessions.toList(), HARD, FakeCipher)))

internal fun unfinished(id: String, text: String = "an invented hope") = stored(id, text).copy(finishedAt = null)

internal fun backupTest(body: suspend TestScope.(BackupRig) -> Unit) = runTest {
    val b = BackupRig(this)
    body(b)
    b.rig.scope.coroutineContext[Job]!!.cancel()
}
