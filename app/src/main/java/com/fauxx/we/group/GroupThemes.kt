package com.fauxx.we.group

import com.fauxx.data.querybank.CategoryPool
import java.security.MessageDigest

/**
 * Group mode's pure maths. Everyone who types the same group phrase gets the same weekly themes,
 * worked out on each phone from the phrase alone: nothing is sent anywhere and there is no server.
 *
 * Each phone then takes its own slice of those themes, its own share of the noise and its own
 * start time within the week, picked from a seed that never leaves the phone. That keeps a group's
 * phones from all doing the same thing at the same moment, which would make them easy to spot and
 * easy to filter. The wording of each search already differs per phone, since the query grammar is
 * seeded per install.
 *
 * Everything here is deterministic and independent of Kotlin's Random, so two app versions agree
 * on the same week's themes.
 */
object GroupThemes {

    /**
     * Themes a group may push. Sensitive categories (health, legal, money, politics, dating,
     * parenting and the like) are left out on purpose: a group campaign should never paint its
     * members as sick, in debt or in trouble.
     */
    val ALLOWED: List<CategoryPool> = listOf(
        CategoryPool.AUTOMOTIVE, CategoryPool.REAL_ESTATE, CategoryPool.TRAVEL,
        CategoryPool.HOME_IMPROVEMENT, CategoryPool.TECHNOLOGY, CategoryPool.GAMING,
        CategoryPool.FASHION, CategoryPool.OUTDOOR_RECREATION, CategoryPool.COOKING,
        CategoryPool.PETS, CategoryPool.SPORTS, CategoryPool.MUSIC, CategoryPool.CRAFTS,
        CategoryPool.HISTORY, CategoryPool.BUSINESS, CategoryPool.ENTERTAINMENT,
        CategoryPool.FOOD, CategoryPool.AGRICULTURE, CategoryPool.SCIENCE, CategoryPool.ACADEMIC,
    )

    /**
     * Themes few people push, so a small group's signal stands out instead of drowning in what
     * everyone already searches for. Research on collective data action found that a group under
     * 0.5% of the data can plant a rare signal (Hardt et al. 2023, arXiv 2302.04262), and that rival
     * campaigns running at once cut each other's effect (Karan et al. 2025, arXiv 2505.00195).
     * Each week has [RARE_PER_WEEK] of these, and every phone's slice carries them.
     */
    val RARE: List<CategoryPool> = listOf(
        CategoryPool.AGRICULTURE, CategoryPool.CRAFTS, CategoryPool.HISTORY,
        CategoryPool.ACADEMIC, CategoryPool.SCIENCE, CategoryPool.OUTDOOR_RECREATION,
    )

    /**
     * Everyone who joins with this phrase shares one calendar, so groups add up instead of
     * pulling in different directions.
     */
    const val PUBLIC_PHRASE = "i am therefore we are public calendar"

    const val THEMES_PER_WEEK = 4
    const val RARE_PER_WEEK = 2
    const val MIN_SHARE = 0.15f
    const val MAX_SHARE = 0.30f
    const val MAX_START_OFFSET_HOURS = 72
    const val MIN_PHRASE_LENGTH = 8

    private const val MS_PER_DAY = 86_400_000L
    private const val MS_PER_HOUR = 3_600_000L

    /** Trim, lower-case and collapse runs of whitespace, so "Blue  Fox " and "blue fox" match. */
    fun normalizePhrase(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Short code people can compare to check they typed the same phrase. Shows nothing of it. */
    fun groupCode(phrase: String): String =
        sha256Hex("iatwa-group-v1|" + normalizePhrase(phrase)).take(8).chunked(4).joinToString("-")

    /** Week number counted from Monday 1970-01-05 in UTC, so every phone rolls over together. */
    fun weekIndex(nowMillis: Long): Long = Math.floorDiv(Math.floorDiv(nowMillis, MS_PER_DAY) + 3, 7)

    /** When [week] starts, in epoch millis (Monday 00:00 UTC). */
    fun weekStartMillis(week: Long): Long = (week * 7 - 3) * MS_PER_DAY

    /** The group's themes for [week]: the same on every phone with the same phrase. */
    fun weekThemes(phrase: String, week: Long): List<CategoryPool> {
        val p = normalizePhrase(phrase)
        val rare = RARE.sortedBy { sha256Hex("$p|$week|${it.name}") }.take(RARE_PER_WEEK)
        val common = (ALLOWED - RARE.toSet())
            .sortedBy { sha256Hex("$p|$week|${it.name}") }
            .take(THEMES_PER_WEEK - RARE_PER_WEEK)
        return rare + common
    }

    /** What this phone does for the group in [week]. */
    fun phonePlan(phrase: String, installSeed: String, week: Long): PhonePlan {
        val themes = weekThemes(phrase, week)
        val bytes = sha256("$installSeed|${normalizePhrase(phrase)}|$week")
        val sliceSize = 2 + (bytes[0].toInt() and 0xFF) % 2 // 2 or 3
        // The rare themes always go in; a three-theme slice adds one of the common ones.
        val rare = themes.filter { it in RARE }
        val common = themes.filterNot { it in RARE }.sortedBy { sha256Hex("$installSeed|$week|${it.name}") }
        val slice = (rare + common).take(sliceSize)
        val shareFraction = ((bytes[1].toInt() and 0xFF) / 255f)
        val share = MIN_SHARE + (MAX_SHARE - MIN_SHARE) * shareFraction
        val offsetHours = ((bytes[2].toInt() and 0xFF) shl 8 or (bytes[3].toInt() and 0xFF)) %
            (MAX_START_OFFSET_HOURS + 1)
        return PhonePlan(
            week = week,
            groupThemes = themes,
            slice = slice,
            share = share,
            startsAtMillis = weekStartMillis(week) + offsetHours * MS_PER_HOUR,
        )
    }

    /**
     * Mix the group's slice into a normalized weight map. [share] of the total moves to the slice,
     * split evenly across it; the rest keeps its shape. The result still sums to 1.
     */
    fun blend(weights: Map<CategoryPool, Float>, slice: List<CategoryPool>, share: Float): Map<CategoryPool, Float> {
        if (slice.isEmpty() || share <= 0f) return weights
        val s = share.coerceIn(0f, 1f)
        val each = s / slice.size
        return CategoryPool.values().associateWith { cat ->
            val base = (1f - s) * (weights[cat] ?: 0f)
            if (cat in slice) base + each else base
        }
    }

    private fun sha256(s: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))

    private fun sha256Hex(s: String): String = sha256(s).joinToString("") { "%02x".format(it) }
}

/** One phone's part in one week of a group campaign. */
data class PhonePlan(
    val week: Long,
    val groupThemes: List<CategoryPool>,
    val slice: List<CategoryPool>,
    val share: Float,
    val startsAtMillis: Long,
)

/** What the targeting engine mixes in right now, or nothing. */
data class GroupBlend(val slice: List<CategoryPool>, val share: Float)
