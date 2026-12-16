package com.fauxx.we.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class FlaggedApp(val packageName: String, val label: String, val found: List<SdkSignature>)

data class AppScanState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val flagged: List<FlaggedApp> = emptyList(),
    val finishedAt: Long? = null,
)

/** Scans the apps on the launcher for the tracking code in [SdkSignatures]. Results stay in memory. */
@Singleton
class AppScanRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _state = MutableStateFlow(AppScanState())
    val state: StateFlow<AppScanState> = _state.asStateFlow()

    suspend fun scan() = withContext(Dispatchers.IO) {
        if (_state.value.running) return@withContext
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 || it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0 }
        _state.value = AppScanState(running = true, total = apps.size)
        val flagged = mutableListOf<FlaggedApp>()
        apps.forEachIndexed { i, app ->
            val paths = listOfNotNull(app.sourceDir) + app.splitSourceDirs.orEmpty()
            val found = SdkScanner.scanApk(paths)
            if (found.isNotEmpty()) flagged += FlaggedApp(app.packageName, label(pm, app), found)
            _state.value = _state.value.copy(done = i + 1, flagged = flagged.sortedBy { it.label.lowercase() })
        }
        _state.value = _state.value.copy(running = false, finishedAt = System.currentTimeMillis())
    }

    private fun label(pm: PackageManager, app: ApplicationInfo): String =
        runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName)
}
