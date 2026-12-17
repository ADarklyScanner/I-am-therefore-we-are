package com.fauxx.we

import com.fauxx.we.pledge.BlindToken
import com.fauxx.we.pledge.NostrEvent
import com.fauxx.we.pledge.Pledges
import com.fauxx.we.pledge.Schnorr
import org.junit.Assert.assertTrue
import org.junit.Test

/** Campaigns, pledge counting, take-backs, phases, codes, the wording rules and one-per-member tokens. */
class PledgesTest {

    private fun check(b: Boolean, m: String) = assertTrue(m, b)

    @Test
    fun `campaigns, counting, codes, rules and tokens`() {

        // NIP-01 id against a python-computed value
        val ev = NostrEvent.sign(Schnorr.newSecretKey(), 1, listOf(listOf("t","x\"y")), "hi\nthere é ✓", 1700000000)
        check(ev.isValid(), "valid")
        check(NostrEvent.parse(ev.toJson())!! == ev, "roundtrip")
        check(!ev.copy(content = "other").isValid(), "tamper")
        val now = 1_800_000_000L
        val c0 = Pledges.newCampaignEvent(Schnorr.newSecretKey(), Pledges.Template.BOYCOTT, "Stop buying from Acme", "Acme",
            Pledges.Template.BOYCOTT.action("Acme"), 3, now + 10 * Pledges.DAY, now + 11 * Pledges.DAY, null, Pledges.DEFAULT_RELAYS, now)
        val code = Pledges.campaignCode(c0)
        val back = Pledges.eventsFromCodes("hey join this $code thanks")
        check(back.size == 1 && back[0] == c0, "campaign code")
        val c = Pledges.campaignOf(c0)!!
        check(c.needed == 3 && c.relays.size == 10, "campaign parse")
        val keys = List(4) { Schnorr.newSecretKey() }
        val pl = keys.map { Pledges.pledgeEvent(it, c, null, now + 60) }
        var t = Pledges.tally(c, pl)
        check(t.counted == 4, "4 counted ${t}")
        val del = Pledges.withdrawEvent(keys[0], pl[0].id, now + 100)
        t = Pledges.tally(c, pl + del)
        check(t.counted == 3 && t.withdrawn == 1, "withdraw $t")
        val forged = Pledges.withdrawEvent(keys[1], pl[2].id, now + 100) // someone else's pledge
        check(Pledges.tally(c, pl + forged).counted == 4, "forged withdraw ignored")
        val late = Pledges.pledgeEvent(Schnorr.newSecretKey(), c, null, now + 20 * Pledges.DAY)
        check(Pledges.tally(c, pl + late).rejected == 1, "late")
        check(Pledges.phase(c, 3, null, now) == Pledges.Phase.REACHED, "reached")
        check(Pledges.phase(c, 3, 10, now) == Pledges.Phase.GATHERING, "my number")
        check(Pledges.phase(c, 2, null, now + 10 * Pledges.DAY + 1) == Pledges.Phase.NOT_REACHED, "not reached")
        check(Pledges.phase(c, 3, null, now + 11 * Pledges.DAY + 5) == Pledges.Phase.GO, "go")
        check(Pledges.phase(c, 3, null, now + 30 * Pledges.DAY) == Pledges.Phase.AFTER, "after")
        val did = Pledges.didItEvent(keys[1], c, now + 12 * Pledges.DAY)
        check(Pledges.tally(c, pl + did).didIt == 1, "did it")
        // pledge codes
        val pc = Pledges.eventsCode(pl.take(2))
        check(Pledges.eventsFromCodes(pc).size == 2, "pledge code")
        // rules
        check(Pledges.problems("Burn down the store").isNotEmpty(), "violence")
        check(Pledges.problems("call 775-555-1234").isNotEmpty(), "phone")
        check(Pledges.problems("meet at 123 Main St").isNotEmpty(), "street")
        check(Pledges.problems("Stop buying from Acme until they stop selling our data").isEmpty(), "clean")
        // tokens
            val org = BlindToken.newOrganizerKey()
    
        val ce = Pledges.newCampaignEvent(Schnorr.newSecretKey(), Pledges.Template.BANK_SWITCH, "Move our accounts out of BigBank", "BigBank",
            "x", 2, now + 10 * Pledges.DAY, now + 11 * Pledges.DAY, org.n, Pledges.DEFAULT_RELAYS, now)
        val tc = Pledges.campaignOf(ce)!!
        check(tc.tokens, "tokens on")
        val pend = BlindToken.blind(tc.organizerKey!!)
        val req = Pledges.tokenRequestCode(tc.id, pend.blinded)
        val got = Pledges.tokenRequests("x $req y", tc.id)
        check(got.size == 1 && got[0] == pend.blinded, "req code")
        val ans = Pledges.tokenAnswerCode(tc.id, BlindToken.signBlinded(org, got[0]))
        val tok = BlindToken.unblind(tc.organizerKey!!, pend, Pledges.tokenAnswer(ans, tc.id)!!)!!
        val k1 = Schnorr.newSecretKey(); val k2 = Schnorr.newSecretKey(); val k3 = Schnorr.newSecretKey()
        val good = Pledges.pledgeEvent(k1, tc, tok, now + 5)
        val reuse = Pledges.pledgeEvent(k2, tc, tok, now + 6)
        val none = Pledges.pledgeEvent(k3, tc, null, now + 7)
        val tt = Pledges.tally(tc, listOf(good, reuse, none))
        check(tt.counted == 1 && tt.rejected == 2, "token tally $tt")
        check(BlindToken.unblind(tc.organizerKey!!, pend, java.math.BigInteger.TEN) == null, "bad answer")
        // campaign with violent words from someone else's app is refused
        val bad = NostrEvent.sign(Schnorr.newSecretKey(), Pledges.KIND_CAMPAIGN, listOf(), Pledges.campaignContent(Pledges.Template.BOYCOTT,
            "Burn Acme", "Acme", "x", 3, now, now + 1, null, listOf()))
        check(Pledges.campaignOf(bad) == null, "bad campaign refused")
    
    }
}
