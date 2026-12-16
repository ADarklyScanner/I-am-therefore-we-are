package com.fauxx.we.ui

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fauxx.data.db.ActionLogDao
import com.fauxx.data.querybank.CategoryPool
import com.fauxx.targeting.layer2.ProfileSnapshotDao
import com.fauxx.ui.InstalledApps
import com.fauxx.we.apps.AppScanRepository
import com.fauxx.we.apps.AppScanState
import com.fauxx.we.group.GroupModeRepository
import com.fauxx.we.group.GroupState
import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.Company
import com.fauxx.we.letters.CompanyRepository
import com.fauxx.we.letters.LettersRepository
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.letters.PrivacyLaw
import com.fauxx.we.letters.PrivacyLawRepository
import com.fauxx.we.letters.PrivacyLaws
import com.fauxx.we.links.LinkCleaner
import com.fauxx.we.links.LinkRulesRepository
import com.fauxx.we.scoreboard.PlatformScore
import com.fauxx.we.scoreboard.Scoreboard
import com.fauxx.we.setup.SetupItem
import com.fauxx.we.shadow.ReportingCompany
import com.fauxx.we.shadow.ReportingList
import com.fauxx.we.shadow.ShadowFiles
import com.fauxx.we.setup.SetupItems
import com.fauxx.we.cart.SameCart
import com.fauxx.we.group.GroupThemes
import com.fauxx.we.meta.OffMetaActivity
import com.fauxx.we.noise.NoiseCheck
import com.fauxx.we.gpc.GpcCase
import com.fauxx.we.settlements.SettlementList
import com.fauxx.we.settlements.SettlementMatch
import com.fauxx.we.settlements.Settlements
import android.net.Uri
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ShadowRow(val company: ReportingCompany, val askedAt: Long?)

data class SetupRow(val item: SetupItem, val done: Boolean, val autoDetected: Boolean)

data class ScoreboardState(val scores: List<PlatformScore>, val waiting: List<String>)

/** Actions this phone has sent in its group slice since this week's start time. */
data class GroupActivity(val perTheme: Map<CategoryPool, Int>) {
    val total: Int get() = perTheme.values.sum()
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class WeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val group: GroupModeRepository,
    private val letters: LettersRepository,
    private val laws: PrivacyLawRepository,
    private val actionLogDao: ActionLogDao,
    private val profileSnapshotDao: ProfileSnapshotDao,
    private val linkRules: LinkRulesRepository,
    private val companies: CompanyRepository,
    private val appScan: AppScanRepository,
) : ViewModel() {

    private val setupDoneKey = stringSetPreferencesKey("we_setup_done")
    private val installed = InstalledApps.system(context)

    /** Bumped when the screen comes back, so installed apps are checked again. */
    private val refresh = MutableStateFlow(0)

    val groupState: StateFlow<GroupState> = group.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupState(null, null, false))

    val groupActivity: StateFlow<GroupActivity?> = combine(groupState, refresh, actionLogDao.countSince(0)) { s, _, _ -> s }
        .mapLatest { s ->
            val plan = s.plan
            if (!s.active || plan == null) null
            else {
                val counts = actionLogDao.countPerCategorySince(plan.startsAtMillis)
                    .associate { it.category to it.count }
                GroupActivity(plan.slice.associateWith { counts[it] ?: 0 })
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _joinError = MutableStateFlow(false)
    val joinError: StateFlow<Boolean> = _joinError.asStateFlow()

    fun join(phrase: String) = viewModelScope.launch { _joinError.value = !group.join(phrase) }
    fun leave() = viewModelScope.launch { group.leave() }

    val setup: StateFlow<List<SetupRow>> = combine(dataStore.data, refresh) { prefs, _ ->
        val ticked = prefs[setupDoneKey].orEmpty()
        SetupItems.ALL.map { item ->
            val auto = item.packageNames.any { installed.isInstalled(it) }
            SetupRow(item, done = auto || item.id in ticked, autoDetected = auto)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTicked(id: String, done: Boolean) = viewModelScope.launch {
        dataStore.edit { prefs ->
            val now = prefs[setupDoneKey].orEmpty()
            prefs[setupDoneKey] = if (done) now + id else now - id
        }
    }

    fun onResume() { refresh.value++ }

    val scoreboard: StateFlow<ScoreboardState> = profileSnapshotDao.observeAll()
        .mapLatest { snapshots ->
            val pushedCache = HashMap<Long, Set<CategoryPool>>()
            for (since in snapshots.map { it.capturedAt }.distinct()) {
                pushedCache[since] = actionLogDao.countPerCategorySince(since)
                    .filter { it.count > 0 }.map { it.category }.toSet()
            }
            ScoreboardState(
                scores = Scoreboard.compute(snapshots) { pushedCache[it].orEmpty() },
                waiting = Scoreboard.waiting(snapshots),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScoreboardState(emptyList(), emptyList()))

    val brokers: StateFlow<List<Broker>> = letters.brokers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val member: StateFlow<MemberDetails> = letters.member
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MemberDetails())

    /** Ticks with the clock so overdue letters show without leaving the screen. */
    val now: StateFlow<Long> = refresh.map { System.currentTimeMillis() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())

    val allLaws: List<PrivacyLaw> get() = laws.all

    /** The member's pick, or a guess from the phone's region, or null when it needs a pick. */
    val memberLaw: StateFlow<PrivacyLaw?> = member.map { m ->
        val id = m.regionId.ifBlank { PrivacyLaws.guessFromCountry(java.util.Locale.getDefault().country).orEmpty() }
        if (id.isBlank()) null else laws.byId(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun lawFor(broker: Broker): PrivacyLaw = laws.forBroker(broker)

    fun saveMember(details: MemberDetails) = viewModelScope.launch { letters.saveMember(details) }

    fun setRegion(id: String) = viewModelScope.launch { letters.saveRegion(id) }

    // ------------------------------------------------------------ App scan

    val appScanState: StateFlow<AppScanState> = appScan.state

    fun scanApps() = viewModelScope.launch { appScan.scan() }

    // ------------------------------------------------------------ Shadow files

    private val shadowKey = stringSetPreferencesKey("we_shadow_asked")

    val shadowList: ReportingList by lazy {
        ShadowFiles.parse(context.assets.open("reporting_companies.json").bufferedReader().use { it.readText() })
    }

    val shadow: StateFlow<List<ShadowRow>> = dataStore.data.map { prefs ->
        val asked = ShadowFiles.decode(prefs[shadowKey].orEmpty())
        shadowList.companies.map { ShadowRow(it, asked[it.id]) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun markAsked(id: String, asked: Boolean) = viewModelScope.launch {
        dataStore.edit { prefs ->
            val map = ShadowFiles.decode(prefs[shadowKey].orEmpty()).toMutableMap()
            if (asked) map[id] = System.currentTimeMillis() else map.remove(id)
            prefs[shadowKey] = ShadowFiles.encode(map)
        }
    }

    // ------------------------------------------------------------ Company lookup

    val californiaAt: StateFlow<Long?> = companies.californiaAt

    private val _californiaBusy = MutableStateFlow(false)
    val californiaBusy: StateFlow<Boolean> = _californiaBusy.asStateFlow()

    suspend fun searchCompanies(query: String): List<Company> =
        if (query.trim().length < 2) emptyList()
        else companies.directory().search(query, memberLaw.value?.id)

    fun downloadCalifornia(done: (Int?) -> Unit) = viewModelScope.launch {
        _californiaBusy.value = true
        val n = companies.downloadCalifornia()
        _californiaBusy.value = false
        done(n)
    }

    fun removeCalifornia() = companies.removeCalifornia()

    // ------------------------------------------------------------ Link cleaner

    /** When the full ClearURLs list was downloaded, or null if only the built-in rules are in use. */
    val linkListDownloadedAt: StateFlow<Long?> = linkRules.downloadedAt

    private val _linkListBusy = MutableStateFlow(false)
    val linkListBusy: StateFlow<Boolean> = _linkListBusy.asStateFlow()

    suspend fun cleanLinks(text: String): LinkCleaner.Result =
        withContext(Dispatchers.Default) { linkRules.cleaner().cleanText(text) }

    /** Download the ClearURLs list; [done] gets whether it worked. */
    fun downloadLinkList(done: (Boolean) -> Unit) = viewModelScope.launch {
        _linkListBusy.value = true
        val ok = linkRules.download()
        _linkListBusy.value = false
        done(ok)
    }

    fun removeLinkList() = linkRules.remove()

    fun addBroker(name: String, email: String, website: String) = viewModelScope.launch {
        letters.add(
            Broker(
                name = name.trim(),
                requestEmail = email.trim().ifBlank { null },
                requestWebsite = website.trim().ifBlank { null }
                    ?.let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" },
                lawId = memberLaw.value?.id ?: PrivacyLaws.OTHER,
            )
        )
    }

    fun removeBroker(id: String) = viewModelScope.launch { letters.remove(id) }

    fun markSent(id: String) = viewModelScope.launch {
        letters.change(id) { it.copy(sentAt = System.currentTimeMillis(), answeredAt = null) }
    }

    fun markExtended(id: String, extended: Boolean) = viewModelScope.launch {
        letters.change(id) { it.copy(extended = extended) }
    }

    fun markAnswered(id: String, answered: Boolean) = viewModelScope.launch {
        letters.change(id) { it.copy(answeredAt = if (answered) System.currentTimeMillis() else null) }
    }

    // ------------------------------------------------------------ Noise check

    private val _noise = MutableStateFlow<List<NoiseCheck.Result>?>(null)
    val noise: StateFlow<List<NoiseCheck.Result>?> = _noise.asStateFlow()

    fun runNoiseCheck() = viewModelScope.launch {
        val since = System.currentTimeMillis() - NoiseCheck.WEEK_MS
        val actions = actionLogDao.getAllForExport()
            .filter { it.timestamp > since }
            .map { NoiseCheck.Action(it.timestamp, it.category.name, it.detail) }
        _noise.value = withContext(Dispatchers.Default) { NoiseCheck.run(actions) }
    }

    // ------------------------------------------------------------ Who feeds Meta

    private val metaKey = stringPreferencesKey("we_meta_senders")
    private val metaAtKey = stringPreferencesKey("we_meta_read_at")
    private val gson = Gson()
    private val senderListType = object : TypeToken<List<OffMetaActivity.Sender>>() {}.type

    val metaSenders: StateFlow<List<OffMetaActivity.Sender>> = dataStore.data.map { prefs ->
        prefs[metaKey]?.let { runCatching { gson.fromJson<List<OffMetaActivity.Sender>>(it, senderListType) }.getOrNull() }
            .orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _metaBusy = MutableStateFlow(false)
    val metaBusy: StateFlow<Boolean> = _metaBusy.asStateFlow()

    /** Reads a Facebook download (zip or the JSON file); [done] gets the number of companies, or null. */
    fun importMeta(uri: Uri, done: (Int?) -> Unit) = viewModelScope.launch {
        _metaBusy.value = true
        val senders = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    val input = java.io.BufferedInputStream(raw)
                    input.mark(4)
                    val head = ByteArray(2)
                    val n = input.read(head)
                    input.reset()
                    OffMetaActivity.read(input, isZip = n == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte())
                }
            }.getOrNull()
        }
        if (!senders.isNullOrEmpty()) {
            dataStore.edit {
                it[metaKey] = gson.toJson(senders)
                it[metaAtKey] = System.currentTimeMillis().toString()
            }
        }
        _metaBusy.value = false
        done(senders?.size)
    }

    fun clearMeta() = viewModelScope.launch {
        dataStore.edit {
            it.remove(metaKey)
            it.remove(metaAtKey)
        }
    }

    // ------------------------------------------------------------ Same Cart

    private val cartMineKey = stringPreferencesKey("we_cart_mine")
    private val cartPastedKey = stringPreferencesKey("we_cart_pasted")

    data class CartState(
        val week: Long,
        val items: List<String>,
        val mine: SameCart.Entry?,
        val pasted: String,
        val comparisons: List<SameCart.Comparison>,
        val codesThisWeek: Int,
    )

    val cart: StateFlow<CartState?> = combine(dataStore.data, groupState, now) { prefs, g, t ->
        val week = GroupThemes.weekIndex(t)
        val mine = prefs[cartMineKey]?.let { SameCart.decodeAll(it).firstOrNull() }?.takeIf { it.week == week }
        val pasted = prefs[cartPastedKey].orEmpty()
        val entries = SameCart.decodeAll(pasted) + listOfNotNull(mine)
        CartState(
            week = week,
            items = SameCart.weekItems(g.phrase, week),
            mine = mine,
            pasted = pasted,
            comparisons = SameCart.compare(entries, g.phrase, week),
            codesThisWeek = entries.filter { it.week == week }.distinct().size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Saves this phone's prices and returns the code to share. */
    fun saveCart(store: String, place: String, prices: List<String>): String {
        val week = GroupThemes.weekIndex(System.currentTimeMillis())
        val code = SameCart.encode(SameCart.Entry(week, store, place, prices.map { SameCart.parsePrice(it) }))
        viewModelScope.launch { dataStore.edit { it[cartMineKey] = code } }
        return code
    }

    fun savePastedCodes(text: String) = viewModelScope.launch { dataStore.edit { it[cartPastedKey] = text.take(20_000) } }

    // ------------------------------------------------------------ Settlements

    val settlementList: SettlementList by lazy {
        Settlements.parse(context.assets.open("settlements.json").bufferedReader().use { it.readText() })
    }

    val settlements: StateFlow<List<SettlementMatch>> = combine(member, now) { m, t ->
        Settlements.match(settlementList, m.regionId, { installed.isInstalled(it) }, t)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ------------------------------------------------------------ Warn, then complain (GPC)

    private val gpcKey = stringPreferencesKey("we_gpc_cases")
    private val gpcListType = object : TypeToken<List<GpcCase>>() {}.type

    val gpcCases: StateFlow<List<GpcCase>> = dataStore.data.map { prefs ->
        prefs[gpcKey]?.let { runCatching { gson.fromJson<List<GpcCase>>(it, gpcListType) }.getOrNull() }.orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun editGpc(change: (List<GpcCase>) -> List<GpcCase>) = viewModelScope.launch {
        dataStore.edit { prefs ->
            val cur = prefs[gpcKey]?.let { runCatching { gson.fromJson<List<GpcCase>>(it, gpcListType) }.getOrNull() }.orEmpty()
            prefs[gpcKey] = gson.toJson(change(cur))
        }
    }

    fun addGpc(site: String, email: String, seen: String) = editGpc {
        it + GpcCase(
            id = java.util.UUID.randomUUID().toString(),
            site = site.trim().removePrefix("https://").removePrefix("http://").trimEnd('/'),
            email = email.trim().ifBlank { null },
            seen = seen.trim(),
            flaggedAt = System.currentTimeMillis(),
        )
    }

    fun markGpcSent(id: String) = editGpc { l -> l.map { if (it.id == id) it.copy(sentAt = System.currentTimeMillis()) else it } }
    fun markGpcFixed(id: String, fixed: Boolean) = editGpc { l ->
        l.map { if (it.id == id) it.copy(fixedAt = if (fixed) System.currentTimeMillis() else null) else it }
    }
    fun markGpcComplained(id: String) = editGpc { l -> l.map { if (it.id == id) it.copy(complainedAt = System.currentTimeMillis()) else it } }
    fun removeGpc(id: String) = editGpc { l -> l.filterNot { it.id == id } }
}
