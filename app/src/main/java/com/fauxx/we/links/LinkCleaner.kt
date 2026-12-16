package com.fauxx.we.links

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLDecoder
import java.util.regex.PatternSyntaxException

/**
 * Strips tracking tags from links, using rules in the ClearURLs format
 * (https://docs.clearurls.xyz/latest/specs/rules/). The app ships its own short list; the member
 * can also download the full ClearURLs list, which is read the same way.
 *
 * What it does, per link and per matching provider: follow a redirect wrapper to the real link,
 * drop raw-rule matches from the whole link, then drop query and fragment fields whose names
 * fully match a rule. Nothing is fetched and nothing leaves the phone.
 */
class LinkCleaner(val providers: List<Provider>) {

    data class Provider(
        val name: String,
        val urlPattern: Regex,
        val rules: List<Regex>,
        val rawRules: List<Regex>,
        val exceptions: List<Regex>,
        val redirections: List<Regex>,
    )

    data class Result(val text: String, val cleaned: Int)

    /** Clean one link. Returns it unchanged when nothing matches. */
    fun clean(url: String): String = clean(url, 0)

    private fun clean(url: String, depth: Int): String {
        var out = url
        for (p in providers) {
            if (!p.urlPattern.containsMatchIn(out)) continue
            if (p.exceptions.any { it.containsMatchIn(out) }) continue
            if (depth < MAX_REDIRECTS) {
                for (r in p.redirections) {
                    val target = r.find(out)?.groupValues?.getOrNull(1) ?: continue
                    val decoded = decode(target)
                    if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true)) {
                        return clean(decoded, depth + 1)
                    }
                }
            }
            for (raw in p.rawRules) out = raw.replace(out, "")
            if (p.rules.isNotEmpty()) out = dropFields(out, p.rules)
        }
        return out
    }

    /** Clean every link in [text]. Words around the links stay as they are. */
    fun cleanText(text: String): Result {
        var count = 0
        val out = LINK.replace(text) { m ->
            val (link, tail) = splitTrailing(m.value)
            val cleaned = clean(link)
            if (cleaned != link) count++
            cleaned + tail
        }
        return Result(out, count)
    }

    companion object {
        const val MAX_REDIRECTS = 5
        private val LINK = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

        /** Read a ClearURLs-format file: {"providers": {name: {...}}}. Bad regexes are skipped. */
        fun parse(json: String): List<Provider> {
            val root = JsonParser.parseString(json).asJsonObject
            val providers = root.getAsJsonObject("providers") ?: return emptyList()
            return providers.entrySet().mapNotNull { (name, el) ->
                val o = el.asJsonObject
                val pattern = regex(o.get("urlPattern")?.asString ?: return@mapNotNull null)
                    ?: return@mapNotNull null
                Provider(
                    name = name,
                    urlPattern = pattern,
                    // Referral tags are dropped too: the member asked for a clean link.
                    rules = list(o, "rules").mapNotNull { regex("^(?:$it)$") } +
                        list(o, "referralMarketing").mapNotNull { regex("^(?:$it)$") },
                    rawRules = list(o, "rawRules").mapNotNull { regex(it) },
                    exceptions = list(o, "exceptions").mapNotNull { regex(it) },
                    redirections = list(o, "redirections").mapNotNull { regex(it) },
                )
            }
        }

        private fun list(o: JsonObject, key: String): List<String> =
            o.getAsJsonArray(key)?.mapNotNull { runCatching { it.asString }.getOrNull() }.orEmpty()

        private fun regex(s: String): Regex? = try {
            Regex(s, RegexOption.IGNORE_CASE)
        } catch (e: PatternSyntaxException) {
            null
        }

        private fun decode(s: String): String =
            runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)

        /** Drop query and fragment fields whose names match one of [rules]. */
        internal fun dropFields(url: String, rules: List<Regex>): String {
            val hashAt = url.indexOf('#')
            val beforeHash = if (hashAt >= 0) url.substring(0, hashAt) else url
            val fragment = if (hashAt >= 0) url.substring(hashAt + 1) else null
            val qAt = beforeHash.indexOf('?')
            val base = if (qAt >= 0) beforeHash.substring(0, qAt) else beforeHash
            val query = if (qAt >= 0) beforeHash.substring(qAt + 1) else null

            fun keep(field: String): Boolean {
                if (field.isEmpty()) return false
                val key = decode(field.substringBefore('='))
                return rules.none { it.matches(key) }
            }

            val newQuery = query?.split('&')?.filter(::keep)?.joinToString("&")
            // A fragment is only treated as fields when it looks like key=value pairs.
            val newFragment = if (fragment != null && fragment.contains('=')) {
                fragment.split('&').filter(::keep).joinToString("&")
            } else fragment

            return buildString {
                append(base)
                if (!newQuery.isNullOrEmpty()) append('?').append(newQuery)
                if (!newFragment.isNullOrEmpty()) append('#').append(newFragment)
            }
        }

        /** Trailing punctuation that ends a sentence rather than the link. */
        private fun splitTrailing(s: String): Pair<String, String> {
            var end = s.length
            while (end > 0) {
                val c = s[end - 1]
                val dropParen = c == ')' && s.substring(0, end).count { it == '(' } < s.substring(0, end).count { it == ')' }
                if (c in ".,;:!?" || dropParen) end-- else break
            }
            return s.substring(0, end) to s.substring(end)
        }
    }
}
