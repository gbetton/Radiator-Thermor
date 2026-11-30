package com.thermor.radiator.core.security

import java.security.GeneralSecurityException

/** Encrypts short strings, such as passwords, before they are stored on the device. */
interface StringCipher {
    fun encrypt(plaintext: String): String

    /** @throws GeneralSecurityException if [ciphertext] was not produced by this cipher's key. */
    fun decrypt(ciphertext: String): String
}
