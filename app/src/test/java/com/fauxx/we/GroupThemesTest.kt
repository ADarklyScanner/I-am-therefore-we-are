package com.fauxx.we

import com.fauxx.data.querybank.CategoryPool
import com.fauxx.we.group.GroupThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupThemesTest {

    private val week = GroupThemes.weekIndex(1_797_000_000_000L)

    @Test
    fun `same phrase gives the same themes however it is typed`() {
        assertEquals(
            GroupThemes.weekThemes("Blue  Fox River", week),
            GroupThemes.weekThemes(" blue fox river ", week),
        )
        assertEquals(GroupThemes.groupCode("Blue Fox River"), GroupThemes.groupCode("blue fox  river"))
    }

    @Test
    fun `themes are allowed, distinct and change between weeks`() {
        val a = GroupThemes.weekThemes("blue fox river", week)
        assertEquals(GroupThemes.THEMES_PER_WEEK, a.toSet().size)
        assertTrue(GroupThemes.ALLOWED.containsAll(a))
        val weeks = (0 until 8).map { GroupThemes.weekThemes("blue fox river", week + it) }.toSet()
        assertTrue(weeks.size > 1)
    }

    @Test
    fun `every week has two rare themes and every phone pushes them`() {
        for (w in 0 until 10) {
            val themes = GroupThemes.weekThemes("blue fox river", week + w)
            val rare = themes.filter { it in GroupThemes.RARE }
            assertEquals(GroupThemes.RARE_PER_WEEK, rare.size)
            val plan = GroupThemes.phonePlan("blue fox river", "seed-$w", week + w)
            assertTrue(plan.slice.containsAll(rare))
        }
        assertTrue(GroupThemes.ALLOWED.containsAll(GroupThemes.RARE))
        assertTrue(GroupThemes.normalizePhrase(GroupThemes.PUBLIC_PHRASE).length >= GroupThemes.MIN_PHRASE_LENGTH)
    }

    @Test
    fun `sensitive categories are never group themes`() {
        listOf(CategoryPool.MEDICAL, CategoryPool.LEGAL, CategoryPool.POLITICS, CategoryPool.FINANCE,
            CategoryPool.RELATIONSHIPS_DATING, CategoryPool.PARENTING).forEach {
            assertTrue(it !in GroupThemes.ALLOWED)
        }
    }

    @Test
    fun `each phone gets its own slice, share and start inside the group themes`() {
        val plans = (1..20).map { GroupThemes.phonePlan("blue fox river", "seed-$it", week) }
        plans.forEach { p ->
            assertTrue(p.slice.size in 2..3)
            assertTrue(p.groupThemes.containsAll(p.slice))
            assertTrue(p.share in GroupThemes.MIN_SHARE..GroupThemes.MAX_SHARE)
            val start = GroupThemes.weekStartMillis(week)
            assertTrue(p.startsAtMillis in start..start + GroupThemes.MAX_START_OFFSET_HOURS * 3_600_000L)
        }
        assertTrue(plans.map { it.startsAtMillis }.toSet().size > 5)
        assertTrue(plans.map { it.slice.toSet() }.toSet().size > 1)
    }

    @Test
    fun `week starts on a Monday at midnight UTC`() {
        // 2026-12-14 was a Monday.
        val monday = java.time.LocalDate.of(2026, 12, 14).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val w = GroupThemes.weekIndex(monday)
        assertEquals(monday, GroupThemes.weekStartMillis(w))
        assertEquals(w, GroupThemes.weekIndex(monday + 6 * 86_400_000L + 86_399_999L))
        assertNotEquals(w, GroupThemes.weekIndex(monday - 1))
    }

    @Test
    fun `blend keeps the total and gives the slice its share`() {
        val uniform = CategoryPool.values().associateWith { 1f / CategoryPool.values().size }
        val slice = listOf(CategoryPool.TRAVEL, CategoryPool.PETS)
        val out = GroupThemes.blend(uniform, slice, 0.2f)
        assertEquals(1f, out.values.sum(), 1e-4f)
        val sliceShare = slice.sumOf { out.getValue(it).toDouble() }
        assertTrue(sliceShare >= 0.2)
    }
}
