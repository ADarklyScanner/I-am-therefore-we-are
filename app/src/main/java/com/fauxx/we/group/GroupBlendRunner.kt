package com.fauxx.we.group

import com.fauxx.targeting.TargetingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the targeting engine's group mix in step with group mode. Started once from the app. */
@Singleton
class GroupBlendRunner @Inject constructor(
    private val repository: GroupModeRepository,
    private val engine: TargetingEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            repository.blend.distinctUntilChanged().collect { blend ->
                Timber.i("Group mix: %s", blend?.let { "${it.slice} at ${(it.share * 100).toInt()}%" } ?: "off")
                engine.setGroupBlend(blend)
            }
        }
    }
}
