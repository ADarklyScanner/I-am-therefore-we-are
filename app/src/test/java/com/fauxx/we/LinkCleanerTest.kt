package com.fauxx.we

import com.fauxx.we.links.LinkCleaner
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LinkCleanerTest {

    private val cleaner = LinkCleaner(LinkCleaner.parse(File("src/main/assets/link_rules.json").readText()))

    @Test
    fun `the built-in rules all compile`() {
        val json = File("src/main/assets/link_rules.json").readText()
        val providers = LinkCleaner.parse(json)
        val raw = JsonParser.parseString(json).asJsonObject.getAsJsonObject("providers")
        assertEquals(raw.size(), providers.size)
        val ruleStrings = raw.entrySet().sumOf { (_, p) ->
            listOf("rules", "referralMarketing", "rawRules", "exceptions", "redirections")
                .sumOf { p.asJsonObject.getAsJsonArray(it)?.size() ?: 0 }
        }
        assertEquals(ruleStrings, providers.sumOf { it.rules.size + it.rawRules.size + it.exceptions.size + it.redirections.size })
    }

    @Test
    fun `drops common tracking tags and keeps the rest`() {
        assertEquals("https://example.com/page?id=5#section",
            cleaner.clean("https://example.com/page?id=5&utm_source=news&fbclid=xyz#section"))
        assertEquals("https://example.com/", cleaner.clean("https://example.com/?gclid=1&utm_medium=x"))
        assertEquals("https://example.com/a?b=1", cleaner.clean("https://example.com/a?b=1"))
    }

    @Test
    fun `follows redirect wrappers`() {
        assertEquals("https://example.com/a?x=1",
            cleaner.clean("https://www.google.com/url?sa=t&url=https%3A%2F%2Fexample.com%2Fa%3Fx%3D1%26utm_source%3Dg&usg=abc"))
        assertEquals("https://news.site/story",
            cleaner.clean("https://l.facebook.com/l.php?u=https%3A%2F%2Fnews.site%2Fstory%3Ffbclid%3D1&h=AT0"))
    }

    @Test
    fun `site rules`() {
        assertEquals("https://youtu.be/abc123", cleaner.clean("https://youtu.be/abc123?si=QWERTY"))
        assertEquals("https://www.youtube.com/watch?v=abc&t=30",
            cleaner.clean("https://www.youtube.com/watch?v=abc&si=Q&t=30&pp=ygU"))
        assertEquals("https://open.spotify.com/track/1", cleaner.clean("https://open.spotify.com/track/1?si=abc"))
        assertEquals("https://x.com/user/status/1", cleaner.clean("https://x.com/user/status/1?s=20&t=abc"))
        assertEquals("https://www.amazon.com/Thing/dp/B0ABC",
            cleaner.clean("https://www.amazon.com/Thing/dp/B0ABC/ref=sr_1_3?crid=XYZ&keywords=thing&qid=1&sr=8-3"))
    }

    @Test
    fun `site rules stay on their site`() {
        // "s" and "t" are tracking on X, but real fields elsewhere.
        assertEquals("https://example.com/search?s=shoes&t=2", cleaner.clean("https://example.com/search?s=shoes&t=2"))
    }

    @Test
    fun `cleans links inside text and counts them`() {
        val r = cleaner.cleanText("Look at this (https://youtu.be/abc?si=1). And https://example.com/x, too.")
        assertEquals("Look at this (https://youtu.be/abc). And https://example.com/x, too.", r.text)
        assertEquals(1, r.cleaned)
    }

    @Test
    fun `reads the ClearURLs format`() {
        val json = """
            {"providers": {"globalRules": {"urlPattern": ".*", "completeProvider": false,
              "rules": ["(?:%3F)?utm(?:_[a-z_]*)?"], "referralMarketing": ["ref"],
              "rawRules": [], "exceptions": ["^https?://keep\\.me/"], "redirections": [], "forceRedirection": false},
             "bad": {"urlPattern": "([", "rules": []}}}
        """.trimIndent()
        val c = LinkCleaner(LinkCleaner.parse(json))
        assertEquals(1, c.providers.size)
        assertEquals("https://a.b/?q=1", c.clean("https://a.b/?q=1&utm_source=x&ref=y"))
        assertEquals("https://keep.me/?utm_source=x", c.clean("https://keep.me/?utm_source=x"))
        assertTrue(c.clean("https://a.b/#utm_source=x&id=2").endsWith("#id=2"))
    }
}
