package com.fauxx.we.shadow

import com.google.gson.Gson

/**
 * Specialty consumer reporting companies: the tenant, job, bank, insurance and other files kept
 * on people besides their credit report. US law gives a free copy of each file once a year, and
 * some companies take a freeze or an opt-out. Data from the CFPB's published list.
 */
data class ReportingCompany(
    val id: String,
    val category: String,
    val name: String,
    val website: String,
    val phone: String?,
    /** The CFPB list mentions a security freeze or an opt-out for this company. */
    val freezeOrOptOut: Boolean,
    val note: String? = null,
) {
    /** The first phone number, as digits, for the dialer. */
    val dialNumber: String?
        get() = phone?.let { Regex("""\d{3}-\d{3}-\d{4}""").find(it)?.value?.replace("-", "") }
}

data class ReportingList(
    val source: String,
    val sourceName: String,
    val asOf: String,
    val companies: List<ReportingCompany>,
)

object ShadowFiles {
    const val YEAR_MS = 365L * 86_400_000L

    fun parse(json: String): ReportingList = Gson().fromJson(json, ReportingList::class.java)

    /** When the member can ask again: a year after the last request. */
    fun dueAt(askedAt: Long): Long = askedAt + YEAR_MS

    fun isDue(askedAt: Long?, now: Long): Boolean = askedAt == null || now >= dueAt(askedAt)

    /** Stored as "id|millis" strings. */
    fun decode(stored: Set<String>): Map<String, Long> = stored.mapNotNull {
        val id = it.substringBeforeLast('|', "")
        val at = it.substringAfterLast('|').toLongOrNull()
        if (id.isEmpty() || at == null) null else id to at
    }.toMap()

    fun encode(map: Map<String, Long>): Set<String> = map.map { (id, at) -> "$id|$at" }.toSet()
}
