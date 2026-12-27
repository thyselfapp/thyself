package io.github.thyselfapp.backup

import kotlin.test.Test
import kotlin.test.assertEquals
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

    /** One from each list the library brings: if one of them isn't read whole, these are taken for random letters. */
    @Test
    fun aWordFromEachListIsKnown() {
        val oneEach = listOf("maurolarastefy", "Bartholomew Bartholomew", "understandable", "Featherstonehaugh")
        for (passphrase in oneEach) assertEquals(false, check.hardToGuess(passphrase), passphrase)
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
