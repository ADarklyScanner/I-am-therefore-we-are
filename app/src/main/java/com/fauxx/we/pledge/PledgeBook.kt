package com.fauxx.we.pledge

import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigInteger

/** Everything the pledge feature keeps, in one file on this phone. */
data class PledgeStore(
    val campaigns: List<StoredCampaign>? = null,
    /** The relay list; null means the defaults. */
    val relays: List<String>? = null,
    val orbot: Boolean? = null,
)

/** One campaign this phone knows, and this phone's part in it. */
data class StoredCampaign(
    /** The signed campaign event, as relay JSON. */
    val event: String? = null,
    /** True when this phone started it. */
    val mine: Boolean? = null,
    /** Organizer's private exponent (hex), when this phone started it with tokens. */
    val organizerD: String? = null,
    /** This phone's throwaway key for this campaign (hex). */
    val secret: String? = null,
    /** This phone's pledge event, as relay JSON. */
    val pledge: String? = null,
    val pledgeRelays: Int? = null,
    val withdrawn: Boolean? = null,
    val didIt: Boolean? = null,
    val pendingToken: String? = null,
    val pendingR: String? = null,
    val pendingBlinded: String? = null,
    val tokenHex: String? = null,
    val tokenSig: String? = null,
    /** This member's own number: they act only when this many have joined. */
    val myNumber: Int? = null,
    val counted: Int? = null,
    val withdrawnCount: Int? = null,
    val rejected: Int? = null,
    val didItCount: Int? = null,
    val checkedAt: Long? = null,
    val answered: Int? = null,
    val asked: Int? = null,
    /** Reminders already shown: reached, go, checkin, missed. */
    val told: List<String>? = null,
)

/** A campaign with this phone's state, ready to show. */
data class PledgeRow(
    val campaign: Pledges.Campaign,
    val stored: StoredCampaign,
) {
    val pledged: Boolean get() = stored.pledge != null && stored.withdrawn != true
    val organizer: Boolean get() = stored.organizerD != null
    val hasToken: Boolean get() = stored.tokenHex != null
    val waitingForToken: Boolean get() = stored.pendingToken != null
    val tally: Pledges.Tally?
        get() = stored.counted?.let {
            Pledges.Tally(it, stored.withdrawnCount ?: 0, stored.rejected ?: 0, stored.didItCount ?: 0)
        }

    fun phase(now: Long): Pledges.Phase =
        Pledges.phase(campaign, stored.counted ?: 0, stored.myNumber, now)
}

/** A reminder for the notification. */
data class PledgeNotice(val kind: Kind, val campaignId: String, val title: String, val counted: Int, val needed: Int, val startOn: Long) {
    enum class Kind { REACHED, GO, CHECK_IN, MISSED }
}

/**
 * The pledge feature's state and actions, kept in [dir]. Plain JVM code so it can be tested
 * with fake relays.
 */
open class PledgeBook(
    private val dir: File,
    private val clientFor: (Boolean) -> RelayClient = { RelayClient(RelayClient.newClient(it)) },
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val gson = Gson()
    private val mutex = Mutex()
    private val storeFile get() = File(dir, "pledges.json")
    private val parsed = HashMap<String, Pledges.Campaign?>()

    private val _store = MutableStateFlow(load())
    val store: StateFlow<PledgeStore> = _store.asStateFlow()

    // ---- reading -------------------------------------------------------------------------

    fun relays(): List<String> = _store.value.relays ?: Pledges.DEFAULT_RELAYS
    fun orbot(): Boolean = _store.value.orbot == true

    /** Campaigns this phone knows, newest start day last. */
    fun rows(store: PledgeStore = _store.value): List<PledgeRow> =
        store.campaigns.orEmpty().mapNotNull { s -> campaignOf(s)?.let { PledgeRow(it, s) } }
            .sortedBy { it.campaign.startOn }

    fun row(id: String): PledgeRow? = rows().firstOrNull { it.campaign.id == id }

    fun campaignCode(id: String): String? =
        _store.value.campaigns.orEmpty().firstOrNull { campaignOf(it)?.id == id }?.event
            ?.let { NostrEvent.parse(it) }?.let { Pledges.campaignCode(it) }

    /** This phone's pledge (and "did it") as a code to pass on by hand, when relays don't. */
    fun myCode(id: String): String? {
        val r = row(id) ?: return null
        if (!r.pledged) return null
        val secret = r.stored.secret ?: return null
        val pubkey = Schnorr.publicKey(secret.unhex()).hex()
        val mine = loadEvents(id).values.filter { it.pubkey == pubkey && it.kind != Pledges.KIND_DELETE }
        return mine.takeIf { it.isNotEmpty() }?.let { Pledges.eventsCode(it) }
    }

    private fun campaignOf(s: StoredCampaign): Pledges.Campaign? {
        val json = s.event ?: return null
        return synchronized(parsed) {
            parsed.getOrPut(json) { NostrEvent.parse(json)?.let { Pledges.campaignOf(it) } }
        }
    }

    // ---- settings ------------------------------------------------------------------------

    /** Keep the wss:// lines of [text] as the relay list. Returns how many were kept. */
    suspend fun setRelays(text: String): Int {
        val list = text.split(Regex("[\\s,]+")).map { it.trim() }.filter { Pledges.isRelayUrl(it) }.distinct()
        update { it.copy(relays = list.ifEmpty { null }) }
        return list.size
    }

    /** For tests: any relay addresses. */
    internal suspend fun setRelaysUnchecked(list: List<String>) = update { it.copy(relays = list) }

    suspend fun resetRelays() = update { it.copy(relays = null) }
    suspend fun setOrbot(on: Boolean) = update { it.copy(orbot = on) }

    suspend fun setMyNumber(id: String, n: Int?) =
        updateCampaign(id) { it.copy(myNumber = n?.takeIf { v -> v in 1..Pledges.MAX_NEEDED }) }

    suspend fun remove(id: String) {
        update { s -> s.copy(campaigns = s.campaigns.orEmpty().filterNot { campaignOf(it)?.id == id }) }
        eventsFile(id).delete()
    }

    // ---- campaigns -----------------------------------------------------------------------

    sealed interface CreateResult {
        data class Problems(val problems: List<String>) : CreateResult
        data class Created(val id: String, val relaysTook: Int, val relaysAsked: Int) : CreateResult
    }

    suspend fun create(
        template: Pledges.Template, title: String, target: String, action: String, needed: Int,
        reachBy: Long, startOn: Long, tokens: Boolean,
    ): CreateResult = withContext(Dispatchers.Default) {
        val t = title.trim().take(Pledges.LIMIT_TITLE)
        val g = target.trim().take(Pledges.LIMIT_TARGET)
        val a = action.trim().take(Pledges.LIMIT_ACTION)
        val problems = Pledges.problems(t, g, a).toMutableList()
        if (t.isEmpty() || g.isEmpty() || a.isEmpty()) problems += "Fill in the target, title and what to do."
        if (needed !in 2..Pledges.MAX_NEEDED) problems += "The number has to be between 2 and ${Pledges.MAX_NEEDED}."
        if (reachBy <= clock()) problems += "The last day has to be after today."
        if (startOn <= reachBy - Pledges.DAY) problems += "The start day has to be on or after the last day."
        if (problems.isNotEmpty()) return@withContext CreateResult.Problems(problems)
        val key = if (tokens) BlindToken.newOrganizerKey() else null
        val relays = relays()
        val event = Pledges.newCampaignEvent(
            Schnorr.newSecretKey(), template, t, g, a, needed, reachBy, startOn, key?.n, relays.filter { Pledges.isRelayUrl(it) }, clock(),
        )
        val results = runCatching { clientFor(orbot()).publish(relays, listOf(event)) }.getOrDefault(emptyList())
        val took = results.count { event.id in it.accepted }
        update { s ->
            s.copy(campaigns = s.campaigns.orEmpty() + StoredCampaign(
                event = event.toJson(), mine = true, organizerD = key?.d?.toString(16),
            ))
        }
        CreateResult.Created(event.id, took, relays.size)
    }

    data class Added(val campaigns: Int, val pledges: Int)

    /** Add campaigns and pledges from pasted codes. */
    suspend fun add(text: String): Added = withContext(Dispatchers.Default) {
        val events = Pledges.eventsFromCodes(text)
        val newCampaigns = events.filter { it.kind == Pledges.KIND_CAMPAIGN }.mapNotNull { e -> Pledges.campaignOf(e)?.let { e } }
        var campaigns = 0
        update { s ->
            val known = s.campaigns.orEmpty().mapNotNull { campaignOf(it)?.id }.toSet()
            val add = newCampaigns.filter { it.id !in known }.distinctBy { it.id }
            campaigns = add.size
            s.copy(campaigns = s.campaigns.orEmpty() + add.map { StoredCampaign(event = it.toJson()) })
        }
        var pledges = 0
        val ids = rows().map { it.campaign.id }.toSet()
        for ((cid, list) in events.filter { it.kind != Pledges.KIND_CAMPAIGN }.groupBy { it.tag("e") }) {
            if (cid == null || cid !in ids) continue
            pledges += mergeEvents(cid, list)
        }
        if (pledges > 0) ids.forEach { retally(it) }
        Added(campaigns, pledges)
    }

    // ---- this phone's pledge -------------------------------------------------------------

    sealed interface SendResult {
        data class Sent(val took: Int, val asked: Int) : SendResult
        data class Refused(val reason: Reason) : SendResult
        enum class Reason { CLOSED, NEEDS_TOKEN, NOT_PLEDGED, NOT_STARTED, UNKNOWN }
    }

    /** Count me in: a new pledge for [id], sent to every relay. */
    suspend fun pledge(id: String): SendResult = withContext(Dispatchers.Default) {
        var r = row(id) ?: return@withContext SendResult.Refused(SendResult.Reason.UNKNOWN)
        val c = r.campaign
        if (clock() > c.reachBy) return@withContext SendResult.Refused(SendResult.Reason.CLOSED)
        if (c.tokens && !r.hasToken && r.organizer) {
            selfIssueToken(r)
            r = row(id) ?: return@withContext SendResult.Refused(SendResult.Reason.UNKNOWN)
        }
        val token = if (c.tokens) {
            val hex = r.stored.tokenHex ?: return@withContext SendResult.Refused(SendResult.Reason.NEEDS_TOKEN)
            BlindToken.Token(hex.unhex(), BigInteger(r.stored.tokenSig!!, 16))
        } else null
        val secret = r.stored.secret ?: Schnorr.newSecretKey().hex()
        // A pledge made again after taking one back must differ from the taken-back one, or it
        // would have the same id and stay taken back.
        val after = r.stored.pledge?.let { NostrEvent.parse(it)?.createdAt?.plus(1) } ?: 0L
        val event = Pledges.pledgeEvent(secret.unhex(), c, token, maxOf(clock(), after))
        mergeEvents(id, listOf(event))
        updateCampaign(id) { it.copy(secret = secret, pledge = event.toJson(), withdrawn = false, pledgeRelays = 0) }
        val took = send(c, listOf(event))
        updateCampaign(id) { it.copy(pledgeRelays = took) }
        retally(id)
        SendResult.Sent(took, relaysFor(c).size)
    }

    /** Send this phone's events for [id] again, for relays that missed them. */
    suspend fun resend(id: String): SendResult = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext SendResult.Refused(SendResult.Reason.UNKNOWN)
        val secret = r.stored.secret ?: return@withContext SendResult.Refused(SendResult.Reason.NOT_PLEDGED)
        val pubkey = Schnorr.publicKey(secret.unhex()).hex()
        val mine = loadEvents(id).values.filter { it.pubkey == pubkey }.sortedBy { it.createdAt }
        if (mine.isEmpty()) return@withContext SendResult.Refused(SendResult.Reason.NOT_PLEDGED)
        val pledgeId = r.stored.pledge?.let { NostrEvent.parse(it)?.id }
        val took = send(r.campaign, mine, countId = pledgeId)
        if (r.pledged) updateCampaign(id) { it.copy(pledgeRelays = took) }
        SendResult.Sent(took, relaysFor(r.campaign).size)
    }

    /** Take back this phone's pledge. Open until the count is reached. */
    suspend fun takeBack(id: String): SendResult = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext SendResult.Refused(SendResult.Reason.UNKNOWN)
        if (!r.pledged) return@withContext SendResult.Refused(SendResult.Reason.NOT_PLEDGED)
        if (r.phase(clock()) != Pledges.Phase.GATHERING) return@withContext SendResult.Refused(SendResult.Reason.CLOSED)
        val pledge = NostrEvent.parse(r.stored.pledge!!) ?: return@withContext SendResult.Refused(SendResult.Reason.NOT_PLEDGED)
        val event = Pledges.withdrawEvent(r.stored.secret!!.unhex(), pledge.id, clock())
        mergeEvents(id, listOf(event))
        updateCampaign(id) { it.copy(withdrawn = true) }
        val took = send(r.campaign, listOf(event))
        retally(id)
        SendResult.Sent(took, relaysFor(r.campaign).size)
    }

    /** "I did it", once the start day has come. */
    suspend fun didIt(id: String): SendResult = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext SendResult.Refused(SendResult.Reason.UNKNOWN)
        if (!r.pledged) return@withContext SendResult.Refused(SendResult.Reason.NOT_PLEDGED)
        if (clock() < r.campaign.startOn) return@withContext SendResult.Refused(SendResult.Reason.NOT_STARTED)
        val event = Pledges.didItEvent(r.stored.secret!!.unhex(), r.campaign, clock())
        mergeEvents(id, listOf(event))
        updateCampaign(id) { it.copy(didIt = true) }
        val took = send(r.campaign, listOf(event))
        retally(id)
        SendResult.Sent(took, relaysFor(r.campaign).size)
    }

    // ---- tokens --------------------------------------------------------------------------

    /** Member: a request for the organizer to sign. Reuses a waiting request. */
    suspend fun tokenRequest(id: String): String? = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext null
        val n = r.campaign.organizerKey ?: return@withContext null
        r.stored.pendingBlinded?.let { return@withContext Pledges.tokenRequestCode(id, BigInteger(it, 16)) }
        val p = BlindToken.blind(n)
        updateCampaign(id) {
            it.copy(pendingToken = p.token.hex(), pendingR = p.r.toString(16), pendingBlinded = p.blinded.toString(16))
        }
        Pledges.tokenRequestCode(id, p.blinded)
    }

    /** Member: read the organizer's answer. True when it gives a working token. */
    suspend fun acceptToken(id: String, text: String): Boolean = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext false
        val n = r.campaign.organizerKey ?: return@withContext false
        val signed = Pledges.tokenAnswer(text, id) ?: return@withContext false
        val p = BlindToken.Pending(
            r.stored.pendingToken?.unhex() ?: return@withContext false,
            BigInteger(r.stored.pendingR ?: return@withContext false, 16),
            BigInteger(r.stored.pendingBlinded ?: return@withContext false, 16),
        )
        val token = BlindToken.unblind(n, p, signed) ?: return@withContext false
        updateCampaign(id) {
            it.copy(tokenHex = token.tokenHex, tokenSig = token.sigHex, pendingToken = null, pendingR = null, pendingBlinded = null)
        }
        true
    }

    /** Organizer: sign every request in [text]. Returns the answers, or null if none. */
    suspend fun answerRequests(id: String, text: String): List<String>? = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext null
        val key = organizerKey(r) ?: return@withContext null
        Pledges.tokenRequests(text, id).filter { it > BigInteger.ONE && it < key.n }
            .map { Pledges.tokenAnswerCode(id, BlindToken.signBlinded(key, it)) }
            .ifEmpty { null }
    }

    private fun organizerKey(r: PledgeRow): BlindToken.OrganizerKey? {
        val n = r.campaign.organizerKey ?: return null
        val d = r.stored.organizerD ?: return null
        return BlindToken.OrganizerKey(n, BigInteger(d, 16))
    }

    private suspend fun selfIssueToken(r: PledgeRow) {
        val key = organizerKey(r) ?: return
        val p = BlindToken.blind(key.n)
        val token = BlindToken.unblind(key.n, p, BlindToken.signBlinded(key, p.blinded)) ?: return
        updateCampaign(r.campaign.id) { it.copy(tokenHex = token.tokenHex, tokenSig = token.sigHex) }
    }

    // ---- counting ------------------------------------------------------------------------

    data class Checked(val tally: Pledges.Tally, val answered: Int, val asked: Int)

    /** Ask every relay for [id]'s pledges, take-backs and "did it"s, and count them. */
    suspend fun refresh(id: String): Checked? = withContext(Dispatchers.Default) {
        val r = row(id) ?: return@withContext null
        val c = r.campaign
        val relays = relaysFor(c)
        val client = clientFor(orbot())
        val first = runCatching { client.fetch(relays, listOf(RelayClient.campaignFilter(c.id))) }.getOrNull()
            ?: RelayClient.FetchResult(emptyList(), 0, relays.size)
        mergeEvents(id, first.events.filter {
            (it.kind == Pledges.KIND_PLEDGE || it.kind == Pledges.KIND_DID_IT) && it.tag("e") == c.id
        })
        val pubkeys = loadEvents(id).values.filter { it.kind == Pledges.KIND_PLEDGE }.map { it.pubkey }.toSet()
        if (pubkeys.isNotEmpty()) {
            val filters = pubkeys.chunked(500).map { RelayClient.deletionFilter(it) }
            val second = runCatching { client.fetch(relays, filters) }.getOrNull()
            second?.events?.filter { it.kind == Pledges.KIND_DELETE && it.pubkey in pubkeys }?.let { mergeEvents(id, it) }
        }
        val tally = retally(id, checkedAt = clock(), answered = first.answered, asked = first.asked)
        tally?.let { Checked(it, first.answered, first.asked) }
    }

    /**
     * For the background check: refresh every campaign this phone is in, and return the
     * reminders not shown yet. Each one is shown once.
     */
    suspend fun check(): List<PledgeNotice> {
        val out = mutableListOf<PledgeNotice>()
        for (r0 in watched()) {
            refresh(r0.campaign.id)
            val r = row(r0.campaign.id) ?: continue
            val c = r.campaign
            val now = clock()
            val told = r.stored.told.orEmpty()
            val counted = r.stored.counted ?: 0
            val kind = when (r.phase(now)) {
                Pledges.Phase.REACHED -> PledgeNotice.Kind.REACHED
                Pledges.Phase.GO, Pledges.Phase.AFTER ->
                    if (now >= c.startOn + Pledges.CHECK_IN_DAYS * Pledges.DAY && r.stored.didIt != true) PledgeNotice.Kind.CHECK_IN
                    else if (now < c.startOn + Pledges.GO_DAYS * Pledges.DAY) PledgeNotice.Kind.GO
                    else null
                Pledges.Phase.NOT_REACHED -> PledgeNotice.Kind.MISSED
                Pledges.Phase.GATHERING -> null
            } ?: continue
            if (kind.name in told) continue
            updateCampaign(c.id) { it.copy(told = told + kind.name) }
            out += PledgeNotice(kind, c.id, c.title, counted, maxOf(c.needed, r.stored.myNumber ?: 0), c.startOn)
        }
        return out
    }

    /** Campaigns the background check still has to look at. */
    fun watched(): List<PledgeRow> {
        val now = clock()
        return rows().filter { r ->
            r.pledged && r.stored.told.orEmpty().let { "MISSED" !in it && "CHECK_IN" !in it } &&
                now < r.campaign.startOn + 30 * Pledges.DAY
        }
    }

    // ---- internals -----------------------------------------------------------------------

    private fun relaysFor(c: Pledges.Campaign) = (relays() + c.relays).distinct()

    /** Send [events] to every relay; returns how many relays took [countId] (or the first event). */
    private suspend fun send(c: Pledges.Campaign, events: List<NostrEvent>, countId: String? = null): Int {
        val id = countId ?: events.first().id
        val results = runCatching { clientFor(orbot()).publish(relaysFor(c), events) }.getOrDefault(emptyList())
        return results.count { id in it.accepted }
    }

    private suspend fun retally(id: String, checkedAt: Long? = null, answered: Int? = null, asked: Int? = null): Pledges.Tally? {
        val c = row(id)?.campaign ?: return null
        val t = Pledges.tally(c, loadEvents(id).values)
        updateCampaign(id) {
            it.copy(
                counted = t.counted, withdrawnCount = t.withdrawn, rejected = t.rejected, didItCount = t.didIt,
                checkedAt = checkedAt ?: it.checkedAt, answered = answered ?: it.answered, asked = asked ?: it.asked,
            )
        }
        return t
    }

    private val eventsLock = Any()

    private fun eventsFile(id: String) = File(dir, "events-${id.take(32)}.json")

    private fun loadEvents(id: String): Map<String, NostrEvent> = synchronized(eventsLock) {
        val f = eventsFile(id)
        if (!f.isFile) return emptyMap()
        runCatching {
            JsonParser.parseString(f.readText()).asJsonArray
                .mapNotNull { (it as? com.google.gson.JsonObject)?.let(NostrEvent::from) }
                .associateBy { it.id }
        }.getOrDefault(emptyMap())
    }

    /** Add the valid ones of [events] to [id]'s store. Returns how many were new. */
    private fun mergeEvents(id: String, events: List<NostrEvent>): Int = synchronized(eventsLock) {
        val have = loadEvents(id).toMutableMap()
        val fresh = events.filter { it.id !in have }.distinctBy { it.id }.filter { it.isValid() }
        if (fresh.isEmpty()) return 0
        fresh.forEach { have[it.id] = it }
        val keep = have.values.sortedBy { it.createdAt }.takeLast(RelayClient.MAX_EVENTS)
        dir.mkdirs()
        writeAtomic(eventsFile(id), keep.joinToString(",", "[", "]") { it.toJson() })
        fresh.size
    }

    private suspend fun updateCampaign(id: String, change: (StoredCampaign) -> StoredCampaign) = update { s ->
        s.copy(campaigns = s.campaigns.orEmpty().map { if (campaignOf(it)?.id == id) change(it) else it })
    }

    private suspend fun update(change: (PledgeStore) -> PledgeStore) = mutex.withLock {
        val next = change(_store.value)
        dir.mkdirs()
        writeAtomic(storeFile, gson.toJson(next))
        _store.value = next
    }

    private fun load(): PledgeStore = runCatching {
        gson.fromJson(storeFile.readText(), PledgeStore::class.java)
    }.getOrNull() ?: PledgeStore()

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }
}
