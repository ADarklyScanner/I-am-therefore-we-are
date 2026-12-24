package com.fauxx.we.fcra.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fauxx.we.fcra.FcraLetter
import com.fauxx.we.fcra.FcraMember
import com.fauxx.we.fcra.FcraRepository
import com.fauxx.we.shadow.ReportingCompany
import com.fauxx.we.shadow.ShadowFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Letters to screening companies: the member's details, drafts and mailing dates. All on this phone. */
@HiltViewModel
class FcraViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repo: FcraRepository,
) : ViewModel() {

    val companies: Map<String, ReportingCompany> by lazy {
        ShadowFiles.parse(context.assets.open("reporting_companies.json").bufferedReader().use { it.readText() })
            .companies.associateBy { it.id }
    }

    val member: StateFlow<FcraMember> = repo.member
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FcraMember())

    val letters: StateFlow<List<FcraLetter>> = repo.letters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())

    fun saveMember(m: FcraMember) = viewModelScope.launch { repo.saveMember(m) }

    fun save(letter: FcraLetter) = viewModelScope.launch {
        if (letters.value.any { it.id == letter.id }) repo.change(letter.id) { letter } else repo.add(letter)
    }

    fun markMailed(id: String, mailed: Boolean) = viewModelScope.launch {
        repo.change(id) { it.copy(mailedAt = if (mailed) System.currentTimeMillis() else null, deliveredAt = null) }
    }

    fun markDelivered(id: String, delivered: Boolean) = viewModelScope.launch {
        repo.change(id) { it.copy(deliveredAt = if (delivered) System.currentTimeMillis() else null) }
    }

    fun markAnswered(id: String, answered: Boolean) = viewModelScope.launch {
        repo.change(id) { it.copy(answeredAt = if (answered) System.currentTimeMillis() else null) }
    }

    fun remove(id: String) = viewModelScope.launch { repo.remove(id) }

    fun clearAll() = viewModelScope.launch { repo.clearAll() }
}
