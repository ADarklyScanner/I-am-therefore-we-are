package com.fauxx.we.links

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
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The link cleaner's rules: the app's own list, plus the full ClearURLs list if the member
 * downloaded it. The download is checked against the hash ClearURLs publishes beside it.
 */
@Singleton
class LinkRulesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val file get() = File(context.filesDir, FILE_NAME)

    /** When the ClearURLs list was downloaded, or null if it isn't. */
    private val _downloadedAt = MutableStateFlow(file.takeIf { it.exists() }?.lastModified())
    val downloadedAt: StateFlow<Long?> = _downloadedAt.asStateFlow()

    @Volatile private var cached: LinkCleaner? = null

    private val builtIn: List<LinkCleaner.Provider> by lazy {
        LinkCleaner.parse(context.assets.open(ASSET).bufferedReader().use { it.readText() })
    }

    /** Built once, then reused. Call off the main thread: the full list has thousands of rules. */
    fun cleaner(): LinkCleaner = cached ?: synchronized(this) {
        cached ?: LinkCleaner(builtIn + downloaded()).also { cached = it }
    }

    private fun downloaded(): List<LinkCleaner.Provider> =
        if (!file.exists()) emptyList()
        else runCatching { LinkCleaner.parse(file.readText()) }.getOrDefault(emptyList())

    /** Download the ClearURLs list. Returns false if the download or the hash check fails. */
    suspend fun download(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = fetch(LIST_URL)
            val hash = fetch(HASH_URL).decodeToString().trim().lowercase()
            val actual = MessageDigest.getInstance("SHA-256").digest(body)
                .joinToString("") { "%02x".format(it) }
            check(actual == hash) { "hash mismatch" }
            LinkCleaner.parse(body.decodeToString()) // must read before it replaces the old file
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeBytes(body)
            check(tmp.renameTo(file))
            changed()
            true
        }.getOrDefault(false)
    }

    fun remove() {
        file.delete()
        changed()
    }

    private fun changed() {
        synchronized(this) { cached = null }
        _downloadedAt.value = file.takeIf { it.exists() }?.lastModified()
    }

    private fun fetch(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        return try {
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val ASSET = "link_rules.json"
        const val FILE_NAME = "clearurls_rules.json"
        const val LIST_URL = "https://rules2.clearurls.xyz/data.minify.json"
        const val HASH_URL = "https://rules2.clearurls.xyz/rules.minify.hash"
        const val LIST_PAGE = "https://docs.clearurls.xyz/latest/specs/rules/"
    }
}
