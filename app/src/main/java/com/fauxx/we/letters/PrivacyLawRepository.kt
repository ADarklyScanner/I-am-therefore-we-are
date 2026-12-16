package com.fauxx.we.letters

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The law list shipped in assets/privacy_laws.json. */
@Singleton
class PrivacyLawRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val all: List<PrivacyLaw> by lazy {
        context.assets.open("privacy_laws.json").bufferedReader().use { PrivacyLaws.parse(it.readText()) }
    }

    fun byId(id: String?): PrivacyLaw =
        all.firstOrNull { it.id == id } ?: all.first { it.id == PrivacyLaws.OTHER }

    /** The law for a letter: the one it was written under, or Nevada for letters older than the picker. */
    fun forBroker(broker: Broker): PrivacyLaw = byId(broker.lawId ?: PrivacyLaws.LEGACY)
}
