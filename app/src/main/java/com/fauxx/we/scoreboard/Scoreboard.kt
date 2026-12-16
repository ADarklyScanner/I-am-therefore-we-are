package com.fauxx.we.scoreboard

import com.fauxx.data.querybank.CategoryPool
import com.fauxx.targeting.layer2.ProfileSnapshot
import com.fauxx.targeting.layer2.SnapshotSeries
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** How one platform's view of the member changed between the first and the latest import. */
data class PlatformScore(
    val platform: String,
    val firstAt: Long,
    val latestAt: Long,
    val imports: Int,
    val before: Set<CategoryPool>,
    val after: Set<CategoryPool>,
    /** Categories this phone has sent noise for since the first import. */
    val pushed: Set<CategoryPool>,
) {
    val gained: Set<CategoryPool> get() = after - before
    val lost: Set<CategoryPool> get() = before - after
    /** New interests the platform picked up that match noise this phone sent. */
    val landed: Set<CategoryPool> get() = gained intersect pushed
    /** Share of the latest profile that wasn't there at the start. */
    val newShare: Float get() = if (after.isEmpty()) 0f else gained.size.toFloat() / after.size
}

object Scoreboard {
    private val gson = Gson()
    private val listType = object : TypeToken<List<String>>() {}.type

    fun categories(snapshot: ProfileSnapshot): Set<CategoryPool> =
        runCatching { gson.fromJson<List<String>>(snapshot.scrapedCategoriesJson, listType) }
            .getOrNull().orEmpty()
            .mapNotNull { name -> CategoryPool.values().firstOrNull { it.name == name } }
            .toSet()

    /**
     * One score per platform with at least two imports of the member's own (poisoned) account.
     * [pushedSince] gives the categories this phone sent noise for after a time.
     */
    fun compute(
        snapshots: List<ProfileSnapshot>,
        pushedSince: (Long) -> Set<CategoryPool>,
    ): List<PlatformScore> = snapshots
        .filter { it.series == SnapshotSeries.POISONED }
        .groupBy { it.platformName }
        .mapNotNull { (platform, rows) ->
            val sorted = rows.sortedBy { it.capturedAt }
            if (sorted.size < 2) return@mapNotNull null
            val first = sorted.first()
            val last = sorted.last()
            PlatformScore(
                platform = platform,
                firstAt = first.capturedAt,
                latestAt = last.capturedAt,
                imports = sorted.size,
                before = categories(first),
                after = categories(last),
                pushed = pushedSince(first.capturedAt),
            )
        }
        .sortedBy { it.platform }

    /** Platforms with only one import so far: they need a second one to score. */
    fun waiting(snapshots: List<ProfileSnapshot>): List<String> = snapshots
        .filter { it.series == SnapshotSeries.POISONED }
        .groupBy { it.platformName }
        .filterValues { it.size == 1 }
        .keys.sorted()
}
