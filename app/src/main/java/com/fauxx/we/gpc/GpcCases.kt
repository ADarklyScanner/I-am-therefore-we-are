package com.fauxx.we.gpc

import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.OptOutLetters
import com.fauxx.we.letters.PrivacyLaw

/**
 * Warn, then complain. A member flags a site that ignores Global Privacy Control, sends it a
 * polite notice first, and only if nothing changes in 30 days sends a complaint to the state.
 * noyb's version of this got 42% of violations fixed before any complaint was needed.
 */
data class GpcCase(
    val id: String,
    val site: String,
    val email: String?,
    /** What the member saw, in their own words. */
    val seen: String,
    val flaggedAt: Long,
    val sentAt: Long? = null,
    val fixedAt: Long? = null,
    val complainedAt: Long? = null,
)

enum class GpcStatus { NOT_SENT, WAITING, COMPLAIN, COMPLAINED, FIXED }

object GpcCases {
    const val WAIT_DAYS = 30
    private const val MS_PER_DAY = 86_400_000L

    /**
     * Laws that make businesses honor a universal opt-out signal such as GPC, as listed by Foster
     * Garvey (2025) and the Colorado Attorney General. Dates are given only where a source gave one.
     */
    val LAWS: Map<String, String?> = linkedMapOf(
        "us-ca" to null,
        "us-co" to "July 1, 2024",
        "us-ct" to "January 1, 2025",
        "us-md" to "October 1, 2025",
        "us-de" to null, "us-mn" to null, "us-mt" to null, "us-ne" to null,
        "us-nh" to null, "us-nj" to null, "us-or" to null, "us-tx" to null,
    )

    const val SOURCE = "https://www.foster.com/?p=12227"
    const val TEST_URL = "https://globalprivacycontrol.org/"

    fun covers(law: PrivacyLaw?): Boolean = law != null && law.id in LAWS

    fun status(c: GpcCase, now: Long): GpcStatus = when {
        c.fixedAt != null -> GpcStatus.FIXED
        c.complainedAt != null -> GpcStatus.COMPLAINED
        c.sentAt == null -> GpcStatus.NOT_SENT
        now >= c.sentAt + WAIT_DAYS * MS_PER_DAY -> GpcStatus.COMPLAIN
        else -> GpcStatus.WAITING
    }

    fun daysLeft(c: GpcCase, now: Long): Long? =
        c.sentAt?.let { Math.floorDiv(it + WAIT_DAYS * MS_PER_DAY - now + MS_PER_DAY - 1, MS_PER_DAY) }

    fun subject(c: GpcCase): String = "Global Privacy Control is not being honored on ${c.site}"

    fun notice(c: GpcCase, me: MemberDetails, law: PrivacyLaw): String {
        val name = me.fullName.ifBlank { "[your full name]" }
        val email = me.email.ifBlank { "[your email]" }
        return """
To the privacy team at ${c.site}:

I am ${law.resident}. My browser sends the Global Privacy Control signal. Under the ${law.law} (${law.citation}), a business must treat that signal as my request to opt out of the sale or sharing of my personal data and of targeted advertising.

On ${OptOutLetters.formatDate(c.flaggedAt)}, with the signal on, I visited ${c.site} and saw this: ${c.seen.trim().ifBlank { "[what you saw]" }}

Please honor the signal for me and for every visitor who sends it, and tell me within $WAIT_DAYS days what you have changed. If I hear nothing and nothing changes, I will raise it with the ${law.enforcer?.removePrefix("your ") ?: "state"}.

Name: $name
Email: $email

$name
""".trim()
    }

    fun complaint(c: GpcCase, me: MemberDetails, law: PrivacyLaw): String {
        val name = me.fullName.ifBlank { "[your full name]" }
        val sent = c.sentAt?.let { OptOutLetters.formatDate(it) } ?: "[date you sent it]"
        return """
Company: ${c.site}
Law: ${law.law} (${law.citation})

${c.site} does not honor the Global Privacy Control signal, which the ${law.law} requires businesses to treat as an opt-out. On ${OptOutLetters.formatDate(c.flaggedAt)}, with the signal on, I saw this: ${c.seen.trim()}

On $sent I told the company in writing${c.email?.let { " at $it" }.orEmpty()} and gave it $WAIT_DAYS days. As of today it has not fixed the problem or answered.

I ask the ${law.enforcer?.removePrefix("your ") ?: "state"} to look into whether ${c.site} is following the ${law.law}.

$name
""".trim()
    }
}
