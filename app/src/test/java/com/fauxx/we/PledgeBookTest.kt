package com.fauxx.we

import com.fauxx.we.pledge.PledgeBook
import com.fauxx.we.pledge.PledgeNotice
import com.fauxx.we.pledge.Pledges
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The whole pledge flow between several phones, through two fake relays and one that's down. */
class PledgeBookTest {

    private lateinit var relays: List<FakeRelay>
    private val dirs = mutableListOf<File>()
    private var now = 1_800_000_000L

    @Before fun setUp() { relays = listOf(FakeRelay().start(), FakeRelay().start()) }

    @After fun tearDown() {
        relays.forEach { it.shutdown() }
        dirs.forEach { it.deleteRecursively() }
    }

    private fun phone(dir: File = Files.createTempDirectory("pledges").toFile().also { dirs += it }) =
        PledgeBook(dir, clock = { now })

    private fun PledgeBook.online() = runBlocking {
        setRelaysUnchecked(relays.map { it.url } + "ws://127.0.0.1:1/")
        this@online
    }

    private fun sent(r: PledgeBook.SendResult) = (r as PledgeBook.SendResult.Sent).took

    @Test
    fun `pledges count, take back, reach the number and remind once`() = runBlocking {
        val organizer = phone().online()
        val created = organizer.create(
            Pledges.Template.BOYCOTT, "Stop buying from Acme", "Acme", "Stop buying from Acme.",
            needed = 3, reachBy = now + 2 * Pledges.DAY, startOn = now + 3 * Pledges.DAY, tokens = false,
        ) as PledgeBook.CreateResult.Created
        assertEquals(2, created.relaysTook)
        assertEquals(3, created.relaysAsked)
        val code = organizer.campaignCode(created.id)!!

        val (b, c, d) = List(3) { phone().online() }
        listOf(b, c, d).forEach { assertEquals(1, it.add("Join us: $code").campaigns) }
        assertEquals(0, b.add(code).campaigns)

        assertEquals(2, sent(b.pledge(created.id)))
        assertEquals(2, sent(c.pledge(created.id)))
        assertEquals(2, organizer.refresh(created.id)!!.tally.counted)

        assertEquals(2, sent(c.takeBack(created.id)))
        val afterTakeBack = b.refresh(created.id)!!
        assertEquals(1, afterTakeBack.tally.counted)
        assertEquals(1, afterTakeBack.tally.withdrawn)
        assertEquals(2, afterTakeBack.answered)
        assertEquals(3, afterTakeBack.asked)
        assertTrue(b.check().isEmpty())

        sent(d.pledge(created.id))
        sent(c.pledge(created.id))
        assertEquals(3, b.refresh(created.id)!!.tally.counted)
        assertEquals(Pledges.Phase.REACHED, b.row(created.id)!!.phase(now))
        assertEquals(listOf(PledgeNotice.Kind.REACHED), b.check().map { it.kind })
        assertTrue(b.check().isEmpty())
        assertTrue(b.takeBack(created.id) is PledgeBook.SendResult.Refused)

        // A personal number above the count holds this member back.
        organizer.refresh(created.id)
        organizer.setMyNumber(created.id, 10)
        assertEquals(Pledges.Phase.GATHERING, organizer.row(created.id)!!.phase(now))

        now += 3 * Pledges.DAY + 3600
        assertEquals(listOf(PledgeNotice.Kind.GO), b.check().map { it.kind })
        assertEquals(2, sent(b.didIt(created.id)))
        now += 4 * Pledges.DAY
        assertEquals(listOf(PledgeNotice.Kind.CHECK_IN), c.check().map { it.kind })
        assertTrue(b.check().isEmpty())
        assertEquals(1, organizer.refresh(created.id)!!.tally.didIt)

        // Saved on disk: the same folder reads back the same state.
        val again = PledgeBook(dirs[1], clock = { now })
        assertTrue(again.row(created.id)!!.pledged)
        assertEquals(true, again.row(created.id)!!.stored.didIt)
    }

    @Test
    fun `token campaigns count one pledge per member`() = runBlocking {
        val organizer = phone().online()
        val created = organizer.create(
            Pledges.Template.BANK_SWITCH, "Move our accounts out of Big Bank", "Big Bank", "Move it.",
            needed = 2, reachBy = now + Pledges.DAY, startOn = now + 2 * Pledges.DAY, tokens = true,
        ) as PledgeBook.CreateResult.Created
        val member = phone().online()
        member.add(organizer.campaignCode(created.id)!!)

        val refused = member.pledge(created.id) as PledgeBook.SendResult.Refused
        assertEquals(PledgeBook.SendResult.Reason.NEEDS_TOKEN, refused.reason)

        val request = member.tokenRequest(created.id)!!
        assertEquals(request, member.tokenRequest(created.id))
        assertNull(member.answerRequests(created.id, request))
        val answers = organizer.answerRequests(created.id, "from Sam: $request")!!
        assertEquals(1, answers.size)
        assertTrue(member.acceptToken(created.id, answers.single()))

        assertEquals(2, sent(member.pledge(created.id)))
        assertEquals(2, sent(organizer.pledge(created.id)))
        val t = organizer.refresh(created.id)!!.tally
        assertEquals(2, t.counted)
        assertEquals(0, t.rejected)
    }

    @Test
    fun `codes passed by hand count without any relay`() = runBlocking {
        val organizer = phone()
        runBlocking { organizer.setRelaysUnchecked(listOf("ws://127.0.0.1:1/")) }
        val created = organizer.create(
            Pledges.Template.BOYCOTT, "Stop buying from Acme", "Acme", "Stop.",
            needed = 2, reachBy = now + Pledges.DAY, startOn = now + 2 * Pledges.DAY, tokens = false,
        ) as PledgeBook.CreateResult.Created
        assertEquals(0, created.relaysTook)
        val member = phone()
        runBlocking { member.setRelaysUnchecked(listOf("ws://127.0.0.1:1/")) }
        member.add(organizer.campaignCode(created.id)!!)
        assertEquals(0, sent(member.pledge(created.id)))
        val myCode = member.myCode(created.id)
        assertNotNull(myCode)

        val added = organizer.add(myCode!!)
        assertEquals(1, added.pledges)
        assertEquals(1, organizer.row(created.id)!!.stored.counted)
        assertEquals(0, organizer.add(myCode).pledges)
    }

    @Test
    fun `campaigns that break the rules are refused`() = runBlocking {
        val p = phone().online()
        val r = p.create(
            Pledges.Template.BOYCOTT, "Burn down Acme", "Acme", "Call 555-123-4567",
            needed = 2, reachBy = now + Pledges.DAY, startOn = now + 2 * Pledges.DAY, tokens = false,
        )
        assertTrue(r is PledgeBook.CreateResult.Problems)
        assertTrue(p.rows().isEmpty())
        assertEquals(2, p.setRelays("wss://a.example\nnot a relay\nhttp://b.example wss://c.example/x"))
    }
}
