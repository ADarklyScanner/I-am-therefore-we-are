package com.fauxx.we.settlements

import com.google.gson.Gson
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** A privacy settlement that pays people. The member files; the app never does. */
data class Settlement(
    val id: String,
    val name: String,
    val qualifies: String,
    /** Two-letter US states; empty means anywhere in the US. */
    val states: List<String>?,
    /** Apps whose presence on this phone suggests the member used the service. */
    val packages: List<String>?,
    /** True when using an Android phone is itself the qualifying act. */
    val android: Boolean?,
    /** Last day to claim, yyyy-MM-dd, or null when there is no claim deadline. */
    val deadline: String?,
    val claimForm: Boolean?,
    val payout: String,
    val officialUrl: String,
    val sourceUrl: String,
    val note: String?,
)

data class SettlementList(val checked: String, val settlements: List<Settlement>)

enum class MatchReason { APP_INSTALLED, STATE, ANDROID }

data class SettlementMatch(val settlement: Settlement, val reasons: Set<MatchReason>, val daysLeft: Long?) {
    val likely: Boolean get() = reasons.isNotEmpty()
}

object Settlements {
    private const val MS_PER_DAY = 86_400_000L

    fun parse(json: String): SettlementList = Gson().fromJson(json, SettlementList::class.java)

    /** End of the deadline day in Pacific time, where most US settlement administrators count it. */
    fun deadlineMillis(s: Settlement): Long? = s.deadline?.let {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("America/Los_Angeles") }
            .parse(it)?.time?.plus(MS_PER_DAY - 1)
    }

    /** Two-letter state from a letters region id such as "us-nv"; null outside the US. */
    fun stateOf(regionId: String): String? =
        regionId.lowercase().takeIf { it.startsWith("us-") && it.length == 5 }?.substring(3)?.uppercase()

    /**
     * Open settlements, the ones that look like they fit this member first, then by deadline.
     * [regionId] is the member's letters region; [installed] says whether a package is on the phone.
     */
    fun match(list: SettlementList, regionId: String, installed: (String) -> Boolean, now: Long): List<SettlementMatch> {
        val state = stateOf(regionId)
        val inUs = regionId.lowercase().startsWith("us-")
        return list.settlements.mapNotNull { s ->
            val end = deadlineMillis(s)
            if (end != null && now > end) return@mapNotNull null
            val reasons = buildSet {
                if (s.packages.orEmpty().any(installed)) add(MatchReason.APP_INSTALLED)
                if (state != null && state in s.states.orEmpty()) add(MatchReason.STATE)
                if (s.android == true && inUs) add(MatchReason.ANDROID)
            }
            val days = end?.let { Math.floorDiv(it - now, MS_PER_DAY) }
            SettlementMatch(s, reasons, days)
        }.sortedWith(compareByDescending<SettlementMatch> { it.likely }.thenBy { it.daysLeft ?: Long.MAX_VALUE })
    }
}
