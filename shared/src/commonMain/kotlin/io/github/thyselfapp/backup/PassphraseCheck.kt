package io.github.thyselfapp.backup

/** Whether a new passphrase is hard enough to guess. An estimate, made on the phone. Not for the main thread. */
fun interface PassphraseCheck {
    /** [passphrase] is in NFC. Anything thrown means it couldn't be checked, and what it says may quote it. */
    fun hardToGuess(passphrase: String): Boolean
}
