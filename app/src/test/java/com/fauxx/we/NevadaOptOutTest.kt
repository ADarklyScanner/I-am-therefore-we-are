package com.fauxx.we

import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.LetterStatus
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.NevadaOptOut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NevadaOptOutTest {
    private val day = 86_400_000L
    private val sent = 1_790_000_000_000L
    private val broker = Broker(name = "Acme Data", requestEmail = "privacy@acme.example", sentAt = sent)

    @Test
    fun `60 days, or 90 with the extension`() {
        assertEquals(sent + 60 * day, NevadaOptOut.deadline(broker))
        assertEquals(sent + 90 * day, NevadaOptOut.deadline(broker.copy(extended = true)))
    }

    @Test
    fun `status follows the dates`() {
        assertEquals(LetterStatus.NOT_SENT, NevadaOptOut.status(broker.copy(sentAt = null), sent))
        assertEquals(LetterStatus.WAITING, NevadaOptOut.status(broker, sent + 59 * day))
        assertEquals(LetterStatus.OVERDUE, NevadaOptOut.status(broker, sent + 61 * day))
        assertEquals(LetterStatus.WAITING, NevadaOptOut.status(broker.copy(extended = true), sent + 61 * day))
        assertEquals(LetterStatus.ANSWERED, NevadaOptOut.status(broker.copy(answeredAt = sent + day), sent + 99 * day))
        assertEquals(1L, NevadaOptOut.daysLeft(broker, sent + 59 * day))
    }

    @Test
    fun `letter and complaint name the company and the law`() {
        val me = MemberDetails("Sam Doe", "sam@example.com")
        val letter = NevadaOptOut.letter(broker, me)
        assertTrue("NRS 603A.345" in letter && "Acme Data" in letter && "Sam Doe" in letter)
        val complaint = NevadaOptOut.complaint(broker, me)
        assertTrue("Acme Data" in complaint && "privacy@acme.example" in complaint)
    }
}
