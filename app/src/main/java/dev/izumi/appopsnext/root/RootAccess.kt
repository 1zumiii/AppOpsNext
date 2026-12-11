package dev.izumi.appopsnext.root

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import dev.izumi.appopsnext.shizuku.model.ShizukuFailureReason
import dev.izumi.appopsnext.shizuku.model.ShizukuState
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Root access for root mode: asks the root manager for `su`, then binds
 * [RootBridgeService] in libsu's root process. Ready means the bridge is
 * connected, which is what binder reads need. Commands only need `su`.
 *
 * The state reuses [ShizukuState] so the screens and the connection logic
 * read one type whichever mode runs.
 */
object RootAccess {
    private const val TAG = "RootAccess"
    private const val SHELL_TIMEOUT_SECONDS = 30L
    private const val MAX_AUTO_RETRIES = 3
    private const val AUTO_RETRY_DELAY_MILLIS = 2_000L
    private const val BIND_TIMEOUT_MILLIS = 20_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private val mutableState = MutableStateFlow<ShizukuState>(ShizukuState.Checking)
    val state: StateFlow<ShizukuState> = mutableState.asStateFlow()

    private lateinit var appContext: Context

    @Volatile
    private var bridge: IRootBridge? = null

    // Touched on the main thread only.
    private var started = false
    private val binds = RootBindAttempts()
    private var autoRetries = 0

    private val readyListeners = CopyOnWriteArraySet<() -> Unit>()
    private val lostListeners = CopyOnWriteArraySet<() -> Unit>()

    private val deathRecipient = IBinder.DeathRecipient { mainHandler.post { onBridgeLost("died") } }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            binds.finished()
            val connected = runCatching {
                IRootBridge.Stub.asInterface(binder).also {
                    binder.linkToDeath(deathRecipient, 0)
                }
            }.getOrElse { error ->
                Log.w(TAG, "Root bridge did not initialize", error)
                mutableState.value = ShizukuState.Failure(ShizukuFailureReason.STATE_READ_FAILED)
                return
            }
            bridge = connected
            val uid = runCatching { connected.uid }.getOrDefault(0)
            mutableState.value = ShizukuState.Ready(serverVersion = 0, serverUid = uid)
            readyListeners.forEach { it() }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (bridge == null) onBindFailed("disconnected before connecting") else onBridgeLost("disconnected")
        }
    }

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setContext(appContext)
                .setTimeout(SHELL_TIMEOUT_SECONDS),
        )
    }

    /** Asks for root once per process. Later attempts come from [request]. */
    fun start() {
        mainHandler.post {
            if (started) return@post
            started = true
            requestShell()
        }
    }

    /**
     * Asks the root manager again. A denied shell is dropped first, since
     * libsu would otherwise keep handing out the same non-root shell.
     */
    fun request() {
        mainHandler.post {
            autoRetries = 0
            requestShell()
        }
    }

    private fun requestShell() {
        mainHandler.post {
            if (bridge != null || binds.pending) return@post
            mutableState.value = ShizukuState.AwaitingGrant
            executor.execute {
                Shell.getCachedShell()?.takeIf { !it.isRoot }?.let { runCatching { it.close() } }
                val granted = runCatching { Shell.getShell().isRoot }.getOrDefault(false)
                mainHandler.post {
                    if (granted) bindBridge() else mutableState.value = ShizukuState.PermissionDenied
                }
            }
        }
    }

    private fun bindBridge() {
        if (bridge != null || binds.pending) return
        val attempt = binds.begin()
        runCatching {
            RootService.bind(Intent(appContext, RootBridgeService::class.java), connection)
        }.onFailure { error ->
            binds.finished()
            Log.w(TAG, "Unable to bind the root bridge", error)
            mutableState.value = ShizukuState.Failure(ShizukuFailureReason.STATE_READ_FAILED)
            return
        }
        // A bind that never connects would otherwise hold every later request back.
        // A connection that still arrives later is taken as usual.
        mainHandler.postDelayed({
            if (binds.expire(attempt) && bridge == null) {
                Log.w(TAG, "Root bridge did not connect in time")
                mutableState.value = ShizukuState.Failure(ShizukuFailureReason.STATE_READ_FAILED)
            }
        }, BIND_TIMEOUT_MILLIS)
    }

    /** The root process ended before the bridge connected. Leaves the way open for a new request. */
    private fun onBindFailed(reason: String) {
        if (!binds.pending) return
        binds.finished()
        Log.w(TAG, "Root bridge bind failed: $reason")
        mutableState.value = ShizukuState.Failure(ShizukuFailureReason.STATE_READ_FAILED)
    }

    private fun onBridgeLost(reason: String) {
        val lost = bridge ?: return
        Log.w(TAG, "Root bridge lost: $reason")
        runCatching { lost.asBinder().unlinkToDeath(deathRecipient, 0) }
        bridge = null
        binds.finished()
        lostListeners.forEach { it() }
        // The root process ended while root is still granted, so start it
        // again, a few times only, in case it keeps ending.
        if (autoRetries < MAX_AUTO_RETRIES) {
            autoRetries++
            mutableState.value = ShizukuState.Checking
            mainHandler.postDelayed({ requestShell() }, AUTO_RETRY_DELAY_MILLIS * autoRetries)
        } else {
            mutableState.value = ShizukuState.Failure(ShizukuFailureReason.STATE_READ_FAILED)
        }
    }

    fun isReady(): Boolean = bridge?.asBinder()?.pingBinder() == true

    /** Waits for the bridge, asking for root first if this process has not. */
    suspend fun ensureReady(timeoutMillis: Long): Boolean {
        if (isReady()) return true
        start()
        if (mutableState.value.let { it is ShizukuState.PermissionDenied || it is ShizukuState.Failure }) request()
        val state = withTimeoutOrNull(timeoutMillis) {
            mutableState.first { it is ShizukuState.Ready || it is ShizukuState.PermissionDenied || it is ShizukuState.Failure }
        }
        return state is ShizukuState.Ready
    }

    fun uid(): Int = (mutableState.value as? ShizukuState.Ready)?.serverUid ?: 0

    fun systemService(name: String): IBinder =
        (bridge ?: throw IllegalStateException("Root bridge is not connected")).systemService(name)

    fun addReadyListener(listener: () -> Unit, sticky: Boolean) {
        readyListeners += listener
        if (sticky && bridge != null) mainHandler.post(listener)
    }

    fun removeReadyListener(listener: () -> Unit) {
        readyListeners -= listener
    }

    fun addLostListener(listener: () -> Unit) {
        lostListeners += listener
    }

    fun removeLostListener(listener: () -> Unit) {
        lostListeners -= listener
    }
}
