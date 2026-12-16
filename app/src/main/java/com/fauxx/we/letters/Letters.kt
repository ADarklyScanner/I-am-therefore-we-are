package com.fauxx.we.letters

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** A company the member asked to stop selling their data. Kept only on this phone. */
data class Broker(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Where requests go: an email address or a web page the company names for these requests. */
    val requestEmail: String? = null,
    val requestWebsite: String? = null,
    val sentAt: Long? = null,
    /** The company told the member it needs up to 30 more days, as NRS 603A allows once. */
    val extended: Boolean = false,
    val answeredAt: Long? = null,
)

/** Where a request stands. */
enum class LetterStatus { NOT_SENT, WAITING, ANSWERED, OVERDUE }

/** The member's own details, used only to fill in their letters. */
data class MemberDetails(val fullName: String = "", val email: String = "")

/**
 * Nevada's rules for these requests, NRS 603A.345 (website and online-service operators) and
 * NRS 603A.346 (data brokers), as read on the Legislature's site on 2026-12-15:
 * the company must answer a verified request within 60 days, may extend that once by up to
 * 30 days if it tells you, and the Attorney General enforces it (NRS 603A.360).
 */
object NevadaOptOut {
    const val RESPONSE_DAYS = 60
    const val EXTENSION_DAYS = 30
    private const val MS_PER_DAY = 86_400_000L

    const val AG_COMPLAINT_PAGE = "https://ag.nv.gov/Complaints/CSU_Complaints___FAQ"

    fun deadline(broker: Broker): Long? = broker.sentAt?.let {
        it + (RESPONSE_DAYS + if (broker.extended) EXTENSION_DAYS else 0) * MS_PER_DAY
    }

    fun status(broker: Broker, now: Long): LetterStatus = when {
        broker.answeredAt != null -> LetterStatus.ANSWERED
        broker.sentAt == null -> LetterStatus.NOT_SENT
        now > deadline(broker)!! -> LetterStatus.OVERDUE
        else -> LetterStatus.WAITING
    }

    fun daysLeft(broker: Broker, now: Long): Long? =
        deadline(broker)?.let { Math.floorDiv(it - now + MS_PER_DAY - 1, MS_PER_DAY) }

    fun subject(): String = "Nevada request: do not sell my covered information (NRS 603A)"

    fun letter(broker: Broker, me: MemberDetails): String {
        val name = me.fullName.ifBlank { "[your full name]" }
        val email = me.email.ifBlank { "[your email]" }
        return """
To ${broker.name}:

I am a Nevada resident. Under NRS 603A.345 and NRS 603A.346, I direct you not to sell any covered information about me that you have collected or will collect.

Please use these details to find my records:
Name: $name
Email: $email

Nevada law gives you 60 days from receiving this request to respond. If you need to verify my identity, tell me what you need at the email above.

Please also tell me which of my data you hold and delete what you no longer need.

$name
""".trim()
    }

    fun complaint(broker: Broker, me: MemberDetails): String {
        val name = me.fullName.ifBlank { "[your full name]" }
        val sent = broker.sentAt?.let { formatDate(it) } ?: "[date you sent it]"
        val due = deadline(broker)?.let { formatDate(it) } ?: "[deadline]"
        val via = broker.requestEmail ?: broker.requestWebsite ?: "[where you sent it]"
        val ext = if (broker.extended) " The company told me it needed more time, and that extra time has also passed." else ""
        return """
Company: ${broker.name}
Law: NRS 603A.345 / NRS 603A.346 (requests not to sell covered information)

On $sent I sent ${broker.name} a request not to sell my covered information, to $via, which is where the company takes these requests. The law gives it 60 days to respond. As of today, past the deadline of $due, I have had no response.$ext

I ask the Attorney General's office to look into whether ${broker.name} is following NRS 603A.

$name
""".trim()
    }

    fun formatDate(millis: Long): String =
        SimpleDateFormat("MMMM d, yyyy", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(millis))
}
