package com.fauxx.we.letters

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** A company the member asked to delete their data and stop selling it. Kept only on this phone. */
data class Broker(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Where requests go: an email address or a web page the company names for these requests. */
    val requestEmail: String? = null,
    val requestWebsite: String? = null,
    val sentAt: Long? = null,
    /** The company said it needs the extra time its law allows once. */
    val extended: Boolean = false,
    val answeredAt: Long? = null,
    /** The law this letter was written under (an id in privacy_laws.json). Null means Nevada. */
    val lawId: String? = null,
)

/** Where a request stands. */
enum class LetterStatus { NOT_SENT, WAITING, ANSWERED, OVERDUE }

/** The member's own details, used only to fill in their letters. Empty [regionId] means not picked. */
data class MemberDetails(val fullName: String = "", val email: String = "", val regionId: String = "")

/** Letters, deadlines and complaint drafts for any law in privacy_laws.json. */
object OptOutLetters {
    private const val MS_PER_DAY = 86_400_000L

    /** Asked for everywhere; cited only where the law gives it. */
    private val ALWAYS_ASK = listOf(
        PrivacyRight.DELETE, PrivacyRight.OPT_OUT_SALE, PrivacyRight.OPT_OUT_ADS, PrivacyRight.ACCESS,
    )

    fun deadline(broker: Broker, law: PrivacyLaw, zone: TimeZone = TimeZone.getDefault()): Long? {
        val sent = broker.sentAt ?: return null
        if (!law.hasDeadline) return null
        val ext = broker.extended && law.canExtend
        val months = (law.responseMonths ?: 0) + if (ext) (law.extensionMonths ?: 0) else 0
        val days = (law.responseDays ?: 0) + if (ext) (law.extensionDays ?: 0) else 0
        val cal = Calendar.getInstance(zone).apply { timeInMillis = sent }
        if (months > 0) cal.add(Calendar.MONTH, months)
        return cal.timeInMillis + days * MS_PER_DAY
    }

    fun status(broker: Broker, law: PrivacyLaw, now: Long): LetterStatus {
        val due = deadline(broker, law)
        return when {
            broker.answeredAt != null -> LetterStatus.ANSWERED
            broker.sentAt == null -> LetterStatus.NOT_SENT
            due != null && now > due -> LetterStatus.OVERDUE
            else -> LetterStatus.WAITING
        }
    }

    fun daysLeft(broker: Broker, law: PrivacyLaw, now: Long): Long? =
        deadline(broker, law)?.let { Math.floorDiv(it - now + MS_PER_DAY - 1, MS_PER_DAY) }

    fun subject(law: PrivacyLaw): String =
        if (law.hasLaw) "Privacy request under ${law.citation ?: law.law}: delete my data and stop selling it"
        else "Privacy request: delete my data and stop selling it"

    private fun line(right: PrivacyRight): String = when (right) {
        PrivacyRight.DELETE -> "Delete the personal data you hold about me."
        PrivacyRight.OPT_OUT_SALE -> "Stop selling or sharing my personal data, now and in the future."
        PrivacyRight.OPT_OUT_ADS -> "Stop using my personal data for targeted advertising and profiling."
        PrivacyRight.OBJECT_MARKETING -> "Stop using my personal data for direct marketing, including profiling for it."
        PrivacyRight.WITHDRAW_CONSENT -> "Treat this as withdrawing any consent I gave you to use my personal data."
        PrivacyRight.ACCESS -> "Tell me what personal data you hold about me, where you got it, and who you shared it with."
    }

    fun letter(broker: Broker, me: MemberDetails, law: PrivacyLaw): String {
        val name = me.fullName.ifBlank { "[your full name]" }
        val email = me.email.ifBlank { "[your email]" }
        val cited = if (law.hasLaw) law.rights.orEmpty() else emptyList()
        val extra = ALWAYS_ASK.filterNot { it in cited }
        val asks = buildString {
            if (cited.isNotEmpty()) {
                appendLine("Under the ${law.law} (${law.citation}), I ask you to:")
                cited.forEach { appendLine("- ${line(it)}") }
                if (extra.isNotEmpty()) {
                    appendLine()
                    appendLine("I also ask you, even where that law may not require it, to:")
                }
            } else {
                appendLine("I ask you to:")
            }
            extra.forEach { appendLine("- ${line(it)}") }
        }.trimEnd()
        val due = law.responseText?.let { "\n\nThe law gives you $it from receiving this request to respond." }.orEmpty()
        return """
To ${broker.name}:

I am ${law.resident}.

$asks

Please use these details to find my records:
Name: $name
Email: $email$due

If you need to verify my identity, tell me what you need at the email above. If you won't do any part of this, please tell me which part and why.

$name
""".trim()
    }

    /** Null when there's no law or no one to complain to. */
    fun complaint(broker: Broker, me: MemberDetails, law: PrivacyLaw): String? {
        val enforcer = law.enforcer ?: return null
        if (!law.hasLaw || !law.hasDeadline) return null
        val name = me.fullName.ifBlank { "[your full name]" }
        val sent = broker.sentAt?.let { formatDate(it) } ?: "[date you sent it]"
        val due = deadline(broker, law)?.let { formatDate(it) } ?: "[deadline]"
        val via = broker.requestEmail ?: broker.requestWebsite ?: "[where you sent it]"
        val ext = if (broker.extended) " The company told me it needed more time, and that extra time has also passed." else ""
        return """
Company: ${broker.name}
Law: ${law.law} (${law.citation})

On $sent I sent ${broker.name} a privacy request, to $via, which is where the company takes these requests. The law gives it ${law.responseText} to respond. As of today, past the deadline of $due, I have had no response.$ext

I ask the ${enforcer.removePrefix("your ")} to look into whether ${broker.name} is following the ${law.law}.

$name
""".trim()
    }

    fun formatDate(millis: Long): String =
        SimpleDateFormat("MMMM d, yyyy", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(millis))
}
