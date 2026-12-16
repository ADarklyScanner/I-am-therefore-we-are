package com.fauxx.we.letters

import com.google.gson.JsonParser

/** A company the member can write to, from a public list. */
data class Company(
    val name: String,
    val email: String,
    val website: String,
    /** Lower-case country codes it's relevant to; "all" means anywhere. Empty when unknown. */
    val countries: List<String>,
    /** Ad, address, credit or collection business: the ones most worth writing to. */
    val broker: Boolean,
    val source: String,
)

/**
 * Company contacts for opt-out letters. Two sources: the Datenanfragen database (CC0, bundled,
 * strongest in Europe) and, when the member downloads it, California's data broker registry,
 * which is where most US data brokers are listed.
 */
class CompanyDirectory(val companies: List<Company>) {

    /** Up to [limit] companies whose name or website contains [query], best first. */
    fun search(query: String, lawId: String?, limit: Int = 8): List<Company> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val home = countriesFor(lawId)
        return companies.asSequence()
            .filter { it.name.lowercase().contains(q) || it.website.lowercase().contains(q) }
            .sortedWith(compareBy<Company>(
                { if (it.name.lowercase().startsWith(q)) 0 else 1 },
                { rankCountry(it, home) },
                { if (it.broker) 0 else 1 },
                { it.name.length },
            ))
            .distinctBy { it.email.lowercase() to it.name.lowercase() }
            .take(limit)
            .toList()
    }

    private fun rankCountry(c: Company, home: Set<String>): Int = when {
        home.isEmpty() -> 1
        c.countries.any { it in home } -> 0
        c.countries.isEmpty() || "all" in c.countries -> 1
        else -> 2
    }

    companion object {
        const val DATENANFRAGEN = "Datenanfragen"
        const val CALIFORNIA = "California data broker registry"

        /** Countries whose companies fit a member under [lawId]. */
        fun countriesFor(lawId: String?): Set<String> = when {
            lawId == null || lawId == PrivacyLaws.OTHER -> emptySet()
            lawId == "eu" -> PrivacyLaws.EEA.map { it.lowercase() }.toSet()
            lawId == "uk" -> setOf("gb")
            lawId == "br" -> setOf("br")
            lawId == "ca" || lawId == "ca-qc" -> setOf("ca")
            lawId.startsWith("us-") -> setOf("us")
            else -> emptySet()
        }

        /** Read the bundled companies.json. */
        fun parseBundled(json: String): List<Company> {
            val root = JsonParser.parseString(json).asJsonObject
            return root.getAsJsonArray("companies").map { el ->
                val o = el.asJsonObject
                Company(
                    name = o.get("name").asString,
                    email = o.get("email").asString,
                    website = o.get("web")?.asString.orEmpty(),
                    countries = o.getAsJsonArray("countries")?.map { it.asString.lowercase() }.orEmpty(),
                    broker = o.get("broker")?.asBoolean ?: false,
                    source = DATENANFRAGEN,
                )
            }
        }

        /**
         * Read California's registry CSV (cppa.ca.gov). Columns are found by their headers, so a
         * reordered file still reads. Rows without an email are skipped.
         */
        fun parseCalifornia(csv: String): List<Company> {
            val rows = Csv.parse(csv)
            if (rows.isEmpty()) return emptyList()
            val header = rows.first().map { it.lowercase() }
            val nameCol = header.indexOfFirst { it.startsWith("data broker name") }
            val dbaCol = header.indexOfFirst { it.contains("doing business as") }
            val webCol = header.indexOfFirst { it.contains("primary website") }
            val emailCol = header.indexOfFirst { it.contains("email") }
            if (nameCol < 0) return emptyList()
            return rows.drop(1).mapNotNull { r ->
                val name = r.getOrNull(nameCol)?.trim().orEmpty()
                val email = (r.getOrNull(emailCol)?.trim().takeIf { emailCol >= 0 }
                    ?: r.firstOrNull { EMAIL.matches(it.trim()) }?.trim()).orEmpty()
                if (name.isEmpty() || !EMAIL.matches(email)) return@mapNotNull null
                val dba = r.getOrNull(dbaCol)?.trim().orEmpty().takeIf { dbaCol >= 0 && it.isNotEmpty() }
                Company(
                    name = if (dba != null && !dba.equals(name, true)) "$dba ($name)" else name,
                    email = email,
                    website = r.getOrNull(webCol)?.trim().orEmpty().let {
                        if (it.isEmpty() || it.startsWith("http", true)) it else "https://$it"
                    },
                    countries = listOf("us"),
                    broker = true,
                    source = CALIFORNIA,
                )
            }
        }

        private val EMAIL = Regex("""[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+""")
    }
}

/** A small CSV reader: quoted fields, doubled quotes, and line breaks inside quotes. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.removePrefix("\uFEFF")
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(field.toString()); field.clear() }
                '\r' -> {}
                '\n' -> { row.add(field.toString()); field.clear(); rows.add(row); row = mutableListOf() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
