package de.mox.foodlog

import de.mox.foodlog.data.sync.SyncCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncCryptoTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun pbkdf2MatchesKnownVectors() {
        // RFC 7914 / widely published PBKDF2-HMAC-SHA256 vectors ("password" / "salt").
        assertEquals(
            "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
            hex(SyncCrypto.deriveKey("password", "salt".toByteArray(), 1)),
        )
        assertEquals(
            "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
            hex(SyncCrypto.deriveKey("password", "salt".toByteArray(), 2)),
        )
        assertEquals(
            "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
            hex(SyncCrypto.deriveKey("password", "salt".toByteArray(), 4096)),
        )
    }

    @Test
    fun roundTrip() {
        val key = SyncCrypto.deriveKey("correct horse", SyncCrypto.newSalt(), 10)
        val sealed = SyncCrypto.encrypt(key, "entry:abc", "Haferflocken äöü".toByteArray())
        assertArrayEquals(
            "Haferflocken äöü".toByteArray(),
            SyncCrypto.decrypt(key, "entry:abc", sealed.iv, sealed.ct),
        )
    }

    @Test
    fun wrongKeyOrMovedDocumentIsRejected() {
        val salt = SyncCrypto.newSalt()
        val key = SyncCrypto.deriveKey("one", salt, 10)
        val other = SyncCrypto.deriveKey("two", salt, 10)
        val sealed = SyncCrypto.encrypt(key, "entry:abc", "secret".toByteArray())
        assertThrows(Exception::class.java) { SyncCrypto.decrypt(other, "entry:abc", sealed.iv, sealed.ct) }
        assertThrows(Exception::class.java) { SyncCrypto.decrypt(key, "entry:xyz", sealed.iv, sealed.ct) }
    }

    @Test
    fun unicodeNormalisationGivesSameKey() {
        val salt = SyncCrypto.newSalt()
        // "é" as one code point vs. "e" + combining accent.
        assertArrayEquals(
            SyncCrypto.deriveKey("café", salt, 5),
            SyncCrypto.deriveKey("café", salt, 5),
        )
    }

    @Test
    fun decryptsWhatTheWebPageEncrypted() {
        // Produced by the browser code in web/public/app.js (WebCrypto) with the same parameters.
        val key = SyncCrypto.deriveKey("Pässwörd 123", SyncCrypto.unb64("AQIDBAUGBwgJCgsMDQ4PEA=="), 1000)
        val plain = SyncCrypto.decrypt(
            key, "entry:abc-123", "AAMGCQwPEhUYGx4h",
            "HGry/Pbo9KJ1f4cmrZFhP66sKmx97cpgDvYt7fT3pY+HDObpxcZ6yEljNYKi9n9B7ejtw06zhhmDFrRjNS/GBDEeKoQXUtrwyw==",
        )
        assertEquals("""{"v":1,"title":"Skyr mit Haferflocken äöü","items":[]}""", String(plain, Charsets.UTF_8))
    }
}
