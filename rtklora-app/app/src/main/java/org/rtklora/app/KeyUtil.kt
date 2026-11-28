package org.rtklora.app

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Same derivation as firmware link.cpp:
 * key = PBKDF2-HMAC-SHA256(passphrase, "rtklora/link/v2", 4096 iterations, 32 bytes),
 * fingerprint = first 4 bytes of SHA-256(key).
 */
object KeyUtil {
    private const val SALT = "rtklora/link/v2"
    private const val ITERATIONS = 4096

    fun fingerprint(pass: String): String {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(pass.toCharArray(), SALT.toByteArray(), ITERATIONS, 256)
        val key = factory.generateSecret(spec).encoded
        val h = MessageDigest.getInstance("SHA-256").digest(key)
        return "%02x%02x-%02x%02x".format(h[0], h[1], h[2], h[3])
    }

    fun random(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
