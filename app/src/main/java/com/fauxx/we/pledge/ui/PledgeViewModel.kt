package com.fauxx.we.pledge.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fauxx.R
import com.fauxx.locale.AppLocale
import com.fauxx.we.pledge.PledgeBook
import com.fauxx.we.pledge.PledgeRepository
import com.fauxx.we.pledge.PledgeRow
import com.fauxx.we.pledge.PledgeSchedule
import com.fauxx.we.pledge.Pledges
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PledgeSettings(val relays: List<String>, val orbot: Boolean)

@HiltViewModel
class PledgeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val book: PledgeRepository,
) : ViewModel() {

    val rows: StateFlow<List<PledgeRow>> = book.store.map { book.rows(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis() / 1000)
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis() / 1000)

    val settings: StateFlow<PledgeSettings> = book.store
        .map { PledgeSettings(it.relays ?: Pledges.DEFAULT_RELAYS, it.orbot == true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PledgeSettings(Pledges.DEFAULT_RELAYS, false))

    private val _busy = MutableStateFlow(setOf<String>())
    /** Campaign ids (and [ADDING], [CREATING]) with work under way. */
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    private val _problems = MutableStateFlow<List<String>>(emptyList())
    val createProblems: StateFlow<List<String>> = _problems.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        if (book.watched().isNotEmpty()) PledgeSchedule.start(context)
    }

    private fun say(@StringRes id: Int, vararg args: Any) {
        _messages.tryEmit(AppLocale.localizedContext(context).getString(id, *args))
    }

    private fun work(key: String, block: suspend () -> Unit) = viewModelScope.launch {
        if (key in _busy.value) return@launch
        _busy.update { it + key }
        try {
            block()
        } finally {
            _busy.update { it - key }
        }
    }

    private fun report(r: PledgeBook.SendResult) = when (r) {
        is PledgeBook.SendResult.Sent -> if (r.took == 0) say(R.string.pledge_sent_none) else say(R.string.pledge_sent, r.took, r.asked)
        is PledgeBook.SendResult.Refused -> when (r.reason) {
            PledgeBook.SendResult.Reason.NEEDS_TOKEN -> say(R.string.pledge_needs_token)
            else -> say(R.string.pledge_closed)
        }
    }

    fun add(text: String, onDone: () -> Unit) = work(ADDING) {
        val r = book.add(text)
        if (r.campaigns + r.pledges == 0) {
            say(R.string.pledge_nothing_found)
        } else {
            say(R.string.pledge_added, r.campaigns, r.pledges)
            onDone()
            if (r.campaigns > 0) book.rows().filter { it.stored.checkedAt == null }.forEach { book.refresh(it.campaign.id) }
        }
    }

    fun create(
        template: Pledges.Template, title: String, target: String, action: String, needed: Int,
        reachBy: Long, startOn: Long, tokens: Boolean, onDone: () -> Unit,
    ) = work(CREATING) {
        when (val r = book.create(template, title, target, action, needed, reachBy, startOn, tokens)) {
            is PledgeBook.CreateResult.Problems -> _problems.value = r.problems
            is PledgeBook.CreateResult.Created -> {
                _problems.value = emptyList()
                say(R.string.pledge_created, r.relaysTook, r.relaysAsked)
                onDone()
            }
        }
    }

    fun clearProblems() { _problems.value = emptyList() }

    fun pledge(id: String) = work(id) {
        val r = book.pledge(id)
        report(r)
        if (r is PledgeBook.SendResult.Sent) PledgeSchedule.start(context)
    }

    fun resend(id: String) = work(id) { report(book.resend(id)) }
    fun takeBack(id: String) = work(id) { report(book.takeBack(id)) }
    fun didIt(id: String) = work(id) { report(book.didIt(id)) }

    fun refresh(id: String) = work(id) {
        book.refresh(id)?.let { say(R.string.pledge_counted, it.tally.counted, it.answered, it.asked) }
    }

    fun campaignCode(id: String): String? = book.campaignCode(id)
    fun myCode(id: String): String? = book.myCode(id)

    fun tokenRequest(id: String, onCode: (String) -> Unit) = work(id) {
        book.tokenRequest(id)?.let(onCode)
    }

    fun acceptToken(id: String, text: String, onDone: () -> Unit) = work(id) {
        if (book.acceptToken(id, text)) {
            say(R.string.pledge_token_saved)
            onDone()
        } else {
            say(R.string.pledge_token_bad)
        }
    }

    fun answerRequests(id: String, text: String, onAnswers: (String) -> Unit) = work(id) {
        val answers = book.answerRequests(id, text)
        if (answers == null) {
            say(R.string.pledge_none_to_sign)
        } else {
            onAnswers(answers.joinToString("\n"))
            say(R.string.pledge_answers_copied, answers.size)
        }
    }

    fun setMyNumber(id: String, n: Int?) = viewModelScope.launch { book.setMyNumber(id, n) }
    fun remove(id: String) = viewModelScope.launch { book.remove(id) }

    fun setRelays(text: String) = viewModelScope.launch {
        say(R.string.pledge_relays_saved, book.setRelays(text))
    }

    fun resetRelays() = viewModelScope.launch { book.resetRelays() }
    fun setOrbot(on: Boolean) = viewModelScope.launch { book.setOrbot(on) }

    companion object {
        const val ADDING = "adding"
        const val CREATING = "creating"
    }
}
