package com.fauxx.we

import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.LetterStatus
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.OptOutLetters
import com.fauxx.we.letters.PrivacyLaws
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class OptOutLettersTest {
    private val laws = PrivacyLaws.parse(File("src/main/assets/privacy_laws.json").readText()).associateBy { it.id }
    private val day = 86_400_000L
    private val sent = 1_790_000_000_000L
    private val broker = Broker(name = "Acme Data", requestEmail = "privacy@acme.example", sentAt = sent)
    private val me = MemberDetails("Sam Doe", "sam@example.com")

    @Test
    fun `Nevada is 60 days, or 90 with the extension`() {
        val nv = laws.getValue("us-nv")
        assertEquals(sent + 60 * day, OptOutLetters.deadline(broker, nv))
        assertEquals(sent + 90 * day, OptOutLetters.deadline(broker.copy(extended = true), nv))
        assertEquals(LetterStatus.WAITING, OptOutLetters.status(broker, nv, sent + 59 * day))
        assertEquals(LetterStatus.OVERDUE, OptOutLetters.status(broker, nv, sent + 61 * day))
        assertEquals(LetterStatus.WAITING, OptOutLetters.status(broker.copy(extended = true), nv, sent + 61 * day))
        assertEquals(LetterStatus.ANSWERED, OptOutLetters.status(broker.copy(answeredAt = sent + day), nv, sent + 99 * day))
        assertEquals(LetterStatus.NOT_SENT, OptOutLetters.status(broker.copy(sentAt = null), nv, sent))
        assertEquals(1L, OptOutLetters.daysLeft(broker, nv, sent + 59 * day))
    }

    @Test
    fun `Iowa gives 90 days and California 45`() {
        assertEquals(sent + 90 * day, OptOutLetters.deadline(broker, laws.getValue("us-ia")))
        assertEquals(sent + 45 * day, OptOutLetters.deadline(broker, laws.getValue("us-ca")))
    }

    @Test
    fun `GDPR is one calendar month, three with the extension`() {
        val utc = TimeZone.getTimeZone("UTC")
        val eu = laws.getValue("eu")
        val expected = Calendar.getInstance(utc).apply { timeInMillis = sent; add(Calendar.MONTH, 3) }.timeInMillis
        assertEquals(expected, OptOutLetters.deadline(broker.copy(extended = true), eu, utc))
    }

    @Test
    fun `no law means no deadline and no complaint`() {
        val other = laws.getValue(PrivacyLaws.OTHER)
        assertNull(OptOutLetters.deadline(broker, other))
        assertEquals(LetterStatus.WAITING, OptOutLetters.status(broker, other, sent + 999 * day))
        assertNull(OptOutLetters.complaint(broker, me, other))
        val letter = OptOutLetters.letter(broker, me, other)
        assertTrue("Delete the personal data" in letter && "Acme Data" in letter)
        assertFalse("Under the" in letter)
    }

    @Test
    fun `letters cite the law for what it gives and ask for the rest`() {
        val nv = OptOutLetters.letter(broker, me, laws.getValue("us-nv"))
        assertTrue("NRS 603A.345" in nv && "Sam Doe" in nv && "60 days" in nv)
        assertTrue("I also ask you" in nv && "Delete the personal data" in nv)
        val va = OptOutLetters.letter(broker, me, laws.getValue("us-va"))
        assertTrue("Va. Code" in va && "targeted advertising" in va && "45 days" in va)
        assertFalse("I also ask you" in va)
        val uk = OptOutLetters.letter(broker, me, laws.getValue("uk"))
        assertTrue("1 month" in uk && "direct marketing" in uk && "selling" in uk)
    }

    @Test
    fun `complaint names the company, address and enforcer`() {
        val complaint = OptOutLetters.complaint(broker, me, laws.getValue("us-co"))!!
        assertTrue("Acme Data" in complaint && "privacy@acme.example" in complaint && "Colorado Attorney General" in complaint)
        val eu = OptOutLetters.complaint(broker, me, laws.getValue("eu"))!!
        assertTrue("I ask the national data protection authority" in eu)
    }
}
