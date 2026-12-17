package com.fauxx.we.pledge

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Talks to Nostr relays over WebSockets: publishes events and reads them back. Each relay is
 * opened on its own and in parallel, and a relay that is down or refuses only lowers what that
 * one relay adds; no single relay is needed.
 *
 * This connection only ever reaches the Nostr relays the campaign lists, never a tracker or a
 * search engine, so OkHttp's TLS fingerprint here isn't the tell OkHttpOrphanGuardTest exists for.
 */
class RelayClient(private val client: OkHttpClient) {

    /** One relay's answer to a publish: which event ids it took. */
    data class PublishResult(val relay: String, val accepted: Set<String>, val reached: Boolean)

    /** What the relays returned for a read, and how many of them answered. */
    data class FetchResult(val events: List<NostrEvent>, val answered: Int, val asked: Int)

    private sealed interface Msg {
        data object Open : Msg
        data class Text(val text: String) : Msg
        data object Closed : Msg
    }

    private fun open(url: String, inbox: Channel<Msg>): WebSocket {
        val request = Request.Builder().url(url).build()
        return client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { inbox.trySend(Msg.Open) }
            override fun onMessage(webSocket: WebSocket, text: String) { inbox.trySend(Msg.Text(text)) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { inbox.trySend(Msg.Closed) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { inbox.trySend(Msg.Closed) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { inbox.trySend(Msg.Closed) }
        })
    }

    /** Send [events] to every relay in [relays]. */
    suspend fun publish(relays: List<String>, events: List<NostrEvent>, timeoutMs: Long = TIMEOUT_MS): List<PublishResult> =
        coroutineScope {
            relays.distinct().map { url -> async { publishOne(url, events, timeoutMs) } }.awaitAll()
        }

    private suspend fun publishOne(url: String, events: List<NostrEvent>, timeoutMs: Long): PublishResult {
        val inbox = Channel<Msg>(Channel.UNLIMITED)
        val ws = runCatching { open(url, inbox) }.getOrElse { return PublishResult(url, emptySet(), false) }
        val accepted = HashSet<String>()
        val answered = HashSet<String>()
        var reached = false
        withTimeoutOrNull(timeoutMs) {
            while (answered.size < events.size) {
                when (val m = inbox.receive()) {
                    Msg.Open -> {
                        reached = true
                        events.forEach { ws.send("[\"EVENT\",${it.toJson()}]") }
                    }
                    is Msg.Text -> runCatching {
                        val a = parseArray(m.text)
                        if (a != null && a.size() >= 3 && a[0].asString == "OK") {
                            val id = a[1].asString.lowercase()
                            answered += id
                            val why = if (a.size() >= 4) a[3].asString else ""
                            if (a[2].asBoolean || why.startsWith("duplicate:")) accepted += id
                        }
                    }
                    Msg.Closed -> break
                }
            }
        }
        ws.close(1000, null)
        return PublishResult(url, accepted, reached)
    }

    /** Read events matching [filters] from every relay, until each sends EOSE or times out. */
    suspend fun fetch(relays: List<String>, filters: List<JsonObject>, timeoutMs: Long = TIMEOUT_MS): FetchResult =
        coroutineScope {
            val distinct = relays.distinct()
            val results = distinct.map { url -> async { fetchOne(url, filters, timeoutMs) } }.awaitAll()
            FetchResult(
                events = results.flatMap { it.second }.distinctBy { it.id },
                answered = results.count { it.first },
                asked = distinct.size,
            )
        }

    private suspend fun fetchOne(url: String, filters: List<JsonObject>, timeoutMs: Long): Pair<Boolean, List<NostrEvent>> {
        val inbox = Channel<Msg>(Channel.UNLIMITED)
        val ws = runCatching { open(url, inbox) }.getOrElse { return false to emptyList() }
        val sub = "iatwa" + (System.nanoTime() % 1_000_000)
        val out = ArrayList<NostrEvent>()
        var done = false
        withTimeoutOrNull(timeoutMs) {
            while (!done) {
                when (val m = inbox.receive()) {
                    Msg.Open -> {
                        val req = JsonArray().apply { add("REQ"); add(sub); filters.forEach { add(it) } }
                        ws.send(req.toString())
                    }
                    is Msg.Text -> runCatching {
                        val a = parseArray(m.text)
                        when (a?.get(0)?.asString) {
                            "EVENT" -> if (a.size() >= 3 && a[1].asString == sub && out.size < MAX_EVENTS) {
                                (a[2] as? JsonObject)?.let(NostrEvent::from)?.let(out::add)
                            }
                            "EOSE", "CLOSED" -> if (a.size() >= 2 && a[1].asString == sub) done = true
                        }
                    }
                    Msg.Closed -> break
                }
            }
        }
        if (done) ws.send("[\"CLOSE\",\"$sub\"]")
        ws.close(1000, null)
        return done to out
    }

    private fun parseArray(text: String): JsonArray? =
        runCatching { JsonParser.parseString(text).asJsonArray }.getOrNull()?.takeIf { it.size() > 0 }

    companion object {
        const val TIMEOUT_MS = 12_000L
        const val MAX_EVENTS = 20_000

        /** A client for relays only; with [throughOrbot], every connection goes through Orbot. */
        fun newClient(throughOrbot: Boolean): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .apply { if (throughOrbot) proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 9050))) }
            .build()

        /** Filter for a campaign's pledges and "did it" events. */
        fun campaignFilter(campaignId: String): JsonObject = JsonObject().apply {
            add("kinds", JsonArray().apply { add(Pledges.KIND_PLEDGE); add(Pledges.KIND_DID_IT) })
            add("#e", JsonArray().apply { add(campaignId) })
            addProperty("limit", 5000)
        }

        /** Filter for take-backs by these pledge keys. */
        fun deletionFilter(pubkeys: Collection<String>): JsonObject = JsonObject().apply {
            add("kinds", JsonArray().apply { add(Pledges.KIND_DELETE) })
            add("authors", JsonArray().apply { pubkeys.forEach { add(it) } })
        }
    }
}
