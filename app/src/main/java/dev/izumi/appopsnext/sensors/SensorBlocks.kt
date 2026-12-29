package dev.izumi.appopsnext.sensors

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A failed replay keeps the saved request visible so the user can still remove it. */
internal enum class SensorBlockState(val requested: Boolean, val failed: Boolean = false) {
    /** Saved earlier and not applied by this process yet. */
    SAVED(true),
    BLOCKING(false),
    UPDATING_SAVED(true),
    BLOCKED(true),
    FAILED_TO_BLOCK(false, failed = true),
    FAILED_WITH_REQUEST(true, failed = true),
}

/** The saved requests, as package name to [SensorTarget.identity]. */
internal interface SensorBlockStore {
    fun load(): Map<String, String>

    fun save(target: SensorTarget)

    fun remove(packageName: String)
}

internal interface SensorBlockBackend {
    fun isReady(): Boolean

    /** The installed app as a target, or null when it is gone or cannot be blocked. */
    suspend fun find(packageName: String): SensorTarget?

    /** Whether the app is installed but hidden, as some freezers do. [find] does not see it then. */
    suspend fun isHidden(packageName: String): Boolean

    /** Throws unless [target] is still the installed app and the only one with its UID. */
    fun verify(target: SensorTarget)

    fun setBlocked(target: SensorTarget, blocked: Boolean)
}

/** Serializes startup replay and user requests, including when the detail page is closed. */
internal class SensorBlocks(
    private val store: SensorBlockStore,
    private val backend: SensorBlockBackend,
    private val scope: CoroutineScope,
    private val onFailure: (message: String, error: Exception) -> Unit,
) {
    private val mutex = Mutex()
    private val states = MutableStateFlow<Map<SensorTarget, SensorBlockState>>(emptyMap())
    val state = states.asStateFlow()

    /** Shows the saved requests before privileged access is there to apply them. */
    fun loadSaved() = launchLocked {
        for ((name, identity) in store.load()) {
            val target = SensorTarget.fromSaved(name, identity) ?: continue
            if (target !in states.value) states.value += target to SensorBlockState.SAVED
        }
    }

    /**
     * Applies the saved requests again. With [onlyMissing], those this process
     * has already applied are left alone.
     */
    fun replay(onlyMissing: Boolean = false) = launchLocked {
        if (!backend.isReady()) return@launchLocked
        for ((name, identity) in store.load()) {
            val target = try {
                // A hidden app keeps its request, which applies once it is shown again.
                backend.find(name) ?: if (backend.isHidden(name)) continue else null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Keep the saved request for the next connection and continue with other apps.
                onFailure("Could not read the app to block its sensors again. package=$name", error)
                continue
            }
            if (target == null || target.identity != identity) {
                store.remove(name)
                states.value = states.value.filterKeys { it.packageName != name }
                continue
            }
            if (onlyMissing && states.value[target] == SensorBlockState.BLOCKED) continue
            applyLocked(target, blocked = true)
        }
    }

    fun setBlocked(target: SensorTarget, blocked: Boolean) = launchLocked { applyLocked(target, blocked) }

    private fun launchLocked(block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) { mutex.withLock { block() } }
    }

    private fun applyLocked(target: SensorTarget, blocked: Boolean) {
        val saved = store.load()[target.packageName] == target.identity
        states.value += target to if (saved) SensorBlockState.UPDATING_SAVED else SensorBlockState.BLOCKING
        var savedNow = false
        try {
            check(backend.isReady()) { "Privileged access is unavailable" }
            backend.verify(target)
            if (blocked && !saved) {
                // Saved first: a block that outlives a timeout or this process must
                // not be left in place with nothing here that shows or removes it.
                store.save(target)
                savedNow = true
            }
            backend.setBlocked(target, blocked)
            if (blocked) {
                states.value += target to SensorBlockState.BLOCKED
            } else {
                store.remove(target.packageName)
                states.value -= target
            }
        } catch (error: Exception) {
            onFailure("Could not change sensor access. package=${target.packageName}, block=$blocked", error)
            val stillSaved = saved || savedNow && !undo(target)
            states.value += target to if (stillSaved) {
                SensorBlockState.FAILED_WITH_REQUEST
            } else {
                SensorBlockState.FAILED_TO_BLOCK
            }
        }
    }

    /** The failed command may still have taken effect, so the request only goes once a reset succeeds. */
    private fun undo(target: SensorTarget): Boolean = try {
        backend.setBlocked(target, false)
        store.remove(target.packageName)
        true
    } catch (error: Exception) {
        onFailure("Could not reset sensor access after a failed block. package=${target.packageName}", error)
        false
    }
}
