package de.mox.foodlog

import de.mox.foodlog.data.sync.SyncCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncHardeningTest {
    @Test fun iterationCountFromTheCloudMustBeInsideTheLimits() {
        assertTrue(SyncCrypto.iterationsOk(SyncCrypto.ITERATIONS))
        assertTrue(SyncCrypto.iterationsOk(100_000))
        assertFalse(SyncCrypto.iterationsOk(1))
        assertFalse(SyncCrypto.iterationsOk(99_999))
        assertFalse(SyncCrypto.iterationsOk(Int.MAX_VALUE))
        assertFalse(SyncCrypto.iterationsOk(-5))
    }

    @Test fun newPassphrasesNeedTwelveCharacters() {
        assertEquals(12, SyncCrypto.MIN_PASSPHRASE)
    }

    @Test fun aMovedDocumentDoesNotDecrypt() {
        val key = ByteArray(32) { it.toByte() }
        val sealed = SyncCrypto.encrypt(key, SyncCrypto.entryAad("a"), "hello".toByteArray())
        assertEquals("hello", String(SyncCrypto.decrypt(key, SyncCrypto.entryAad("a"), sealed.iv, sealed.ct)))
        val moved = runCatching { SyncCrypto.decrypt(key, SyncCrypto.entryAad("b"), sealed.iv, sealed.ct) }
        assertTrue(moved.isFailure)
    }
}
