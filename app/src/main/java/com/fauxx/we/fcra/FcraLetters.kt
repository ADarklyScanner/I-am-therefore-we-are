package com.fauxx.we.fcra

import com.fauxx.we.shadow.ReportingCompany
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * The member's own details for mailed letters to screening companies. Kept only on this phone and
 * only used to fill in letters. The Social Security number is never asked for or stored: letters
 * leave a blank for it, to be written in by hand on the printed page.
 */
data class FcraMember(
    val fullName: String = "",
    val otherNames: String = "",
    /** One line per address line. */
    val address: String = "",
    val previousAddresses: String = "",
    val birthDate: String = "",
    val phone: String = "",
    val email: String = "",
)

/** Why the copy of the file should be free. Each maps to a part of 15 U.S.C. § 1681j. */
enum class FreeReason(val label: String, val citation: String) {
    ANNUAL("Free yearly copy", "15 U.S.C. § 1681j(a)(1)(C)"),
    DENIED("I was turned down, or charged more, because of a report", "15 U.S.C. § 1681j(b)"),
    JOB_SEEKING("I'm out of work and looking for a job in the next 60 days", "15 U.S.C. § 1681j(c)(1)"),
    PUBLIC_ASSISTANCE("I get public assistance", "15 U.S.C. § 1681j(c)(2)"),
    FRAUD("I think the file is wrong because of fraud or identity theft", "15 U.S.C. § 1681j(c)(3)"),
}

/** What's wrong with an item. Each gives one plain sentence in the letter. */
enum class Problem(val label: String) {
    NOT_MINE("Not mine"),
    NEVER_HAPPENED("Never happened"),
    WRONG_DETAILS("Wrong details (dates, amounts, names)"),
    PAID_OR_SETTLED("Paid, settled or closed, but shown as owed"),
    DISMISSED("Dismissed, sealed or decided in my favor"),
    TOO_OLD("Too old to report"),
    IDENTITY_THEFT("Identity theft"),
    OTHER("Something else"),
}

/** One thing in the file the member says is wrong. */
data class DisputeItem(
    /** What the item is, as it appears on the report: for example "Eviction filing, 2021". */
    val what: String = "",
    val problem: Problem = Problem.NOT_MINE,
    /** Why it's wrong, in the member's own words. */
    val why: String = "",
)

enum class LetterKind { REQUEST, DISPUTE }

/** A letter the member wrote, kept on this phone so the dates can be tracked. */
data class FcraLetter(
    val id: String = UUID.randomUUID().toString(),
    val companyId: String,
    val kind: LetterKind,
    val createdAt: Long,
    val reason: FreeReason? = null,
    /** For [FreeReason.DENIED]: who turned the member down, and when the notice came. */
    val deniedBy: String = "",
    val noticeDate: String = "",
    val items: List<DisputeItem> = emptyList(),
    /** Copies the member will put in the envelope, one per line. */
    val enclosures: List<String> = emptyList(),
    val mailedAt: Long? = null,
    /** The day the certified mail receipt says it arrived. */
    val deliveredAt: Long? = null,
    val answeredAt: Long? = null,
)

enum class DisputeStatus { NOT_MAILED, IN_THE_MAIL, WAITING, ANSWERED, OVERDUE }

object FcraLetters {
    const val DAY_MS = 86_400_000L

    /** Days the company has to finish a dispute after it gets it (15 U.S.C. § 1681i(a)(1)(A)). */
    const val DISPUTE_DAYS = 30

    /** Days we allow for the mail when there's no delivery date yet. */
    const val MAIL_DAYS = 5

    /** Days after an adverse action notice to ask for the free copy (15 U.S.C. § 1681j(b)). */
    const val DENIAL_WINDOW_DAYS = 60

    const val SSN_BLANK = "Social Security number: ______________________ (written in by hand)"
    const val SIGNATURE_BLANK = "______________________________ (signature)"

    /** Shown in the app beside every letter. Not part of the letter. */
    val MAILING_TIPS = listOf(
        "Write your Social Security number in by hand on the printed copy. The app never stores it.",
        "Sign it by hand.",
        "Send copies of your ID and papers, never the originals.",
        "Keep a copy of the letter and everything you put in the envelope.",
        "Send it by certified mail with a return receipt, and keep the receipt. It proves when they got it.",
    )

    /** Suggested copies to send, by kind of letter. The member picks which to include. */
    fun suggestedEnclosures(kind: LetterKind, reason: FreeReason?): List<String> = buildList {
        add("Copy of my driver's license or state ID")
        add("Copy of a bill or letter showing my current mailing address")
        if (kind == LetterKind.REQUEST && reason == FreeReason.DENIED) add("Copy of the notice that turned me down")
        if (kind == LetterKind.DISPUTE) add("Copies of papers that show the item is wrong")
        if (reason == FreeReason.FRAUD) add("Copy of my identity theft report")
    }

    fun recipient(company: ReportingCompany, kind: LetterKind): List<String> =
        company.mail?.address(kind == LetterKind.DISPUTE) ?: listOf(company.name, "[mailing address]")

    fun subject(letter: FcraLetter): String = when (letter.kind) {
        LetterKind.REQUEST -> "Request for a free copy of my consumer file (15 U.S.C. §§ 1681g and 1681j)"
        LetterKind.DISPUTE -> "Dispute of information in my consumer file (15 U.S.C. § 1681i)"
    }

    /** True when the notice date is known and more than 60 days old (the free copy may be gone). */
    fun deniedTooLongAgo(noticeMillis: Long?, now: Long): Boolean =
        noticeMillis != null && now - noticeMillis > DENIAL_WINDOW_DAYS * DAY_MS

    // ------------------------------------------------------------------ letters

    fun requestLetter(company: ReportingCompany, me: FcraMember, letter: FcraLetter, today: Long): String {
        val reason = letter.reason ?: FreeReason.ANNUAL
        val why = when (reason) {
            FreeReason.ANNUAL ->
                "I ask for this copy free of charge, as the once-a-year free copy under ${reason.citation}. " +
                    "If you say that section doesn't apply to you, please tell me in writing before charging me any fee."
            FreeReason.DENIED -> {
                val who = letter.deniedBy.ifBlank { "[who turned you down]" }
                val date = letter.noticeDate.ifBlank { "[date of the notice]" }
                "I ask for this copy free of charge under ${reason.citation}. $who took adverse action against me " +
                    "based on a report, and I got the notice on $date. This request is within $DENIAL_WINDOW_DAYS days of that notice."
            }
            FreeReason.JOB_SEEKING ->
                "I ask for this copy free of charge under ${reason.citation}. I am unemployed and intend to apply for employment in the next 60 days."
            FreeReason.PUBLIC_ASSISTANCE ->
                "I ask for this copy free of charge under ${reason.citation}. I am a recipient of public welfare assistance."
            FreeReason.FRAUD ->
                "I ask for this copy free of charge under ${reason.citation}. I have reason to believe my file contains inaccurate information because of fraud."
        }
        val body = """
Under 15 U.S.C. § 1681g, please send me a complete copy of my consumer file, including:
- All information in my file at the time you get this request.
- The sources of that information.
- Everyone who got a report about me: in the last 2 years for employment purposes, and in the last year for any other purpose, with their names and addresses.
- Any score or rating you made about me, if you have one.

$why

Please send the copy by mail to the address above.
""".trim()
        return wrap(company, me, letter, today, body)
    }

    fun disputeLetter(company: ReportingCompany, me: FcraMember, letter: FcraLetter, today: Long): String {
        val items = letter.items.filter { it.what.isNotBlank() || it.why.isNotBlank() }
        val list = if (items.isEmpty()) "1. [the item, as it appears on the report]\n   [what's wrong with it and why]"
        else items.mapIndexed { i, it ->
            val what = it.what.ifBlank { "[the item, as it appears on the report]" }
            val why = it.why.trim().let { w -> if (w.isEmpty()) "" else "\n   $w" }
            "${i + 1}. $what\n   ${sentence(it.problem)}$why"
        }.joinToString("\n\n")
        val theft = if (items.any { it.problem == Problem.IDENTITY_THEFT })
            "\n\nFor the items I mark as identity theft, I also ask you to block them under 15 U.S.C. § 1681c-2. I have enclosed my identity theft report and proof of my identity."
        else ""
        val body = """
I dispute the following information in my file. It is inaccurate or incomplete:

$list$theft

Under 15 U.S.C. § 1681i, please:
- Reinvestigate these items free of charge and finish within 30 days of getting this letter.
- Tell the company that gave you each item about this dispute within 5 business days, and send it everything I have enclosed.
- Delete or correct each item that is wrong, incomplete or that can't be verified, and don't put it back without telling me.
- Send me the results in writing, with a new copy of my file, within 5 business days of finishing.
- Describe how you reinvestigated, including the name, address and phone number of anyone you contacted.
- Send the corrected report to anyone who got a report about me in the last 2 years for employment, or in the last 6 months for any other purpose, as 15 U.S.C. § 1681i(d) allows me to ask.

15 U.S.C. § 1681e(b) requires you to follow reasonable procedures to assure the maximum possible accuracy of what you report about me.

Please answer by mail to the address above.
""".trim()
        return wrap(company, me, letter, today, body)
    }

    private fun sentence(problem: Problem): String = when (problem) {
        Problem.NOT_MINE -> "This is not mine. It belongs to someone else."
        Problem.NEVER_HAPPENED -> "This never happened."
        Problem.WRONG_DETAILS -> "The details are wrong."
        Problem.PAID_OR_SETTLED -> "This was paid, settled or closed, but it is reported as still owed or open."
        Problem.DISMISSED -> "This case was dismissed, sealed or decided in my favor, and the report doesn't say so."
        Problem.TOO_OLD -> "This is older than the time limits in 15 U.S.C. § 1681c(a) allow for this kind of item."
        Problem.IDENTITY_THEFT -> "This is the result of identity theft. I did not do this."
        Problem.OTHER -> "This is inaccurate."
    }

    private fun wrap(company: ReportingCompany, me: FcraMember, letter: FcraLetter, today: Long, body: String): String {
        val name = me.fullName.trim().ifBlank { "[your full name]" }
        val address = me.address.lines().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("[your mailing address]") }
        val details = buildList {
            add("Full name: $name")
            if (me.otherNames.isNotBlank()) add("Other names I have used: ${me.otherNames.trim()}")
            add("Current mailing address: ${address.joinToString(", ")}")
            if (me.previousAddresses.isNotBlank()) add("Addresses in the past 2 years: ${oneLine(me.previousAddresses)}")
            add("Date of birth: ${me.birthDate.trim().ifBlank { "[your date of birth]" }}")
            add(SSN_BLANK)
            if (me.phone.isNotBlank()) add("Phone: ${me.phone.trim()}")
            if (me.email.isNotBlank()) add("Email: ${me.email.trim()}")
        }
        val enclosed = letter.enclosures.filter { it.isNotBlank() }
        val enclosedText = if (enclosed.isEmpty()) "" else
            "\n\nEnclosed (copies, not originals):\n" + enclosed.joinToString("\n") { "- ${it.trim()}" }
        return buildString {
            append(name).append('\n')
            address.forEach { append(it).append('\n') }
            append('\n').append(formatDate(today)).append("\n\n")
            recipient(company, letter.kind).forEach { append(it).append('\n') }
            append('\n').append("Re: ").append(subject(letter)).append("\n\n")
            append("To ${company.name}:\n\n")
            append(body)
            append("\n\nPlease use these details to find my file:\n")
            details.forEach { append(it).append('\n') }
            append(enclosedText.trimStart('\n').let { if (it.isEmpty()) "" else "\n$it\n" })
            append("\nSincerely,\n\n\n").append(SIGNATURE_BLANK).append('\n').append(name).append('\n')
        }.trimEnd() + "\n"
    }

    private fun oneLine(text: String): String =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("; ")

    // ------------------------------------------------------------------ dates

    /** When the company's 30 days run out: from delivery if known, else mailing plus a few days. */
    fun disputeDue(letter: FcraLetter): Long? {
        if (letter.kind != LetterKind.DISPUTE) return null
        val start = letter.deliveredAt ?: letter.mailedAt?.plus(MAIL_DAYS * DAY_MS) ?: return null
        return start + DISPUTE_DAYS * DAY_MS
    }

    fun status(letter: FcraLetter, now: Long): DisputeStatus {
        val due = disputeDue(letter)
        return when {
            letter.answeredAt != null -> DisputeStatus.ANSWERED
            letter.mailedAt == null -> DisputeStatus.NOT_MAILED
            due != null && now > due -> DisputeStatus.OVERDUE
            letter.deliveredAt == null -> DisputeStatus.IN_THE_MAIL
            else -> DisputeStatus.WAITING
        }
    }

    fun daysLeft(letter: FcraLetter, now: Long): Long? =
        disputeDue(letter)?.let { Math.floorDiv(it - now + DAY_MS - 1, DAY_MS) }

    fun formatDate(millis: Long, zone: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("MMMM d, yyyy", Locale.US).apply { timeZone = zone }.format(Date(millis))

    // ------------------------------------------------------------------ printing

    /** The letter as a plain printable page. Everything is escaped; nothing loads from anywhere. */
    fun html(text: String): String {
        val escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        return """<!DOCTYPE html><html><head><meta charset="utf-8">""" +
            """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">""" +
            """<style>@page{margin:2.2cm}body{font-family:serif;font-size:12pt;line-height:1.45;color:#000;background:#fff}""" +
            """pre{white-space:pre-wrap;font-family:inherit;margin:0}</style></head><body><pre>$escaped</pre></body></html>"""
    }
}
