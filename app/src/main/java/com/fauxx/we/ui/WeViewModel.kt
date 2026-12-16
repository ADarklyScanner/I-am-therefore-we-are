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
import com.fauxx.we.group.GroupModeRepository
import com.fauxx.we.group.GroupState
import com.fauxx.we.letters.Broker
import com.fauxx.we.letters.LettersRepository
import com.fauxx.we.letters.MemberDetails
import com.fauxx.we.scoreboard.PlatformScore
import com.fauxx.we.scoreboard.Scoreboard
import com.fauxx.we.setup.SetupItem
import com.fauxx.we.setup.SetupItems
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    private val actionLogDao: ActionLogDao,
    private val profileSnapshotDao: ProfileSnapshotDao,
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

    fun saveMember(details: MemberDetails) = viewModelScope.launch { letters.saveMember(details) }

    fun addBroker(name: String, email: String, website: String) = viewModelScope.launch {
        letters.add(
            Broker(
                name = name.trim(),
                requestEmail = email.trim().ifBlank { null },
                requestWebsite = website.trim().ifBlank { null }
                    ?.let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" },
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
}
