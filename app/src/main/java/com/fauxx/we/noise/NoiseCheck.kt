package com.fauxx.we.noise

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Checks this phone's decoys for the patterns that make noise easy to filter out. Random,
 * evenly spaced, round-the-clock decoys were told apart from real searches almost every time
 * (Peddinti and Saxena, PETS 2010); decoys that look like a person's sessions hold up better.
 * Each check looks at the last week of the action log, on the phone.
 */
object NoiseCheck {

    data class Action(val timestamp: Long, val category: String, val detail: String)

    enum class Status { PASS, WARN, NOT_ENOUGH }

    data class Result(val id: String, val title: String, val status: Status, val value: String, val advice: String?)

    const val WEEK_MS = 7L * 86_400_000L
    const val MIN_ACTIONS = 50
    private const val SESSION_GAP_MS = 10L * 60_000L

    fun run(actions: List<Action>, zone: TimeZone = TimeZone.getDefault()): List<Result> {
        val a = actions.sortedBy { it.timestamp }
        if (a.size < MIN_ACTIONS) {
            return listOf(Result("enough", "Enough to check", Status.NOT_ENOUGH, "${a.size} actions this week",
                "Let it run for a few days, then check again."))
        }
        return listOf(night(a, zone), rhythm(a), sessions(a), repeats(a), spread(a))
    }

    /** Share of actions between 1 and 6 in the morning, local time. People mostly sleep then. */
    internal fun night(a: List<Action>, zone: TimeZone): Result {
        val cal = Calendar.getInstance(zone)
        val share = a.count { cal.timeInMillis = it.timestamp; cal.get(Calendar.HOUR_OF_DAY) in 1..5 }.toDouble() / a.size
        return Result("night", "Quiet at night", if (share <= 0.10) Status.PASS else Status.WARN, pct(share) + " between 1 and 6 AM",
            if (share <= 0.10) null else "Set active hours in Settings to end at bedtime, so decoys stop while you sleep.")
    }

    /**
     * How uneven the gaps between actions are (coefficient of variation). A timer gives even
     * gaps, close to 0; people come in bursts with long breaks, well above 1.
     */
    internal fun rhythm(a: List<Action>): Result {
        val gaps = a.zipWithNext { x, y -> (y.timestamp - x.timestamp).toDouble() }.filter { it > 0 }
        val cv = cv(gaps)
        return Result("rhythm", "Comes in bursts", if (cv >= 1.0) Status.PASS else Status.WARN, "gap variation %.2f".format(cv),
            if (cv >= 1.0) null else "Decoys are too evenly spaced. Low or Medium intensity in Settings leaves more breaks between sessions.")
    }

    /** Share of actions that follow one on the same topic within 10 minutes: themed sessions. */
    internal fun sessions(a: List<Action>): Result {
        val linked = a.zipWithNext().count { (x, y) ->
            y.category == x.category && y.timestamp - x.timestamp <= SESSION_GAP_MS
        }
        val share = linked.toDouble() / (a.size - 1)
        return Result("sessions", "Stays on a topic", if (share >= 0.30) Status.PASS else Status.WARN, pct(share) + " follow on the same topic",
            if (share >= 0.30) null else "Decoys jump between topics. Lower intensity, or joining a group, keeps them on one topic longer.")
    }

    /** Share of decoys that repeat an earlier one word for word. */
    internal fun repeats(a: List<Action>): Result {
        val dup = a.size - a.map { it.detail.trim().lowercase() }.toSet().size
        val share = dup.toDouble() / a.size
        return Result("repeats", "Few exact repeats", if (share <= 0.20) Status.PASS else Status.WARN, pct(share) + " repeated",
            if (share <= 0.20) null else "Many decoys repeat word for word, which is easy to spot.")
    }

    /**
     * How evenly actions spread across topics (normalised entropy, 0 to 1). People lean on a few
     * interests; an even spread across everything looks random.
     */
    internal fun spread(a: List<Action>): Result {
        val counts = a.groupingBy { it.category }.eachCount().values
        val k = counts.size
        val h = if (k <= 1) 0.0 else -counts.sumOf { c -> val p = c.toDouble() / a.size; p * ln(p) } / ln(k.toDouble())
        return Result("spread", "Has favourite topics", if (h <= 0.90) Status.PASS else Status.WARN, "evenness %.2f".format(h),
            if (h <= 0.90) null else "Decoys are spread evenly over every topic. Weighting a few topics up on the Targeting tab, or joining a group, gives them favourites.")
    }

    internal fun cv(xs: List<Double>): Double {
        if (xs.size < 2) return 0.0
        val mean = xs.average()
        if (mean == 0.0) return 0.0
        val sd = sqrt(xs.sumOf { (it - mean) * (it - mean) } / (xs.size - 1))
        return sd / mean
    }

    private fun pct(x: Double) = "${(x * 100).toInt()}%"
}
