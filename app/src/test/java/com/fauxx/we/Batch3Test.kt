package com.fauxx.we

import com.fauxx.we.cart.SameCart
import com.fauxx.we.meta.OffMetaActivity
import com.fauxx.we.noise.NoiseCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class Batch3Test {

    private val utc = TimeZone.getTimeZone("UTC")
    private val hour = 3_600_000L

    private fun status(results: List<NoiseCheck.Result>, id: String) = results.first { it.id == id }.status

    @Test
    fun `a steady round-the-clock timer fails the noise check`() {
        val cats = listOf("A", "B", "C", "D", "E", "F")
        val actions = (0 until 300).map { i ->
            NoiseCheck.Action(i * 30 * 60_000L, cats[i % cats.size], "query ${i % 20}")
        }
        val r = NoiseCheck.run(actions, utc)
        assertEquals(5, r.size)
        assertEquals(NoiseCheck.Status.WARN, status(r, "night"))
        assertEquals(NoiseCheck.Status.WARN, status(r, "rhythm"))
        assertEquals(NoiseCheck.Status.WARN, status(r, "sessions"))
        assertEquals(NoiseCheck.Status.WARN, status(r, "repeats"))
        assertEquals(NoiseCheck.Status.WARN, status(r, "spread"))
    }

    @Test
    fun `daytime themed sessions pass the noise check`() {
        val rnd = Random(7)
        val actions = mutableListOf<NoiseCheck.Action>()
        var n = 0
        for (day in 0 until 7) {
            for (session in 0 until 6) {
                val start = day * 24 * hour + (9 + session * 2) * hour + rnd.nextLong(0, hour)
                val cat = if (rnd.nextInt(10) < 6) "COOKING" else listOf("TRAVEL", "SPORTS", "MUSIC")[rnd.nextInt(3)]
                var t = start
                repeat(3 + rnd.nextInt(4)) {
                    actions += NoiseCheck.Action(t, cat, "search ${n++}")
                    t += rnd.nextLong(30_000, 4 * 60_000)
                }
            }
        }
        val r = NoiseCheck.run(actions, utc)
        assertTrue(r.joinToString { "${it.id}=${it.status} ${it.value}" }, r.all { it.status == NoiseCheck.Status.PASS })
    }

    @Test
    fun `too little data says wait`() {
        val r = NoiseCheck.run(List(10) { NoiseCheck.Action(it * hour, "A", "x$it") }, utc)
        assertEquals(listOf(NoiseCheck.Status.NOT_ENOUGH), r.map { it.status })
    }

    private val offMetaJson = """
        {"off_facebook_activity_v2": [
          {"name": "LiveRamp", "events": [{"id": 1, "type": "CUSTOM", "timestamp": 1}, {"id": 2, "type": "CUSTOM", "timestamp": 2}]},
          {"name": "Caf\u00c3\u00a9 Shop", "events": [{"id": 3, "type": "PURCHASE", "timestamp": 3}]},
          {"name": "", "events": []}
        ]}
    """.trimIndent()

    @Test
    fun `off-Meta file gives company names and counts`() {
        val s = OffMetaActivity.parse(offMetaJson)
        assertEquals(listOf("LiveRamp" to 2, "Café Shop" to 1), s.map { it.name to it.events })
        assertTrue(OffMetaActivity.shareText(s).startsWith("2 companies"))
    }

    @Test
    fun `off-Meta file is found inside the download zip`() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("your_facebook_activity/posts/your_posts.json"))
                z.write("""[{"name": "Not a company", "events": [1]}]""".toByteArray())
                z.putNextEntry(ZipEntry("apps_and_websites_off_of_facebook/your_activity_off_meta_technologies.json"))
                z.write(offMetaJson.toByteArray())
            }
        }.toByteArray()
        val s = OffMetaActivity.read(ByteArrayInputStream(bytes), isZip = true)
        assertEquals(listOf("LiveRamp", "Café Shop"), s.map { it.name })
        assertTrue(OffMetaActivity.isOffMetaFile("x/off-facebook_activity.json"))
        assertFalse(OffMetaActivity.isOffMetaFile("x/your_posts.json"))
    }

    @Test
    fun `same cart lists match within a group and week`() {
        val a = SameCart.weekItems("our group phrase", 3000)
        assertEquals(SameCart.ITEMS_PER_WEEK, a.size)
        assertEquals(a, SameCart.weekItems("  Our   group PHRASE ", 3000))
        assertTrue(a != SameCart.weekItems("our group phrase", 3001))
        assertEquals(SameCart.weekItems(null, 3000), SameCart.weekItems("i am therefore we are public calendar", 3000))
    }

    @Test
    fun `same cart codes round trip and show different prices`() {
        assertEquals(349, SameCart.parsePrice("\$3.49"))
        assertEquals(300, SameCart.parsePrice("3"))
        assertEquals(null, SameCart.parsePrice("abc"))
        val week = 3000L
        val base = List(SameCart.ITEMS_PER_WEEK) { 100 + it }
        val me = SameCart.Entry(week, "Insta cart!", "Reno", base)
        val them = SameCart.Entry(week, "Insta cart", "reno", base.mapIndexed { i, c -> if (i == 0) c + 50 else c }.toMutableList<Int?>().also { it[1] = null })
        val text = "hey here's mine: ${SameCart.encode(them)} and an old one ${SameCart.encode(them.copy(week = 2999))}"
        val decoded = SameCart.decodeAll(text)
        assertEquals(2, decoded.size)
        assertEquals("Insta cart", decoded[0].store)
        val cmp = SameCart.compare(decoded + SameCart.decodeAll(SameCart.encode(me)), null, week)
        assertEquals(1, cmp.size)
        assertEquals(2, cmp[0].people)
        assertEquals(1, cmp[0].differing)
        assertEquals(SameCart.ITEMS_PER_WEEK - 1, cmp[0].items.size)
        assertEquals("\$1.00", SameCart.money(100))
    }
}
