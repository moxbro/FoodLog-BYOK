package de.mox.foodlog.data.sync

import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for cloud sync. The web page implements exactly the same scheme with WebCrypto:
 *
 *  - key = PBKDF2-HMAC-SHA256(NFKC(passphrase) as UTF-8, salt, iterations) -> 32 bytes
 *  - each document: AES-256-GCM, random 12 byte IV, additional data = "<kind>:<documentId>"
 *  - IV and ciphertext (including the 16 byte tag) are stored as standard Base64
 */
object SyncCrypto {
    const val ITERATIONS = 600_000
    /** Shortest passphrase accepted when one is first set (an existing shorter one still unlocks). */
    const val MIN_PASSPHRASE = 12
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 5_000_000

    /** The cloud copy names the number of rounds; refuse values that would weaken the key or stall the unlock. */
    fun iterationsOk(n: Int) = n in MIN_ITERATIONS..MAX_ITERATIONS
    const val VERIFIER_PLAINTEXT = "foodlog-ok"
    const val VERIFIER_AAD = "verifier"
    const val SETTINGS_AAD = "settings"
    const val FREQUENT_AAD = "frequent"
    const val BURN_AAD = "burn"
    const val ASK_AAD = "ask"
    const val GOALS_AAD = "goals"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun entryAad(uuid: String) = "entry:$uuid"

    fun newSalt(): ByteArray = ByteArray(16).also(random::nextBytes)

    /** PBKDF2-HMAC-SHA256 with a single 32 byte output block; written out so the UTF-8 handling is byte-exact. */
    fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val password = Normalizer.normalize(passphrase, Normalizer.Form.NFKC).toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val result = u.copyOf()
        for (i in 1 until iterations) {
            u = mac.doFinal(u)
            for (j in result.indices) result[j] = (result[j].toInt() xor u[j].toInt()).toByte()
        }
        return result
    }

    class Sealed(val iv: String, val ct: String)

    fun encrypt(key: ByteArray, aad: String, plaintext: ByteArray): Sealed {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return Sealed(b64(iv), b64(cipher.doFinal(plaintext)))
    }

    /** Throws if the key is wrong or the document was tampered with or moved to another id. */
    fun decrypt(key: ByteArray, aad: String, iv: String, ct: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, unb64(iv)))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(unb64(ct))
    }

    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)
}
