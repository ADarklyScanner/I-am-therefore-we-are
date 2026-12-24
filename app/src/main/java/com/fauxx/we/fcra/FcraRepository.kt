package com.fauxx.we.fcra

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

/**
 * The member's details and letters to screening companies. Kept on this phone only: nothing here
 * is sent anywhere, and the app's backup rules leave it out of cloud backups and device moves.
 */
@Singleton
class FcraRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val gson = Gson()

    private object Keys {
        val MEMBER = stringPreferencesKey("we_fcra_member_json")
        val LETTERS = stringPreferencesKey("we_fcra_letters_json")
        /** The opt-out letters' name, used until the member fills in these details. */
        val OPT_OUT_NAME = stringPreferencesKey("we_member_name")
    }

    val member: Flow<FcraMember> = dataStore.data.map { prefs ->
        decodeMember(prefs[Keys.MEMBER]) ?: FcraMember(fullName = prefs[Keys.OPT_OUT_NAME].orEmpty())
    }

    val letters: Flow<List<FcraLetter>> = dataStore.data.map { decodeLetters(it[Keys.LETTERS]) }

    suspend fun saveMember(member: FcraMember) {
        dataStore.edit { it[Keys.MEMBER] = gson.toJson(member) }
    }

    suspend fun add(letter: FcraLetter) = update { it + letter }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    suspend fun change(id: String, transform: (FcraLetter) -> FcraLetter) =
        update { list -> list.map { if (it.id == id) transform(it) else it } }

    /** Deletes the member's details and every saved letter. */
    suspend fun clearAll() {
        dataStore.edit {
            it.remove(Keys.MEMBER)
            it.remove(Keys.LETTERS)
        }
    }

    private suspend fun update(transform: (List<FcraLetter>) -> List<FcraLetter>) {
        dataStore.edit { prefs -> prefs[Keys.LETTERS] = gson.toJson(transform(decodeLetters(prefs[Keys.LETTERS]))) }
    }

    private fun decodeMember(json: String?): FcraMember? = FcraStore.decodeMember(json)

    private fun decodeLetters(json: String?): List<FcraLetter> = FcraStore.decodeLetters(json)
}

/** Decoding kept apart from DataStore so tests can check it. */
object FcraStore {
    private val gson = Gson()
    private val listType = object : TypeToken<List<FcraLetter>>() {}.type

    fun encodeLetters(list: List<FcraLetter>): String = gson.toJson(list)

    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS")
    fun decodeMember(json: String?): FcraMember? {
        if (json.isNullOrBlank()) return null
        val m = runCatching { gson.fromJson(json, FcraMember::class.java) }.getOrNull() ?: return null
        return FcraMember(
            fullName = m.fullName ?: "", otherNames = m.otherNames ?: "", address = m.address ?: "",
            previousAddresses = m.previousAddresses ?: "", birthDate = m.birthDate ?: "",
            phone = m.phone ?: "", email = m.email ?: "",
        )
    }

    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS")
    fun decodeLetters(json: String?): List<FcraLetter> {
        if (json.isNullOrBlank()) return emptyList()
        val raw = runCatching { gson.fromJson<List<FcraLetter>>(json, listType) }.getOrNull().orEmpty()
        // Gson skips Kotlin defaults, so fill in anything an older or damaged save left null.
        return raw.filter { it != null && it.companyId != null && it.kind != null }.map {
            it.copy(
                id = it.id ?: java.util.UUID.randomUUID().toString(),
                deniedBy = it.deniedBy ?: "",
                noticeDate = it.noticeDate ?: "",
                items = (it.items ?: emptyList()).filter { item -> item != null }.map { item ->
                    item.copy(what = item.what ?: "", problem = item.problem ?: Problem.OTHER, why = item.why ?: "")
                },
                enclosures = (it.enclosures ?: emptyList()).filterNotNull(),
            )
        }
    }
}
