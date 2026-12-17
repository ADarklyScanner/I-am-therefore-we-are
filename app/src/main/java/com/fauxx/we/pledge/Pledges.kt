package com.fauxx.we.pledge

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.math.BigInteger
import java.util.Base64

/**
 * "Count me in when enough join": campaigns that start only once enough people pledge.
 *
 * Everything is a signed Nostr event: the campaign (kind [KIND_CAMPAIGN]), each pledge
 * ([KIND_PLEDGE], signed by a key made for that one campaign), a taken-back pledge (a NIP-09
 * deletion, kind 5) and "I did it" ([KIND_DID_IT]). Events go to several relays, or from phone to
 * phone as codes, and every phone counts for itself.
 */
object Pledges {

    const val KIND_CAMPAIGN = 7390
    const val KIND_PLEDGE = 7391
    const val KIND_DID_IT = 7392
    const val KIND_DELETE = 5
    const val APP_TAG = "iatwa"

    const val CAMPAIGN_PREFIX = "IATWA-CAMPAIGN1"
    const val EVENTS_PREFIX = "IATWA-PLEDGES1"
    const val TOKEN_REQUEST_PREFIX = "IATWA-TOKENREQ1"
    const val TOKEN_ANSWER_PREFIX = "IATWA-TOKEN1"

    const val DAY = 86_400L

    /** How long after the start day the Go screen stays up, and when the check-in comes. */
    const val GO_DAYS = 7L
    const val CHECK_IN_DAYS = 3L

    /** At least this many relays get every event. */
    const val MIN_RELAYS = 8

    val DEFAULT_RELAYS = listOf(
        "wss://relay.damus.io",
        "wss://nos.lol",
        "wss://relay.primal.net",
        "wss://relay.nostr.band",
        "wss://nostr.mom",
        "wss://relay.snort.social",
        "wss://offchain.pub",
        "wss://nostr.oxtr.dev",
        "wss://relay.nostr.bg",
        "wss://nostr-pub.wellorder.net",
    )

    const val LIMIT_TITLE = 80
    const val LIMIT_TARGET = 80
    const val LIMIT_ACTION = 400
    const val MAX_NEEDED = 1_000_000

    enum class Template(val id: String, val label: String, val risky: Boolean) {
        BOYCOTT("boycott", "Boycott a company", false),
        BANK_SWITCH("bank_switch", "Bank switch day", false),
        RENT_STRIKE("rent_strike", "Rent strike", true),
        DEBT_STRIKE("debt_strike", "Debt strike", true);

        fun title(target: String) = when (this) {
            BOYCOTT -> "Stop buying from $target"
            BANK_SWITCH -> "Move our accounts out of $target"
            RENT_STRIKE -> "Hold rent to $target together"
            DEBT_STRIKE -> "Stop paying $target together"
        }

        fun action(target: String) = when (this) {
            BOYCOTT -> "From the start day, stop buying from $target and anything it owns, for as long as the group agrees."
            BANK_SWITCH -> "Open an account at a credit union or another bank before the day. On the start day, move your money out of $target."
            RENT_STRIKE -> "From the start day, hold rent to $target until the group's demands are met."
            DEBT_STRIKE -> "From the start day, stop paying $target until the group's demands are met."
        }

        /** What the pledger reads first. Risky templates need a tick before Count me in works. */
        val note: String get() = when (this) {
            BOYCOTT -> "A nonviolent consumer boycott is protected speech (NAACP v. Claiborne Hardware, 1982), and each person is liable only for their own acts. Business owners agreeing together not to deal with a supplier is different and can break antitrust law, so it isn't offered."
            BANK_SWITCH -> "It's your own money. Before the day, check automatic payments, direct deposits, checks that haven't cleared and any closing fee."
            RENT_STRIKE -> "A rent strike isn't legally protected in most of the US. A landlord can file for eviction, which stays on a public record, and can add late fees and refuse to renew. Rules differ by state, so check your state's tenant law and a local tenant union first. In Nevada, NRS 118A.350 lets a tenant end the lease when the landlord doesn't fix a breach within 14 days of written notice; it says nothing about holding back rent."
            DEBT_STRIKE -> "Stopping payment isn't a crime, but it brings late fees, credit damage, collections and possibly a lawsuit. It's safest for a debt the group already disputes."
        }

        val source: String? get() = when (this) {
            BOYCOTT -> "https://firstamendment.mtsu.edu/article/naacp-v-claiborne-hardware-co/"
            RENT_STRIKE -> "https://nevada.public.law/statutes/nrs_118a.350"
            else -> null
        }

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id }
        }
    }

    /** A campaign as its event holds it. [id] is the event id. */
    data class Campaign(
        val id: String,
        val creator: String,
        val createdAt: Long,
        val template: Template,
        val title: String,
        val target: String,
        val action: String,
        val needed: Int,
        /** Last second (Unix time) a pledge can count. */
        val reachBy: Long,
        /** First second of the start day. */
        val startOn: Long,
        /** Organizer's RSA modulus when pledges need a one-per-member token. */
        val organizerKey: BigInteger?,
        val relays: List<String>,
    ) {
        val tokens: Boolean get() = organizerKey != null
    }

    // ---- rules ---------------------------------------------------------------------------

    private val violent = listOf(
        "kill", "killing", "murder", "shoot", "shooting", "bomb", "bombing", "burn", "burning", "arson",
        "attack", "assault", "hurt", "beat", "stab", "weapon", "weapons", "gun", "guns", "explosive",
        "threaten", "threat", "threats", "riot", "vandalize", "vandalise", "smash", "destroy", "sabotage",
        "dox", "doxx", "swat", "stalk", "harass", "harassment", "violence", "violent", "lynch", "hang",
    )
    private val violentRe = Regex("\\b(" + violent.joinToString("|") + ")\\b", RegexOption.IGNORE_CASE)
    private val phoneRe = Regex("""\(?\b\d{3}\)?[\s.-]?\d{3}[\s.-]?\d{4}\b""")
    private val streetRe = Regex(
        """\b\d{1,6}\s+(\w+\s+){0,3}(street|st|avenue|ave|road|rd|boulevard|blvd|lane|ln|drive|dr|court|ct|way|place|pl)\b\.?""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Problems with a campaign's words, empty when it's fine. No violence or threats, and no
     * phone numbers or street addresses: campaigns name companies, not where people live.
     */
    fun problems(vararg texts: String): List<String> {
        val all = texts.joinToString("\n")
        val out = mutableListOf<String>()
        violentRe.find(all)?.let { out += "No violence or threats: remove \"${it.value}\"." }
        if (phoneRe.containsMatchIn(all)) out += "Leave out phone numbers."
        if (streetRe.containsMatchIn(all)) out += "Leave out street addresses."
        return out
    }

    // ---- campaign events -----------------------------------------------------------------

    fun campaignContent(
        template: Template, title: String, target: String, action: String, needed: Int,
        reachBy: Long, startOn: Long, organizerKey: BigInteger?, relays: List<String>,
    ): String {
        val o = JsonObject()
        o.addProperty("v", 1)
        o.addProperty("template", template.id)
        o.addProperty("title", title)
        o.addProperty("target", target)
        o.addProperty("action", action)
        o.addProperty("needed", needed)
        o.addProperty("reach_by", reachBy)
        o.addProperty("start_on", startOn)
        organizerKey?.let { o.addProperty("organizer_n", Base64.getEncoder().encodeToString(it.toByteArray())) }
        o.add("relays", com.google.gson.JsonArray().also { a -> relays.forEach { a.add(it) } })
        return o.toString()
    }

    fun newCampaignEvent(
        secret: ByteArray, template: Template, title: String, target: String, action: String, needed: Int,
        reachBy: Long, startOn: Long, organizerKey: BigInteger?, relays: List<String>,
        now: Long = System.currentTimeMillis() / 1000,
    ): NostrEvent {
        require(needed in 2..MAX_NEEDED) { "needed out of range" }
        require(startOn > reachBy - DAY) { "start must be on or after the last day to reach" }
        return NostrEvent.sign(
            secret, KIND_CAMPAIGN,
            listOf(listOf("t", APP_TAG), listOf("expiration", (startOn + 60 * DAY).toString())),
            campaignContent(template, title, target, action, needed, reachBy, startOn, organizerKey, relays),
            now,
        )
    }

    /** Read a campaign from its event, or null if it isn't a valid one or breaks the rules. */
    fun campaignOf(event: NostrEvent): Campaign? = runCatching {
        if (event.kind != KIND_CAMPAIGN || !event.isValid()) return null
        val o = JsonParser.parseString(event.content).asJsonObject
        val template = Template.of(o.get("template")?.asString) ?: return null
        val c = Campaign(
            id = event.id,
            creator = event.pubkey,
            createdAt = event.createdAt,
            template = template,
            title = o.get("title").asString.take(LIMIT_TITLE),
            target = o.get("target").asString.take(LIMIT_TARGET),
            action = o.get("action").asString.take(LIMIT_ACTION),
            needed = o.get("needed").asInt,
            reachBy = o.get("reach_by").asLong,
            startOn = o.get("start_on").asLong,
            organizerKey = o.get("organizer_n")?.asString?.let { BigInteger(1, Base64.getDecoder().decode(it)) },
            relays = o.getAsJsonArray("relays")?.map { it.asString }?.filter { isRelayUrl(it) }.orEmpty(),
        )
        if (c.needed !in 2..MAX_NEEDED) return null
        if (c.organizerKey != null && c.organizerKey.bitLength() < 2000) return null
        if (problems(c.title, c.target, c.action).isNotEmpty()) return null
        c
    }.getOrNull()

    fun isRelayUrl(s: String) = Regex("""^wss://[A-Za-z0-9.-]+(:\d{1,5})?(/[^\s]*)?$""").matches(s)

    // ---- pledges -------------------------------------------------------------------------

    fun pledgeEvent(secret: ByteArray, campaign: Campaign, token: BlindToken.Token?, now: Long = System.currentTimeMillis() / 1000): NostrEvent {
        val tags = mutableListOf(
            listOf("e", campaign.id),
            listOf("t", APP_TAG),
            listOf("expiration", (campaign.startOn + 60 * DAY).toString()),
        )
        token?.let { tags += listOf("token", it.tokenHex, it.sigHex) }
        return NostrEvent.sign(secret, KIND_PLEDGE, tags, "", now)
    }

    fun withdrawEvent(secret: ByteArray, pledgeId: String, now: Long = System.currentTimeMillis() / 1000): NostrEvent =
        NostrEvent.sign(secret, KIND_DELETE, listOf(listOf("e", pledgeId), listOf("k", KIND_PLEDGE.toString())), "Taken back", now)

    fun didItEvent(secret: ByteArray, campaign: Campaign, now: Long = System.currentTimeMillis() / 1000): NostrEvent =
        NostrEvent.sign(
            secret, KIND_DID_IT,
            listOf(listOf("e", campaign.id), listOf("t", APP_TAG), listOf("expiration", (campaign.startOn + 60 * DAY).toString())),
            "", now,
        )

    data class Tally(
        /** Pledges that count. */
        val counted: Int,
        /** Pledges taken back. */
        val withdrawn: Int,
        /** Pledges left out: no valid token, a token used twice, or made after the last day. */
        val rejected: Int,
        /** Counted pledgers who said they did it. */
        val didIt: Int,
    )

    /**
     * Count [events] for [campaign]. Every event must already have passed [NostrEvent.isValid].
     * One pledge per key; with tokens, one pledge per token as well.
     */
    fun tally(campaign: Campaign, events: Collection<NostrEvent>): Tally {
        val deleted = events.filter { it.kind == KIND_DELETE }
            .flatMap { d -> d.tagValues("e").map { d.pubkey to it } }.toSet()
        val pledges = events.filter { it.kind == KIND_PLEDGE && it.tag("e") == campaign.id }
            .distinctBy { it.id }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
        var withdrawn = 0
        var rejected = 0
        val keys = HashSet<String>()
        val tokens = HashSet<String>()
        for (p in pledges) {
            if ((p.pubkey to p.id) in deleted) { withdrawn++; continue }
            if (p.createdAt > campaign.reachBy) { rejected++; continue }
            if (p.pubkey in keys) continue
            if (campaign.organizerKey != null) {
                val t = p.tags.firstOrNull { it.size >= 3 && it[0] == "token" }
                val ok = t != null && runCatching {
                    BlindToken.verify(campaign.organizerKey, t[1].unhex(), BigInteger(t[2], 16))
                }.getOrDefault(false)
                if (!ok || !tokens.add(t!![1].lowercase())) { rejected++; continue }
            }
            keys += p.pubkey
        }
        val did = events.filter { it.kind == KIND_DID_IT && it.tag("e") == campaign.id && it.pubkey in keys }
            .map { it.pubkey }.toSet().size
        return Tally(keys.size, withdrawn, rejected, did)
    }

    enum class Phase { GATHERING, REACHED, GO, AFTER, NOT_REACHED }

    /**
     * Where a campaign stands at [now]. [myNumber] is the member's own number to act at; the
     * higher of it and the campaign's number applies to them.
     */
    fun phase(campaign: Campaign, counted: Int, myNumber: Int?, now: Long): Phase {
        val threshold = maxOf(campaign.needed, myNumber ?: 0)
        return when {
            counted >= threshold && now < campaign.startOn -> Phase.REACHED
            counted >= threshold && now < campaign.startOn + GO_DAYS * DAY -> Phase.GO
            counted >= threshold -> Phase.AFTER
            now <= campaign.reachBy -> Phase.GATHERING
            else -> Phase.NOT_REACHED
        }
    }

    // ---- codes ---------------------------------------------------------------------------

    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val unb64 = Base64.getUrlDecoder()

    fun campaignCode(event: NostrEvent) = "$CAMPAIGN_PREFIX ${b64.encodeToString(event.toJson().toByteArray())}"

    /** Events carried in pasted text: campaign codes and pledge codes, any number. */
    fun eventsFromCodes(text: String): List<NostrEvent> =
        Regex("""(${CAMPAIGN_PREFIX}|${EVENTS_PREFIX})\s+([A-Za-z0-9_-]+)""").findAll(text).flatMap { m ->
            val json = runCatching { String(unb64.decode(m.groupValues[2]), Charsets.UTF_8) }.getOrNull()
                ?: return@flatMap emptySequence()
            val el = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return@flatMap emptySequence()
            when {
                el.isJsonObject -> listOfNotNull(NostrEvent.from(el.asJsonObject)).asSequence()
                el.isJsonArray -> el.asJsonArray.mapNotNull { (it as? JsonObject)?.let(NostrEvent::from) }.asSequence()
                else -> emptySequence()
            }
        }.filter { it.isValid() }.toList()

    fun eventsCode(events: List<NostrEvent>) =
        "$EVENTS_PREFIX ${b64.encodeToString(events.joinToString(",", "[", "]") { it.toJson() }.toByteArray())}"

    fun tokenRequestCode(campaignId: String, blinded: BigInteger) =
        "$TOKEN_REQUEST_PREFIX ${campaignId.take(16)} ${b64.encodeToString(blinded.toByteArray())}"

    /** Requests in pasted text for [campaignId]: the blinded numbers. */
    fun tokenRequests(text: String, campaignId: String): List<BigInteger> =
        Regex("""$TOKEN_REQUEST_PREFIX\s+([0-9a-f]{16})\s+([A-Za-z0-9_-]+)""").findAll(text)
            .filter { it.groupValues[1] == campaignId.take(16) }
            .mapNotNull { runCatching { BigInteger(1, unb64.decode(it.groupValues[2])) }.getOrNull() }
            .toList()

    fun tokenAnswerCode(campaignId: String, signed: BigInteger) =
        "$TOKEN_ANSWER_PREFIX ${campaignId.take(16)} ${b64.encodeToString(signed.toByteArray())}"

    fun tokenAnswer(text: String, campaignId: String): BigInteger? =
        Regex("""$TOKEN_ANSWER_PREFIX\s+([0-9a-f]{16})\s+([A-Za-z0-9_-]+)""").findAll(text)
            .firstOrNull { it.groupValues[1] == campaignId.take(16) }
            ?.let { runCatching { BigInteger(1, unb64.decode(it.groupValues[2])) }.getOrNull() }
}
