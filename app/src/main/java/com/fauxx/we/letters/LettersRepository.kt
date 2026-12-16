package com.fauxx.we.letters

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The member's opt-out letters, kept on this phone only. */
@Singleton
class LettersRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val gson = Gson()
    private val listType = object : TypeToken<List<Broker>>() {}.type

    private object Keys {
        val BROKERS = stringPreferencesKey("we_brokers_json")
        val NAME = stringPreferencesKey("we_member_name")
        val EMAIL = stringPreferencesKey("we_member_email")
        val REGION = stringPreferencesKey("we_member_region")
    }

    val brokers: Flow<List<Broker>> = dataStore.data.map { decode(it[Keys.BROKERS]) }

    val member: Flow<MemberDetails> = dataStore.data.map {
        MemberDetails(it[Keys.NAME].orEmpty(), it[Keys.EMAIL].orEmpty(), it[Keys.REGION].orEmpty())
    }

    suspend fun saveMember(details: MemberDetails) {
        dataStore.edit {
            it[Keys.NAME] = details.fullName.trim()
            it[Keys.EMAIL] = details.email.trim()
        }
    }

    suspend fun saveRegion(id: String) {
        dataStore.edit { it[Keys.REGION] = id }
    }

    suspend fun add(broker: Broker) = update { it + broker }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    suspend fun change(id: String, transform: (Broker) -> Broker) =
        update { list -> list.map { if (it.id == id) transform(it) else it } }

    private suspend fun update(transform: (List<Broker>) -> List<Broker>) {
        dataStore.edit { prefs ->
            prefs[Keys.BROKERS] = gson.toJson(transform(decode(prefs[Keys.BROKERS])))
        }
    }

    private fun decode(json: String?): List<Broker> =
        if (json.isNullOrBlank()) emptyList()
        else runCatching { gson.fromJson<List<Broker>>(json, listType) }.getOrNull().orEmpty()
}
