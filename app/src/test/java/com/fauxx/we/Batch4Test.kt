package com.fauxx.we

import com.fauxx.we.gpc.GpcCase
import com.fauxx.we.gpc.GpcCases
import com.fauxx.we.gpc.GpcStatus
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.PrivacyLaws
import com.fauxx.we.settlements.MatchReason
import com.fauxx.we.settlements.Settlements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Batch4Test {

    private val day = 86_400_000L
    private val list = Settlements.parse(File("src/main/assets/settlements.json").readText())

    @Test
    fun `settlement list is complete and uses https`() {
        assertTrue(list.settlements.size >= 5)
        for (s in list.settlements) {
            assertTrue(s.id, s.officialUrl.startsWith("https://") && s.sourceUrl.startsWith("https://"))
            assertTrue(s.id, s.qualifies.isNotBlank() && s.payout.isNotBlank())
            s.deadline?.let { assertTrue(s.id, Settlements.deadlineMillis(s) != null) }
        }
    }

    @Test
    fun `settlements match by app, state and Android, and expire`() {
        val dec20 = Settlements.deadlineMillis(list.settlements.first { it.id == "goodrx" })!! - 9 * day
        val nv = Settlements.match(list, "us-nv", { it == "com.goodrx" }, dec20)
        val goodrx = nv.first { it.settlement.id == "goodrx" }
        assertEquals(setOf(MatchReason.APP_INSTALLED), goodrx.reasons)
        assertEquals(setOf(MatchReason.STATE), nv.first { it.settlement.id == "spokeo" }.reasons)
        assertEquals(setOf(MatchReason.ANDROID), nv.first { it.settlement.id == "google-cellular" }.reasons)
        assertTrue(nv.takeWhile { it.likely }.size == 3)
        val uk = Settlements.match(list, "uk", { false }, dec20)
        assertTrue(uk.none { it.likely })
        val later = Settlements.match(list, "us-nv", { true }, dec20 + 30 * day)
        assertFalse(later.any { it.settlement.id == "goodrx" })
        assertTrue(later.any { it.settlement.id == "google-cellular" })
        assertEquals("NV", Settlements.stateOf("us-nv"))
        assertEquals(null, Settlements.stateOf("ca-qc"))
    }

    @Test
    fun `GPC cases wait 30 days then the complaint is ready`() {
        val laws = PrivacyLaws.parse(File("src/main/assets/privacy_laws.json").readText())
        for (id in GpcCases.LAWS.keys) assertTrue(id, laws.any { it.id == id && it.enforcer != null })
        val co = laws.first { it.id == "us-co" }
        assertTrue(GpcCases.covers(co))
        assertFalse(GpcCases.covers(laws.first { it.id == "us-nv" }))
        val t0 = 1_800_000_000_000L
        var c = GpcCase("1", "example.com", "privacy@example.com", "Still shows me opted in.", t0)
        assertEquals(GpcStatus.NOT_SENT, GpcCases.status(c, t0))
        c = c.copy(sentAt = t0)
        assertEquals(GpcStatus.WAITING, GpcCases.status(c, t0 + 29 * day))
        assertEquals(1L, GpcCases.daysLeft(c, t0 + 29 * day))
        assertEquals(GpcStatus.COMPLAIN, GpcCases.status(c, t0 + 30 * day))
        val me = MemberDetails("Sam Doe", "sam@example.com", "us-co")
        val notice = GpcCases.notice(c, me, co)
        assertTrue(notice.contains("Colorado Privacy Act") && notice.contains("Still shows me opted in."))
        assertTrue(GpcCases.complaint(c, me, co).contains("privacy@example.com"))
        assertEquals(GpcStatus.FIXED, GpcCases.status(c.copy(fixedAt = t0), t0 + 40 * day))
    }
}
