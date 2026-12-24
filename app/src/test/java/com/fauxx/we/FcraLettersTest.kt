package com.fauxx.we

import com.fauxx.we.fcra.DisputeItem
import com.fauxx.we.fcra.DisputeStatus
import com.fauxx.we.fcra.FcraLetter
import com.fauxx.we.fcra.FcraLetters
import com.fauxx.we.fcra.FcraMember
import com.fauxx.we.fcra.FcraStore
import com.fauxx.we.fcra.FreeReason
import com.fauxx.we.fcra.LetterKind
import com.fauxx.we.fcra.Problem
import com.fauxx.we.shadow.ShadowFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

class FcraLettersTest {
    private val list = ShadowFiles.parse(File("src/main/assets/reporting_companies.json").readText())
    private val byId = list.companies.associateBy { it.id }
    private val lexis = byId.getValue("lexisnexis-risk-solutions")
    private val day = FcraLetters.DAY_MS
    private val today = 1_798_000_000_000L
    private val me = FcraMember(
        fullName = "Sam Q. Doe", address = "100 Example St\nSpringfield, IL 62701", birthDate = "January 2, 1980",
    )
    private val cityStateZip = Regex("""^[A-Za-z .'-]+, [A-Z]{2} \d{5}(-\d{4})?$""")

    @Test
    fun `every company has a mailing address with a date and a source`() {
        assertTrue(list.companies.size >= 64)
        for (c in list.companies) {
            val mail = c.mail
            assertTrue("${c.id} has no address", mail != null)
            mail!!
            for (lines in listOfNotNull(mail.request, mail.dispute)) {
                assertTrue(c.id, lines.size >= 2)
                assertTrue("${c.id}: ${lines.last()}", cityStateZip.matches(lines.last()))
            }
            assertTrue(c.id, mail.status == "site" || mail.status == "cfpb")
            assertTrue(c.id, Regex("""\d{4}-\d{2}-\d{2}""").matches(mail.checked))
            assertTrue(c.id, mail.source.startsWith("https://"))
        }
        assertTrue(list.companies.count { it.mail!!.confirmed } >= 40)
    }

    @Test
    fun `the table in docs matches the data`() {
        val doc = File("../docs/SCREENING-COMPANIES.md").readText()
        for (c in list.companies) {
            assertTrue("${c.id} missing from docs/SCREENING-COMPANIES.md; run scripts/screening_companies_table.py",
                "| ${c.name.replace("|", "\\|")} |" in doc)
            for (line in c.mail!!.request) assertTrue("${c.id}: $line", line in doc)
        }
    }

    @Test
    fun `LexisNexis letters go to its consumer center`() {
        val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.REQUEST, createdAt = today, reason = FreeReason.ANNUAL)
        val text = FcraLetters.requestLetter(lexis, me, letter, today)
        assertTrue(text.contains("LexisNexis Risk Solutions Consumer Center\nP.O. Box 105108\nAtlanta, GA 30348-5108"))
    }

    @Test
    fun `request letter cites the law, fills in the member and leaves the SSN and signature blank`() {
        val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.REQUEST, createdAt = today, reason = FreeReason.ANNUAL,
            enclosures = listOf("Copy of my state ID"))
        val text = FcraLetters.requestLetter(lexis, me, letter, today)
        assertTrue(text.startsWith("Sam Q. Doe\n100 Example St\nSpringfield, IL 62701\n"))
        assertTrue(text.contains("15 U.S.C. § 1681g"))
        assertTrue(text.contains("15 U.S.C. § 1681j(a)(1)(C)"))
        assertTrue(text.contains("Date of birth: January 2, 1980"))
        assertTrue(text.contains(FcraLetters.SSN_BLANK))
        assertTrue(text.contains(FcraLetters.SIGNATURE_BLANK))
        assertTrue(text.contains("- Copy of my state ID"))
        assertTrue(text.contains(FcraLetters.formatDate(today)))
        assertFalse(text.contains("Phone:"))
        assertFalse(Regex("""\d{3}-\d{2}-\d{4}""").containsMatchIn(text))
    }

    @Test
    fun `empty details leave spaces to fill in`() {
        val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.REQUEST, createdAt = today, reason = FreeReason.ANNUAL)
        val text = FcraLetters.requestLetter(lexis, FcraMember(), letter, today)
        assertTrue(text.contains("[your full name]"))
        assertTrue(text.contains("[your mailing address]"))
        assertTrue(text.contains("[your date of birth]"))
        assertFalse(text.contains("Enclosed"))
    }

    @Test
    fun `each free reason cites its own part of 1681j`() {
        for (r in FreeReason.entries) {
            val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.REQUEST, createdAt = today, reason = r,
                deniedBy = "Acme Apartments", noticeDate = "December 1, 2026")
            val text = FcraLetters.requestLetter(lexis, me, letter, today)
            assertTrue(r.name, text.contains(r.citation))
        }
        val denied = FcraLetter(companyId = lexis.id, kind = LetterKind.REQUEST, createdAt = today, reason = FreeReason.DENIED,
            deniedBy = "Acme Apartments", noticeDate = "December 1, 2026")
        assertTrue(FcraLetters.requestLetter(lexis, me, denied, today).contains("Acme Apartments took adverse action against me"))
        assertTrue(FcraLetters.deniedTooLongAgo(today - 61 * day, today))
        assertFalse(FcraLetters.deniedTooLongAgo(today - 59 * day, today))
        assertFalse(FcraLetters.deniedTooLongAgo(null, today))
    }

    @Test
    fun `dispute letter lists each item with its reason`() {
        val smart = byId.getValue("transunion-smartmove")
        val letter = FcraLetter(companyId = smart.id, kind = LetterKind.DISPUTE, createdAt = today, items = listOf(
            DisputeItem("Eviction filing, 2021", Problem.NOT_MINE, "I have never lived at that address."),
            DisputeItem("Collection, \$1,200", Problem.PAID_OR_SETTLED, ""),
            DisputeItem("", Problem.OTHER, ""),
        ))
        val text = FcraLetters.disputeLetter(smart, me, letter, today)
        assertTrue(text.contains("Attention: Consumer Dispute Team"))
        assertTrue(text.contains("1. Eviction filing, 2021\n   This is not mine. It belongs to someone else.\n   I have never lived at that address."))
        assertTrue(text.contains("2. Collection, \$1,200\n   This was paid, settled or closed"))
        assertFalse(text.contains("\n3. "))
        assertTrue(text.contains("15 U.S.C. § 1681i"))
        assertTrue(text.contains("15 U.S.C. § 1681e(b)"))
        assertFalse(text.contains("1681c-2"))
        assertTrue(text.contains(FcraLetters.SSN_BLANK))
    }

    @Test
    fun `identity theft asks for a block`() {
        val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.DISPUTE, createdAt = today,
            items = listOf(DisputeItem("Account opened 2024", Problem.IDENTITY_THEFT, "")))
        assertTrue(FcraLetters.disputeLetter(lexis, me, letter, today).contains("15 U.S.C. § 1681c-2"))
    }

    @Test
    fun `disputes go to the dispute address when there is one`() {
        val nctue = byId.getValue("national-consumer-telecom-utilities-exchange-nctue")
        assertTrue(FcraLetters.recipient(nctue, LetterKind.DISPUTE).contains("P.O. Box 105398"))
        assertTrue(FcraLetters.recipient(nctue, LetterKind.REQUEST).contains("P.O. Box 105161"))
        // Equifax and Experian: free copies go through the central service; the app writes only disputes.
        val equifax = byId.getValue("equifax")
        assertTrue(equifax.mail!!.disputeOnly)
        assertTrue(FcraLetters.recipient(equifax, LetterKind.DISPUTE).contains("P.O. Box 740256"))
        assertTrue(byId.getValue("equifax-experian-and-transunion").mail!!.formUrl!!.startsWith("https://www.annualcreditreport.com/"))
    }

    @Test
    fun `dispute clock counts 30 days from delivery, or mailing plus 5`() {
        val mailed = FcraLetter(companyId = lexis.id, kind = LetterKind.DISPUTE, createdAt = today, mailedAt = today)
        assertEquals(today + 35 * day, FcraLetters.disputeDue(mailed))
        assertEquals(DisputeStatus.IN_THE_MAIL, FcraLetters.status(mailed, today + day))
        assertEquals(DisputeStatus.OVERDUE, FcraLetters.status(mailed, today + 36 * day))
        val delivered = mailed.copy(deliveredAt = today + 3 * day)
        assertEquals(today + 33 * day, FcraLetters.disputeDue(delivered))
        assertEquals(DisputeStatus.WAITING, FcraLetters.status(delivered, today + 10 * day))
        assertEquals(23L, FcraLetters.daysLeft(delivered, today + 10 * day))
        assertEquals(DisputeStatus.ANSWERED, FcraLetters.status(delivered.copy(answeredAt = today + 40 * day), today + 50 * day))
        assertEquals(DisputeStatus.NOT_MAILED, FcraLetters.status(mailed.copy(mailedAt = null), today))
        assertNull(FcraLetters.disputeDue(mailed.copy(kind = LetterKind.REQUEST)))
    }

    @Test
    fun `printable page escapes the letter and loads nothing`() {
        val html = FcraLetters.html("<script>alert(1)</script> & \"x\"")
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("&amp; &quot;x&quot;"))
        assertTrue(html.contains("default-src 'none'"))
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("src="))
    }

    @Test
    fun `saved letters survive a round trip and damaged saves`() {
        val letter = FcraLetter(companyId = lexis.id, kind = LetterKind.DISPUTE, createdAt = today,
            items = listOf(DisputeItem("Item", Problem.TOO_OLD, "why")), enclosures = listOf("ID"))
        assertEquals(listOf(letter), FcraStore.decodeLetters(FcraStore.encodeLetters(listOf(letter))))
        assertEquals(emptyList<FcraLetter>(), FcraStore.decodeLetters("not json"))
        assertEquals(emptyList<FcraLetter>(), FcraStore.decodeLetters(null))
        val partial = FcraStore.decodeLetters("""[{"companyId":"x","kind":"REQUEST","createdAt":1},{"kind":"DISPUTE"}]""")
        assertEquals(1, partial.size)
        assertEquals("", partial[0].deniedBy)
        assertEquals(emptyList<DisputeItem>(), partial[0].items)
        val m = FcraStore.decodeMember("""{"fullName":"A"}""")!!
        assertEquals("A", m.fullName)
        assertEquals("", m.address)
    }

    @Test
    fun `dates are written out in full`() {
        assertEquals("December 24, 2026", FcraLetters.formatDate(1_798_113_600_000L, TimeZone.getTimeZone("UTC")))
    }
}
