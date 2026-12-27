package io.github.thyselfapp.backup

import me.gosimple.nbvcxz.resources.ConfigurationBuilder
import me.gosimple.nbvcxz.resources.Dictionary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

@Suppress("MagicNumber") // Lengths that only this uses.
class PassphraseCheckTest {
    private val check = AndroidPassphraseCheck()

    // From the EFF's long word list, which the check knows.
    private val words = listOf(
        "sandbox", "trapdoor", "gravel", "mumble", "abdomen", "bakery", "cactus", "daylight", "eclipse", "footpath",
        "goldfish", "hardwood", "icing", "jigsaw", "kindling", "landlord", "mammal", "nuptials", "outpost", "pebble",
    )

    @Test
    fun commonOnesAndPatternsAreRefused() {
        val easy = listOf(
            "",
            " ",
            "password1234",
            "iloveyou2026!",
            "correct horse battery staple",
            "qwertyuiop[]",
            "1234567890123456",
            "a".repeat(40),
            "Liverpool1892",
            "08/12/2026",
        )
        for (passphrase in easy) assertEquals(false, check.hardToGuess(passphrase), passphrase)
    }

    /** The library doesn't say so itself. That the other tests here get an answer shows that all of them are whole. */
    @Test
    fun nothingIsJudgedWithoutEveryWordOfEveryList() {
        val lists = ConfigurationBuilder.getDefaultDictionaries()
        assertEquals(6, lists.size)
        for (cut in lists) {
            val words = cut.dictonary.entries.drop(1).associate { it.key to it.value }
            val without = lists.map { if (it === cut) Dictionary(cut.dictionaryName, words, false) else it }
            assertFailsWith<IllegalStateException> { AndroidPassphraseCheck { without }.hardToGuess("password1234") }
            assertFailsWith<IllegalStateException> {
                AndroidPassphraseCheck { lists - cut }.hardToGuess("password1234")
            }
        }
    }

    @Test
    fun threeRandomWordsAreRefusedAndFourPass() {
        for (i in words.indices step 4) {
            val four = words.subList(i, i + 4)
            assertEquals(false, check.hardToGuess(four.take(3).joinToString(" ")), "$four without the last")
            assertEquals(true, check.hardToGuess(four.joinToString(" ")), "$four")
        }
    }

    @Test
    fun aLongOneIsAnsweredInTime() {
        val long = words.joinToString(" ").repeat(10).take(1_000)
        check.hardToGuess("warm up")
        var hard = false
        // The library's own limit, and what it does besides.
        assertTrue(measureTime { hard = check.hardToGuess(long) } < 10.seconds)
        assertTrue(hard)
    }
}
