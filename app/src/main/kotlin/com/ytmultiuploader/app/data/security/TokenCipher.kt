package com.ytmultiuploader.app.data.security

/**
 * Abstraction for encrypting/decrypting sensitive OAuth token columns before persisting in Room.
 */
interface TokenCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String
}
