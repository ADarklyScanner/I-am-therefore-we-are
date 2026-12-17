package com.fauxx.we

import com.fauxx.we.pledge.NostrEvent
import com.fauxx.we.pledge.Pledges
import com.fauxx.we.pledge.RelayClient
import com.fauxx.we.pledge.Schnorr
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections

/** The relay client against small fake relays: one that stores events, one that refuses, one that's down. */
class PledgeRelayTest {

    private val stored = Collections.synchronizedList(mutableListOf<String>())
    private lateinit var good: MockWebServer
    private lateinit var refusing: MockWebServer

    private fun relay(refuse: Boolean) = object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val a = JsonParser.parseString(text).asJsonArray
            when (a[0].asString) {
                "EVENT" -> {
                    val id = a[1].asJsonObject.get("id").asString
                    if (!refuse) stored += a[1].toString()
                    webSocket.send("[\"OK\",\"$id\",${!refuse},\"${if (refuse) "blocked: no" else ""}\"]")
                }
                "REQ" -> {
                    val sub = a[1].asString
                    val wanted = a[2].asJsonObject.getAsJsonArray("#e")?.map { it.asString }.orEmpty()
                    if (!refuse) synchronized(stored) {
                        stored.filter { s -> wanted.any { s.contains(it) } }.forEach { webSocket.send("[\"EVENT\",\"$sub\",$it]") }
                    }
                    webSocket.send("[\"EOSE\",\"$sub\"]")
                }
            }
        }
        override fun onOpen(webSocket: WebSocket, response: Response) {}
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
    }

    private fun server(refuse: Boolean) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().withWebSocketUpgrade(relay(refuse))
        }
        start()
    }

    private fun MockWebServer.ws() = url("/").toString().replace("http://", "ws://")

    @Before fun setUp() { good = server(false); refusing = server(true) }
    @After fun tearDown() { good.shutdown(); refusing.shutdown() }

    @Test
    fun `publishes to every relay and reads pledges back`() = runBlocking {
        val now = System.currentTimeMillis() / 1000
        val campaignEvent = Pledges.newCampaignEvent(
            Schnorr.newSecretKey(), Pledges.Template.BOYCOTT, "Stop buying from Acme", "Acme", "Stop.",
            2, now + Pledges.DAY, now + 2 * Pledges.DAY, null, emptyList(), now,
        )
        val campaign = Pledges.campaignOf(campaignEvent)!!
        val pledges = List(3) { Pledges.pledgeEvent(Schnorr.newSecretKey(), campaign, null, now) }
        val client = RelayClient(RelayClient.newClient(throughOrbot = false))
        val down = "ws://127.0.0.1:1/"
        val relays = listOf(good.ws(), refusing.ws(), down)

        val published = client.publish(relays, pledges, timeoutMs = 5_000)
        val byRelay = published.associateBy { it.relay }
        assertEquals(3, byRelay.getValue(good.ws()).accepted.size)
        assertTrue(byRelay.getValue(refusing.ws()).reached)
        assertTrue(byRelay.getValue(refusing.ws()).accepted.isEmpty())
        assertFalse(byRelay.getValue(down).reached)

        val fetched = client.fetch(relays, listOf(RelayClient.campaignFilter(campaign.id)), timeoutMs = 5_000)
        assertEquals(3, fetched.asked)
        assertEquals(2, fetched.answered)
        val valid = fetched.events.filter(NostrEvent::isValid)
        assertEquals(3, valid.size)
        assertEquals(3, Pledges.tally(campaign, valid).counted)
    }
}
