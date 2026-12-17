package com.fauxx.we.pledge

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest

/**
 * A signed Nostr event (NIP-01). The id is the SHA-256 of the event's canonical JSON form, and
 * the signature is a BIP-340 Schnorr signature of that id by [pubkey].
 */
data class NostrEvent(
    val id: String,
    val pubkey: String,
    val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val sig: String,
) {
    /** First value of the first tag named [name], or null. */
    fun tag(name: String): String? = tags.firstOrNull { it.size >= 2 && it[0] == name }?.get(1)

    /** Every value of tags named [name]. */
    fun tagValues(name: String): List<String> = tags.filter { it.size >= 2 && it[0] == name }.map { it[1] }

    /** True when the id matches the content and the signature is valid. */
    fun isValid(): Boolean = runCatching {
        id.length == 64 && pubkey.length == 64 && sig.length == 128 &&
            id == computeId(pubkey, createdAt, kind, tags, content) &&
            Schnorr.verify(id.unhex(), pubkey.unhex(), sig.unhex())
    }.getOrDefault(false)

    /** The event as relay JSON. */
    fun toJson(): String = buildString {
        append("{\"id\":").append(quote(id))
        append(",\"pubkey\":").append(quote(pubkey))
        append(",\"created_at\":").append(createdAt)
        append(",\"kind\":").append(kind)
        append(",\"tags\":").append(tagsJson(tags))
        append(",\"content\":").append(quote(content))
        append(",\"sig\":").append(quote(sig))
        append('}')
    }

    companion object {
        /** Build and sign an event with [secret]. */
        fun sign(
            secret: ByteArray,
            kind: Int,
            tags: List<List<String>>,
            content: String,
            createdAt: Long = System.currentTimeMillis() / 1000,
        ): NostrEvent {
            val pub = Schnorr.publicKey(secret).hex()
            val id = computeId(pub, createdAt, kind, tags, content)
            val sig = Schnorr.sign(id.unhex(), secret).hex()
            return NostrEvent(id, pub, createdAt, kind, tags, content, sig)
        }

        /** NIP-01 id: SHA-256 of `[0,pubkey,created_at,kind,tags,content]`. */
        fun computeId(pubkey: String, createdAt: Long, kind: Int, tags: List<List<String>>, content: String): String {
            val ser = "[0,${quote(pubkey)},$createdAt,$kind,${tagsJson(tags)},${quote(content)}]"
            return MessageDigest.getInstance("SHA-256").digest(ser.toByteArray(Charsets.UTF_8)).hex()
        }

        /** Parse relay JSON, or null if it isn't an event. Doesn't check the signature. */
        fun parse(json: String): NostrEvent? = runCatching { from(JsonParser.parseString(json).asJsonObject) }.getOrNull()

        /** Read an event from a parsed object, or null if a field is missing or the wrong type. */
        fun from(o: JsonObject): NostrEvent? = runCatching {
            val tags = o.getAsJsonArray("tags").map { t -> (t as JsonArray).map { it.asString } }
            NostrEvent(
                id = o.get("id").asString.lowercase(),
                pubkey = o.get("pubkey").asString.lowercase(),
                createdAt = o.get("created_at").asLong,
                kind = o.get("kind").asInt,
                tags = tags,
                content = o.get("content").asString,
                sig = o.get("sig").asString.lowercase(),
            )
        }.getOrNull()

        internal fun tagsJson(tags: List<List<String>>): String =
            tags.joinToString(",", "[", "]") { t -> t.joinToString(",", "[", "]") { quote(it) } }

        /** JSON string with NIP-01's escapes: only \n \" \\ \r \t \b \f, everything else as is. */
        internal fun quote(s: String): String {
            val out = StringBuilder(s.length + 2).append('"')
            for (c in s) {
                when (c) {
                    '\n' -> out.append("\\n")
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    '\b' -> out.append("\\b")
                    '\u000c' -> out.append("\\f")
                    else -> if (c < ' ') out.append("\\u%04x".format(java.util.Locale.ROOT, c.code)) else out.append(c)
                }
            }
            return out.append('"').toString()
        }
    }
}
