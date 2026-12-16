package com.fauxx.we.letters

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** What a letter can ask for. A law lists the ones it gives the member. */
enum class PrivacyRight {
    DELETE, OPT_OUT_SALE, OPT_OUT_ADS, ACCESS, OBJECT_MARKETING, WITHDRAW_CONSENT,
}

/**
 * One place's privacy law, from assets/privacy_laws.json (see docs/PRIVACY-LAWS.md for the table
 * and sources). A place with no law has a null [law] and no deadline; its letter asks anyway.
 */
data class PrivacyLaw(
    val id: String,
    val group: String,
    val region: String,
    /** Fills "I am ___." in the letter. */
    val resident: String,
    val law: String?,
    val citation: String?,
    val rights: List<PrivacyRight>?,
    val responseDays: Int?,
    val extensionDays: Int?,
    val responseMonths: Int?,
    val extensionMonths: Int?,
    val enforcer: String?,
    val complaintUrl: String?,
    val sourceUrl: String?,
    val checked: String,
    val note: String?,
    val toolLabel: String?,
    val toolUrl: String?,
) {
    val hasLaw: Boolean get() = law != null
    val hasDeadline: Boolean get() = (responseDays ?: 0) > 0 || (responseMonths ?: 0) > 0
    val canExtend: Boolean get() = (extensionDays ?: 0) > 0 || (extensionMonths ?: 0) > 0
    fun gives(right: PrivacyRight): Boolean = rights.orEmpty().contains(right)

    /** "45 days", "1 month" */
    val responseText: String? get() = when {
        (responseMonths ?: 0) > 0 -> plural(responseMonths!!, "month")
        (responseDays ?: 0) > 0 -> plural(responseDays!!, "day")
        else -> null
    }

    val extensionText: String? get() = when {
        (extensionMonths ?: 0) > 0 -> plural(extensionMonths!!, "month")
        (extensionDays ?: 0) > 0 -> plural(extensionDays!!, "day")
        else -> null
    }

    private fun plural(n: Int, unit: String) = if (n == 1) "1 $unit" else "$n ${unit}s"
}

object PrivacyLaws {
    const val OTHER = "other"
    const val US_OTHER = "us-other"

    /** Letters made before the law picker existed were Nevada letters. */
    const val LEGACY = "us-nv"

    private val listType = object : TypeToken<List<PrivacyLaw>>() {}.type

    fun parse(json: String): List<PrivacyLaw> = Gson().fromJson(json, listType)

    private val EEA = setOf(
        "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU", "IE", "IT",
        "LV", "LT", "LU", "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "IS", "LI", "NO",
    )

    /**
     * A first guess from the phone's region setting. US states and Quebec can't be told from it,
     * so those wait for the member to pick.
     */
    fun guessFromCountry(country: String?): String? = when (country?.uppercase()) {
        null, "" -> null
        in EEA -> "eu"
        "GB" -> "uk"
        "BR" -> "br"
        "US", "CA" -> null
        else -> OTHER
    }
}
