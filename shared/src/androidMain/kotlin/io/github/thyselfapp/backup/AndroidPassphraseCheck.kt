package io.github.thyselfapp.backup

import me.gosimple.nbvcxz.Nbvcxz
import me.gosimple.nbvcxz.resources.ConfigurationBuilder
import java.math.BigDecimal
import java.util.Locale

/**
 * With nbvcxz, which knows common passwords, words and names, and patterns such as dates and keyboard rows. Its word
 * lists stay in memory once it's been used. Its result, which holds the passphrase, isn't kept.
 */
class AndroidPassphraseCheck : PassphraseCheck {
    // Made with the first passphrase, because it reads the word lists.
    private val estimator by lazy {
        Nbvcxz(
            ConfigurationBuilder()
                // Only its advice, which isn't shown, depends on the language.
                .setLocale(Locale.ENGLISH)
                .setCombinationAlgorithmTimeout(TIME_LIMIT_MILLIS)
                .createConfiguration(),
        )
    }

    override fun hardToGuess(passphrase: String): Boolean =
        passphrase.isNotEmpty() && estimator.estimate(passphrase.take(LONGEST)).guesses >= ENOUGH

    private companion object {
        /** The time it takes grows fast with the length. */
        const val LONGEST = 100

        /** It settles for a worse guess after this long. Its own half second could be too short on a slow phone. */
        const val TIME_LIMIT_MILLIS = 5_000L

        /** 10^14 guesses. Of random words, four with spaces between them reach it, and three hardly ever. */
        val ENOUGH: BigDecimal = BigDecimal.TEN.pow(14)
    }
}
