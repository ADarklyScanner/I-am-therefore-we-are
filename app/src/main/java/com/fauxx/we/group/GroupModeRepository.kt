package com.fauxx.we.group

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** This phone's group mode state. Only the phrase and a local seed are kept, on this phone. */
data class GroupState(
    val phrase: String?,
    val plan: PhonePlan?,
    /** True once this week's start time for this phone has passed. */
    val active: Boolean,
) {
    val joined: Boolean get() = phrase != null
}

@Singleton
class GroupModeRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val PHRASE = stringPreferencesKey("we_group_phrase")
        val SEED = stringPreferencesKey("we_group_install_seed")
    }

    /** Ticks now and every few minutes, so week changes and start times are picked up. */
    private val clock: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(TICK_MS)
        }
    }

    val state: Flow<GroupState> = combine(dataStore.data, clock) { prefs, now ->
        val phrase = prefs[Keys.PHRASE]
        val seed = prefs[Keys.SEED]
        if (phrase == null || seed == null) {
            GroupState(phrase = null, plan = null, active = false)
        } else {
            val plan = GroupThemes.phonePlan(phrase, seed, GroupThemes.weekIndex(now))
            GroupState(phrase = phrase, plan = plan, active = now >= plan.startsAtMillis)
        }
    }

    /** What the targeting engine should mix in now. */
    val blend: Flow<GroupBlend?> = state.map { s ->
        val plan = s.plan
        if (s.active && plan != null) GroupBlend(plan.slice, plan.share) else null
    }

    /** Join with [rawPhrase]. Returns false if the phrase is too short to be hard to guess. */
    suspend fun join(rawPhrase: String): Boolean {
        val phrase = GroupThemes.normalizePhrase(rawPhrase)
        if (phrase.length < GroupThemes.MIN_PHRASE_LENGTH) return false
        dataStore.edit { prefs ->
            prefs[Keys.PHRASE] = phrase
            if (prefs[Keys.SEED] == null) prefs[Keys.SEED] = newSeed()
        }
        return true
    }

    suspend fun leave() {
        dataStore.edit { it.remove(Keys.PHRASE) }
    }

    private fun newSeed(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TICK_MS = 5 * 60_000L
    }
}
