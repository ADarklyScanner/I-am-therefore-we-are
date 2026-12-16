package com.fauxx.we

import com.fauxx.we.letters.PrivacyLaws
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PrivacyLawsTest {
    private val laws = PrivacyLaws.parse(File("src/main/assets/privacy_laws.json").readText())

    @Test
    fun `ids are unique and the fallbacks exist`() {
        assertEquals(laws.size, laws.map { it.id }.toSet().size)
        val ids = laws.map { it.id }
        assertTrue(PrivacyLaws.OTHER in ids && PrivacyLaws.US_OTHER in ids && PrivacyLaws.LEGACY in ids)
    }

    @Test
    fun `every law has its source, date, deadline and enforcer`() {
        for (law in laws.filter { it.hasLaw }) {
            assertNotNull(law.id, law.citation)
            assertTrue(law.id, law.sourceUrl!!.startsWith("https://"))
            assertTrue(law.id, law.complaintUrl!!.startsWith("https://"))
            assertTrue(law.id, Regex("""\d{4}-\d{2}-\d{2}""").matches(law.checked))
            assertTrue(law.id, law.hasDeadline)
            assertNotNull(law.id, law.enforcer)
            assertTrue(law.id, law.rights.orEmpty().isNotEmpty())
        }
    }

    @Test
    fun `the table in docs matches the data`() {
        val doc = File("../docs/PRIVACY-LAWS.md").readText()
        for (law in laws) {
            assertTrue("${law.id} missing from docs/PRIVACY-LAWS.md; run scripts/privacy_laws_table.py",
                "| ${law.region} |" in doc)
            law.complaintUrl?.let { assertTrue(law.id, it in doc) }
            law.sourceUrl?.let { assertTrue(law.id, it in doc) }
        }
    }

    @Test
    fun `country guess`() {
        assertEquals("eu", PrivacyLaws.guessFromCountry("de"))
        assertEquals("uk", PrivacyLaws.guessFromCountry("GB"))
        assertEquals(null, PrivacyLaws.guessFromCountry("US"))
        assertEquals(PrivacyLaws.OTHER, PrivacyLaws.guessFromCountry("JP"))
    }
}
