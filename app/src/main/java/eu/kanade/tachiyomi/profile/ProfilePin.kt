package eu.kanade.tachiyomi.profile

// KMK -->
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal object ProfilePin {
    fun create(pin: String): String {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val encoder = Base64.getEncoder()
        return "${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(pin, salt))}"
    }

    fun matches(pin: String, verifier: String): Boolean {
        val (salt, hash) = verifier.split(':', limit = 2)
        val decoder = Base64.getDecoder()
        return MessageDigest.isEqual(decoder.decode(hash), derive(pin, decoder.decode(salt)))
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 100_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
// KMK <--
