package com.fauxx.we

import com.fauxx.we.apps.SdkScanner
import com.fauxx.we.letters.CompanyDirectory
import com.fauxx.we.letters.Csv
import com.fauxx.we.shadow.ShadowFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Batch2Test {

    @Test
    fun `bundled company list reads and searches`() {
        val dir = CompanyDirectory(CompanyDirectory.parseBundled(File("src/main/assets/companies.json").readText()))
        assertTrue(dir.companies.size > 1000)
        assertTrue(dir.companies.all { "@" in it.email })
        val acxiom = dir.search("acxiom", "uk")
        assertTrue(acxiom.isNotEmpty())
        assertTrue(acxiom.first().countries.contains("gb"))
        assertEquals(emptyList<Any>(), dir.search("a", null))
    }

    @Test
    fun `california registry csv reads by header`() {
        val csv = "Broker ID,Data broker name:,\"Doing Business As (DBA), if applicable:\",Data broker primary website:,Data broker primary contact email address:,Phone\n" +
            "1000,01Advertising Inc.,,https://www.01advertising.com,privacy@01advertising.com,9496099696\n" +
            "1001,\"Swarm Holdings, Inc.\",The Swarm,www.theswarm.com,privacy@theswarm.com,4153669903\n" +
            "1002,No Email LLC,,x.com,,1\n"
        val list = CompanyDirectory.parseCalifornia(csv)
        assertEquals(2, list.size)
        assertEquals("The Swarm (Swarm Holdings, Inc.)", list[1].name)
        assertEquals("https://www.theswarm.com", list[1].website)
        assertEquals(listOf("us"), list[0].countries)
    }

    @Test
    fun `csv handles quotes and line breaks`() {
        val rows = Csv.parse("a,\"b \"\"c\"\"\",\"d\ne\"\r\n1,2,3")
        assertEquals(listOf("a", "b \"c\"", "d\ne"), rows[0])
        assertEquals(listOf("1", "2", "3"), rows[1])
    }

    @Test
    fun `shadow file list and dates`() {
        val list = ShadowFiles.parse(File("src/main/assets/reporting_companies.json").readText())
        assertTrue(list.companies.size >= 60)
        assertEquals(list.companies.size, list.companies.map { it.id }.toSet().size)
        assertTrue(list.companies.all { it.website.startsWith("https://") })
        assertEquals("8007843911", list.companies.first { it.id == "accurate-background" }.dialNumber)
        val now = 1_800_000_000_000L
        assertTrue(ShadowFiles.isDue(null, now))
        assertTrue(!ShadowFiles.isDue(now - 1000, now))
        assertTrue(ShadowFiles.isDue(now - ShadowFiles.YEAR_MS, now))
        val map = mapOf("a-b" to 5L, "c" to 7L)
        assertEquals(map, ShadowFiles.decode(ShadowFiles.encode(map)))
    }

    @Test
    fun `dex string table scan finds package prefixes`() {
        val strings = listOf("<init>", "Lcom/example/Main;", "Lcom/inmobi/ads/InMobiBanner;", "V")
        val dex = fakeDex(strings)
        val found = SdkScanner.typeNames(dex, listOf(SdkScanner.descriptor("com.inmobi"), SdkScanner.descriptor("io.bidmachine")))
        assertEquals(listOf("Lcom/inmobi/ads/InMobiBanner;"), found.map { String(it) })
        assertTrue(SdkScanner.typeNames(ByteArray(200), emptyList()).isEmpty())
    }

    /** A minimal dex: header with string_ids_size/off, the ids, then the string data. */
    private fun fakeDex(strings: List<String>): ByteArray {
        val headerSize = 0x70
        val idsOff = headerSize
        var dataOff = idsOff + strings.size * 4
        val out = java.io.ByteArrayOutputStream()
        val header = ByteArray(headerSize)
        "dex\n035".toByteArray().copyInto(header)
        putInt(header, 0x38, strings.size)
        putInt(header, 0x3C, idsOff)
        out.write(header)
        val data = java.io.ByteArrayOutputStream()
        for (s in strings) {
            val ids = ByteArray(4); putInt(ids, 0, dataOff); out.write(ids)
            val bytes = s.toByteArray()
            data.write(bytes.size) // ULEB128, one byte for short strings
            data.write(bytes)
            data.write(0)
            dataOff += bytes.size + 2
        }
        out.write(data.toByteArray())
        return out.toByteArray()
    }

    private fun putInt(b: ByteArray, at: Int, v: Int) {
        b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte(); b[at + 2] = (v shr 16).toByte(); b[at + 3] = (v shr 24).toByte()
    }
}
