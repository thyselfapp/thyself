package io.github.thyselfapp.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the user writes must not reach Android's saved state, another window or a log. The sources of the app
 * (the components, every screen, and the activity) may not use what would take it there.
 */
class NoSavedStateTest {
    private val banned =
        listOf(
            "rememberSaveable" to Regex("""\brememberSaveable\w*"""),
            "rememberSerializable" to Regex("""\brememberSerializable\b"""),
            "SaveableState" to Regex("""\bSaveableState\w*"""),
            "a View" to Regex("""\b(AndroidView|EditText|ComposeView)\b"""),
            "a log" to Regex("""\b(println|print|Log\.\w+|printStackTrace)\s*\("""),
            "rememberTextFieldState" to Regex("""\brememberTextFieldState\b"""),
            "Saver" to Regex("""\b(Saver|listSaver|mapSaver|autoSaver)\b"""),
            "SavedStateHandle" to Regex("""\bSavedStateHandle\b"""),
            "onSaveInstanceState" to Regex("""\bonSaveInstanceState\b"""),
            "Dialog(" to Regex("""\b\w*Dialog\s*[({]"""),
            "Popup(" to Regex("""\b\w*Popup\s*[({]"""),
        )

    /**
     * What takes the user's words out of the app, or handles a passphrase, the settings or the hiding, and the only
     * files that may use it.
     */
    private val onlyIn =
        listOf(
            "ACTION_SEND",
            "createChooser",
            "ShareCompat",
            "EXTRA_TEXT",
            "EXTRA_STREAM",
            "ClipboardManager",
            "setPrimaryClip",
            "LocalClipboard",
            "LocalClipboardManager",
            "ClipEntry",
        ).associateWith { setOf("AndroidExportSink.kt") } +
            ("FileProvider" to setOf("AndroidExportSink.kt", "ExportFileProvider.kt")) +
            listOf(
                "ACTION_CREATE_DOCUMENT",
                "ACTION_OPEN_DOCUMENT",
                "ActivityResultContracts",
                "CreateDocument",
                "OpenDocument",
                "openOutputStream",
                "openInputStream",
                "openFileDescriptor",
            ).associateWith { setOf("AndroidBackupFiles.kt") } +
            listOf("SharedPreferences", "getSharedPreferences").associateWith { setOf("AndroidSettingsStore.kt") } +
            listOf("FLAG_SECURE", "clearFlags").associateWith { setOf("MainActivity.kt") } +
            listOf("androidx.biometric", "KeyguardManager").associateWith { setOf("AndroidLock.kt") } +
            listOf("LocalUriHandler", "openUri", "ACTION_VIEW").associateWith { setOf("AboutScreen.kt") } +
            // Deprecated.
            ("createConfirmDeviceCredentialIntent" to emptySet()) +
            ("javax.crypto" to setOf("AndroidBackupCipher.kt")) +
            ("me.gosimple" to setOf("AndroidPassphraseCheck.kt"))

    private fun root(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        return checkNotNull(dir) { "No project root above ${File("").absolutePath}" }
    }

    private fun sources(): List<File> {
        val root = root()
        val dirs =
            listOf("commonMain", "androidMain", "iosMain").map { File(root, "shared/src/$it/kotlin") } +
                File(root, "androidApp/src/main")
        return dirs.filter {
            it.isDirectory
        }.flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    /** The code without its comments, so a note saying what's not done doesn't count as doing it. */
    internal fun withoutComments(text: String): String =
        stringOrComment.replace(text) { if (it.value.startsWith("/")) " " else it.value }

    /** Strings and characters too, because a comment can't begin inside one, as in a file type of any kind. */
    private val stringOrComment = listOf(
        "\"\"\"[\\s\\S]*?\"\"\"",
        """"(?:\\.|[^"\\\n])*+"""",
        """'(?:\\.|[^'\\\n])'""",
        """/\*[\s\S]*?\*/""",
        """//[^\n]*""",
    ).joinToString("|").toRegex()

    internal fun findings(name: String, text: String): List<String> {
        val code = withoutComments(text)
        val sending = onlyIn.filter { (word, files) -> name !in files && Regex("\\b$word\\b").containsMatchIn(code) }
        return banned.filter { (_, pattern) -> pattern.containsMatchIn(code) }.map { "$name uses ${it.first}" } +
            sending.map { "$name uses ${it.key}" }
    }

    @Test
    fun noSourceUsesSavedStateOrAnotherWindow() {
        val files = sources()
        assertTrue(files.any { it.path.contains("/ui/") }, "The ui sources weren't found")
        assertEquals(emptyList(), files.flatMap { findings(it.name, it.readText()) })
    }

    @Test
    fun eachRuleSeesItsWord() {
        for (
        (rule, sample) in
        mapOf(
            "rememberSaveable" to "val a = rememberSaveable { 1 }",
            "rememberTextFieldState" to "val a = rememberTextFieldState()",
            "Saver" to "val s = Saver<A, B>(save = x, restore = y)",
            "SavedStateHandle" to "class A(h: SavedStateHandle)",
            "onSaveInstanceState" to "override fun onSaveInstanceState(b: Bundle) {}",
            "Dialog(" to "Dialog(onDismissRequest = {}) {}",
            "Popup(" to "Popup { Text(a) }",
            "rememberSerializable" to "val a = rememberSerializable { b }",
            "SaveableState" to "val a: SaveableStateHolder = b",
            "a View" to "AndroidView(factory = { b })",
            "a log" to "Log.d(tag, text)",
        )
        ) {
            assertEquals(listOf("A.kt uses $rule"), findings("A.kt", sample))
        }
        for ((word, files) in onlyIn) {
            assertEquals(listOf("A.kt uses $word"), findings("A.kt", "val a = x.$word"))
            for (file in files) assertEquals(emptyList(), findings(file, "val a = x.$word"))
        }
        assertEquals(listOf("ExportFileProvider.kt uses EXTRA_TEXT"), findings("ExportFileProvider.kt", "EXTRA_TEXT"))
        for (string in listOf("\"*/*\"", "\"\"\"*/*\"\"\"", "\"\\\"/*\"", "'\"' + \"/*\"", "\"https://a\"")) {
            val found = findings("A.kt", "val a = $string; Log.d(b)\n/** c */")
            assertEquals(listOf("A.kt uses a log"), found, string)
        }
        assertEquals(emptyList(), findings("A.kt", "// rememberSaveable\n/* Dialog( */ val x = DraftSaver()"))
    }
}
