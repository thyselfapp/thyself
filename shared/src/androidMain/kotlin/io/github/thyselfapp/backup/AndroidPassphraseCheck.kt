package io.github.thyselfapp.backup

import me.gosimple.nbvcxz.Nbvcxz
import me.gosimple.nbvcxz.resources.ConfigurationBuilder
import me.gosimple.nbvcxz.resources.Dictionary
import java.math.BigDecimal
import java.util.Locale

/**
 * With nbvcxz, which knows common passwords, words and names, and patterns such as dates and keyboard rows. Its word
 * lists stay in memory once it's been used. Its result, which holds the passphrase, isn't kept.
 *
 * If it can't read one of its lists to the end, it says nothing and goes on with what it has, and common passwords
 * would then count as hard to guess. So nothing is judged unless every list is whole.
 */
class AndroidPassphraseCheck internal constructor(lists: () -> List<Dictionary>) : PassphraseCheck {
    constructor() : this(ConfigurationBuilder::getDefaultDictionaries)

    // Made with the first passphrase, because it reads the word lists.
    private val estimator by lazy {
        val read = lists()
        check(read.associate { it.dictionaryName to it.dictonary.size } == WHOLE) { "A word list isn't whole" }
        Nbvcxz(
            ConfigurationBuilder()
                // Only its advice, which isn't shown, depends on the language.
                .setLocale(Locale.ENGLISH)
                .setDictionaries(read)
                .setCombinationAlgorithmTimeout(TIME_LIMIT_MILLIS)
                .createConfiguration(),
        )
    }

    override fun hardToGuess(passphrase: String): Boolean =
        passphrase.isNotEmpty() && estimator.estimate(passphrase.take(LONGEST)).guesses >= ENOUGH

    private companion object {
        /** How many words each list of version 1.5.1 has. */
        val WHOLE = mapOf(
            "passwords" to 100_002,
            "male_names" to 1_004,
            "female_names" to 3_815,
            "surnames" to 40_583,
            "english" to 18_091,
            "eff_large" to 7_776,
        )

        /** The time it takes grows fast with the length. */
        const val LONGEST = 100

        /** It settles for a worse guess after this long. Its own half second could be too short on a slow phone. */
        const val TIME_LIMIT_MILLIS = 5_000L

        /** 10^14 guesses. Of random words, four with spaces between them reach it, and three hardly ever. */
        val ENOUGH: BigDecimal = BigDecimal.TEN.pow(14)
    }
}
