package com.fauxx.we

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.Collections

/** A small Nostr relay on this machine, for tests: stores events and answers filters by kinds, #e and authors. */
class FakeRelay(private val refuse: Boolean = false) {

    val stored: MutableList<JsonObject> = Collections.synchronizedList(mutableListOf())
    private val server = MockWebServer()

    val url: String get() = server.url("/").toString().replace("http://", "ws://")

    fun start(): FakeRelay {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().withWebSocketUpgrade(listener())
        }
        server.start()
        return this
    }

    fun shutdown() = server.shutdown()

    private fun matches(e: JsonObject, f: JsonObject): Boolean {
        f.getAsJsonArray("kinds")?.let { k -> if (k.none { it.asInt == e.get("kind").asInt }) return false }
        f.getAsJsonArray("authors")?.let { a -> if (a.none { it.asString == e.get("pubkey").asString }) return false }
        f.getAsJsonArray("#e")?.let { want ->
            val tags = e.getAsJsonArray("tags").map { it.asJsonArray }.filter { it.size() >= 2 && it[0].asString == "e" }.map { it[1].asString }
            if (want.none { it.asString in tags }) return false
        }
        return true
    }

    private fun listener() = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val a = JsonParser.parseString(text).asJsonArray
            when (a[0].asString) {
                "EVENT" -> {
                    val e = a[1].asJsonObject
                    val id = e.get("id").asString
                    if (!refuse) synchronized(stored) { if (stored.none { it.get("id").asString == id }) stored += e }
                    webSocket.send("[\"OK\",\"$id\",${!refuse},\"${if (refuse) "blocked: no" else ""}\"]")
                }
                "REQ" -> {
                    val sub = a[1].asString
                    val filters = (2 until a.size()).map { a[it].asJsonObject }
                    if (!refuse) synchronized(stored) {
                        stored.filter { e -> filters.any { matches(e, it) } }.forEach { webSocket.send("[\"EVENT\",\"$sub\",$it]") }
                    }
                    webSocket.send("[\"EOSE\",\"$sub\"]")
                }
            }
        }
        override fun onOpen(webSocket: WebSocket, response: Response) {}
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
    }
}
