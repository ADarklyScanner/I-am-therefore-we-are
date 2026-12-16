package com.fauxx.we.letters

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** Company contacts: the bundled list, plus California's registry if the member downloads it. */
@Singleton
class CompanyRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val file get() = File(context.filesDir, FILE_NAME)

    private val _californiaAt = MutableStateFlow(file.takeIf { it.exists() }?.lastModified())
    val californiaAt: StateFlow<Long?> = _californiaAt.asStateFlow()

    @Volatile private var cached: CompanyDirectory? = null

    suspend fun directory(): CompanyDirectory = withContext(Dispatchers.Default) {
        cached ?: synchronized(this@CompanyRepository) {
            cached ?: CompanyDirectory(bundled() + california()).also { cached = it }
        }
    }

    private fun bundled(): List<Company> = CompanyDirectory.parseBundled(
        context.assets.open(ASSET).bufferedReader().use { it.readText() })

    private fun california(): List<Company> =
        if (!file.exists()) emptyList()
        else runCatching { CompanyDirectory.parseCalifornia(file.readText()) }.getOrDefault(emptyList())

    /** Download California's registry. Returns how many brokers it has, or null on failure. */
    suspend fun downloadCalifornia(): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL(CALIFORNIA_CSV).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            val body = try {
                check(conn.responseCode == 200)
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
            val parsed = CompanyDirectory.parseCalifornia(body.decodeToString())
            check(parsed.isNotEmpty())
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeBytes(body)
            check(tmp.renameTo(file))
            changed()
            parsed.size
        }.getOrNull()
    }

    fun removeCalifornia() {
        file.delete()
        changed()
    }

    private fun changed() {
        synchronized(this) { cached = null }
        _californiaAt.value = file.takeIf { it.exists() }?.lastModified()
    }

    companion object {
        const val ASSET = "companies.json"
        const val FILE_NAME = "california_brokers.csv"
        const val CALIFORNIA_CSV = "https://cppa.ca.gov/data_broker_registry/registry.csv"
    }
}
