package com.fauxx.we.meta

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Reads the "Your activity off Meta technologies" part of a Facebook data download, on the phone,
 * and keeps only the names of the companies that sent Meta data and how many events each sent.
 * Meta has changed the file's name and layout over the years, so this looks for any list of
 * objects that carry a name and a list of events, wherever it sits.
 */
object OffMetaActivity {

    data class Sender(val name: String, val events: Int)

    /** Entries bigger than this are skipped, so a huge file can't run the phone out of memory. */
    private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024

    /** The JSON file names Meta has used for this part of the download. */
    fun isOffMetaFile(path: String): Boolean {
        val p = path.lowercase()
        return p.endsWith(".json") && (
            "off_meta" in p || "off-meta" in p || "off_facebook" in p || "off-facebook" in p ||
                "activity_off" in p
            )
    }

    /** Senders in one JSON file, most events first. Empty if the file holds none. */
    fun parse(json: String): List<Sender> {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return emptyList()
        val counts = linkedMapOf<String, Int>()
        walk(root, counts)
        return sorted(counts)
    }

    /** Reads a whole Facebook download zip, or a single JSON file, from [input]. */
    fun read(input: InputStream, isZip: Boolean): List<Sender> {
        if (!isZip) return parse(input.bufferedReader().readText())
        val counts = linkedMapOf<String, Int>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !isOffMetaFile(entry.name)) continue
                if (entry.size > MAX_ENTRY_BYTES) continue
                val bytes = readCapped(zip) ?: continue
                for (s in parse(String(bytes, Charsets.UTF_8))) counts.merge(s.name, s.events, Int::plus)
            }
        }
        return sorted(counts)
    }

    /** Plain text a member can paste wherever they like. */
    fun shareText(senders: List<Sender>): String = buildString {
        append("${senders.size} companies sent Facebook data about what I did off Facebook:\n")
        senders.forEach { append(it.name).append('\n') }
    }.trimEnd()

    private fun walk(e: JsonElement, counts: MutableMap<String, Int>) {
        when {
            e.isJsonArray -> e.asJsonArray.forEach { walk(it, counts) }
            e.isJsonObject -> {
                val o = e.asJsonObject
                val name = stringField(o, "name")
                val events = o.get("events")
                if (name != null && events != null && events.isJsonArray) {
                    counts.merge(name, (events as JsonArray).size(), Int::plus)
                } else {
                    o.entrySet().forEach { walk(it.value, counts) }
                }
            }
        }
    }

    private fun stringField(o: JsonObject, key: String): String? {
        val v = o.get(key) ?: return null
        if (!v.isJsonPrimitive || !v.asJsonPrimitive.isString) return null
        return fixMojibake(v.asString.trim()).ifBlank { null }
    }

    /**
     * Facebook's downloads write UTF-8 text as if each byte were its own character, so "Café"
     * comes out as "CafÃ©". Turn it back when every character fits in a byte and the bytes are
     * valid UTF-8.
     */
    internal fun fixMojibake(s: String): String {
        if (s.none { it.code in 0x80..0xFF } || s.any { it.code > 0xFF }) return s
        val bytes = ByteArray(s.length) { s[it].code.toByte() }
        val decoder = Charsets.UTF_8.newDecoder()
        return runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }.getOrDefault(s)
    }

    private fun readCapped(input: InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY_BYTES) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun sorted(counts: Map<String, Int>) =
        counts.map { Sender(it.key, it.value) }.sortedWith(compareByDescending<Sender> { it.events }.thenBy { it.name.lowercase() })
}
