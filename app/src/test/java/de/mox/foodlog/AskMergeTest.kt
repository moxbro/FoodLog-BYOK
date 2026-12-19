package de.mox.foodlog

import de.mox.foodlog.ui.today.AskConvWire
import de.mox.foodlog.ui.today.AskConversation
import de.mox.foodlog.ui.today.AskMerge
import de.mox.foodlog.ui.today.AskMessage
import de.mox.foodlog.ui.today.AskMsgWire
import de.mox.foodlog.ui.today.AskPayload
import org.junit.Assert.assertEquals
import org.junit.Test

class AskMergeTest {
    private fun conv(id: Long, at: Long, q: String = "q$id") = AskConversation(id, listOf(AskMessage(true, q), AskMessage(false, "a")), at)
    private fun wire(id: Long, at: Long, q: String = "q$id") = AskConvWire(id, at, listOf(AskMsgWire(true, q), AskMsgWire(false, "a")))

    @Test fun unionByIdAndNewestFirst() {
        val (list, cleared) = AskMerge.merge(listOf(conv(1, 100), conv(2, 300)), 0, AskPayload(listOf(wire(3, 200)), 0))
        assertEquals(listOf(2L, 3L, 1L), list.map { it.id })
        assertEquals(0L, cleared)
    }

    @Test fun theNewerVersionOfAConversationWins() {
        val (list, _) = AskMerge.merge(listOf(conv(1, 100, "alt")), 0, AskPayload(listOf(wire(1, 500, "neu")), 0))
        assertEquals("neu", list.single().messages.first().text)
        val (list2, _) = AskMerge.merge(listOf(conv(1, 900, "lokal")), 0, AskPayload(listOf(wire(1, 500, "fern")), 0))
        assertEquals("lokal", list2.single().messages.first().text)
    }

    @Test fun clearingOnOneDeviceEmptiesTheOtherToo() {
        val (list, cleared) = AskMerge.merge(listOf(conv(1, 100), conv(2, 200)), 0, AskPayload(emptyList(), 250))
        assertEquals(emptyList<AskConversation>(), list)
        assertEquals(250L, cleared)
        // later questions survive a clear
        val (after, _) = AskMerge.merge(emptyList(), 250, AskPayload(listOf(wire(9, 400)), 0))
        assertEquals(listOf(9L), after.map { it.id })
    }

    @Test fun onlyTheNewestTenStay() {
        val remote = AskPayload((1L..15L).map { wire(it, it * 10) }, 0)
        val (list, _) = AskMerge.merge(emptyList(), 0, remote)
        assertEquals(10, list.size)
        assertEquals(150L, list.first().at)
    }

    @Test fun payloadRoundTrip() {
        val p = AskMerge.toPayload(listOf(conv(1, 100)), 5)
        val (list, cleared) = AskMerge.merge(emptyList(), 0, p)
        assertEquals(listOf(conv(1, 100)), list)
        assertEquals(5L, cleared)
    }
}
