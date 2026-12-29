package dev.izumi.appopsnext.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import dev.izumi.appopsnext.BuildConfig
import dev.izumi.appopsnext.appops.PrivilegedAppOpsGateway
import dev.izumi.appopsnext.appops.WatcherResponseCodec
import dev.izumi.appopsnext.appops.command.AppOpMode
import dev.izumi.appopsnext.appops.model.ShellCommandResult
import dev.izumi.appopsnext.diagnostics.DiagnosticLogRepository
import dev.izumi.appopsnext.diagnostics.DiagnosticLogTier
import dev.izumi.appopsnext.nativebackend.NativeDaemonBootstrapper
import dev.izumi.appopsnext.nativebackend.InvalidDaemonArgumentException
import dev.izumi.appopsnext.nativebackend.NativeDaemonGateway
import dev.izumi.appopsnext.shizuku.model.PrivilegedBackendType
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceInfo
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceFailureReason
import dev.izumi.appopsnext.shizuku.model.PrivilegedServiceState
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import dev.izumi.appopsnext.privilege.PrivilegedServiceKind

class PrivilegedServiceClient(
    context: Context,
    private val diagnosticLog: DiagnosticLogRepository,
) : PrivilegedAppOpsGateway {
    private val mutableState =
        MutableStateFlow<PrivilegedServiceState>(PrivilegedServiceState.Disconnected)
    val state: StateFlow<PrivilegedServiceState> = mutableState.asStateFlow()

    @Volatile
    private var service: IPrivilegedAppOpsService? = null
    @Volatile
    private var nativeGateway: NativeDaemonGateway? = null
    // Connection fields below are touched only on the main thread.
    private var bound = false
    private var connectionTimeoutJob: Job? = null
    private var nativeConnectionJob: Job? = null
    private var connectionGeneration = 0
    private var releaseJob: Job? = null
    /** Set before the process restarts in another mode, after which nothing may connect again. */
    @Volatile
    private var shutDown = false
    private val connectionScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val reconnectMutex = Mutex()
    private val reconnectBudget = ReconnectBudget(nowMillis = SystemClock::elapsedRealtime)

    private val mutableLossCount = AtomicInteger()

    /** Connections lost while in use, so a caller can tell a lost connection from a refused change. */
    val lossCount: Int get() = mutableLossCount.get()

    private val nativeDaemonBootstrapper =
        NativeDaemonBootstrapper(context)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
            // Shizuku and libsu post callbacks to the main thread. A bind given up on
            // timeout or disconnect is ignored, and a new connect() binds again.
            if (!bound) return
            connectionTimeoutJob?.cancel()
            diagnosticLog.info(
                source = LOG_SOURCE,
                message =
                    "onServiceConnected received; " +
                        "binderPresent=${binder != null}",
            )
            if (binder == null || !binder.pingBinder()) {
                service = null
                diagnosticLog.error(
                    source = LOG_SOURCE,
                    message = "UserService returned an empty or dead binder.",
                )
                mutableState.value = PrivilegedServiceState.Failure(
                    PrivilegedServiceFailureReason.EMPTY_BINDER,
                )
                return
            }

            runCatching {
                IPrivilegedAppOpsService.Stub.asInterface(binder).also { connectedService ->
                    val serviceInfo = PrivilegedServiceInfo(
                        uid = connectedService.uid,
                        pid = connectedService.pid,
                        apiLevel = connectedService.apiLevel,
                        backendType = PrivilegedBackendType.USER_SERVICE,
                    )
                    service = connectedService
                    mutableState.value = PrivilegedServiceState.Connected(
                        serviceInfo,
                    )
                    diagnosticLog.info(
                        source = LOG_SOURCE,
                        message =
                            "UserService connected. uid=${serviceInfo.uid}, " +
                                "pid=${serviceInfo.pid}, " +
                                "api=${serviceInfo.apiLevel}",
                        tier = DiagnosticLogTier.IMPORTANT,
                    )
                }
            }.onFailure { error ->
                Log.e(TAG, "Unable to initialize UserService", error)
                diagnosticLog.error(
                    source = LOG_SOURCE,
                    message = "Unable to initialize UserService.",
                    error = error,
                )
                service = null
                mutableState.value = PrivilegedServiceState.Failure(
                    PrivilegedServiceFailureReason.INITIALIZATION_FAILED,
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            if (!bound) return
            connectionTimeoutJob?.cancel()
            service = null
            bound = false
            mutableState.value = PrivilegedServiceState.Disconnected
            diagnosticLog.warning(
                source = LOG_SOURCE,
                message = "UserService disconnected.",
            )
            mutableLossCount.incrementAndGet()
            connectionScope.launch { reconnect() }
        }
    }

    /** Connects from the background when Shizuku or root is up and allows it, as guard checks and new-app rules need. */
    suspend fun ensureConnected(timeoutMillis: Long = BACKGROUND_CONNECT_TIMEOUT_MILLIS): Boolean {
        if (mutableState.value is PrivilegedServiceState.Connected) return true
        if (!PrivilegeAccess.ensureReady(timeoutMillis)) return false
        withContext(Dispatchers.Main.immediate) { connect() }
        val state = withTimeoutOrNull(timeoutMillis) {
            mutableState.first { it !is PrivilegedServiceState.Connecting }
        }
        return state is PrivilegedServiceState.Connected
    }

    /**
     * Brings a lost connection back while Shizuku or root is still there. It
     * never asks for access, and [reconnectBudget] limits it. Callers that
     * arrive together share one attempt.
     */
    private suspend fun reconnect(): Boolean = reconnectMutex.withLock {
        when (mutableState.value) {
            is PrivilegedServiceState.Connected -> true
            is PrivilegedServiceState.Connecting -> ensureConnected()
            else -> {
                if (shutDown || !withContext(Dispatchers.IO) { PrivilegeAccess.isReady() }) return@withLock false
                if (!reconnectBudget.take()) return@withLock false
                diagnosticLog.info(source = NATIVE_LOG_SOURCE, message = "Reconnecting the privileged backend.")
                ensureConnected()
            }
        }
    }

    /** Coming back to the app is a request for a working connection, so a lost one is tried again. */
    fun onAppForeground() {
        val lost = when (mutableState.value) {
            is PrivilegedServiceState.Failure -> true
            // Before the first connection the screens start one themselves.
            is PrivilegedServiceState.Disconnected -> lossCount > 0
            else -> false
        }
        if (!lost) return
        reconnectBudget.reset()
        connectionScope.launch { reconnect() }
    }

    /**
     * The screens are gone. The connection stays while [inUse] and is dropped
     * after a pause otherwise, between writes, so a change that was cut short
     * can still be put back. A screen that opens meanwhile keeps it too.
     */
    fun releaseWhenIdle(inUse: suspend () -> Boolean, betweenWrites: suspend (suspend () -> Unit) -> Unit) {
        releaseJob?.cancel()
        releaseJob = connectionScope.launch {
            delay(RELEASE_DELAY_MILLIS)
            val keep = try {
                inUse()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                diagnosticLog.warning(source = NATIVE_LOG_SOURCE, message = "Backend kept: ${error.message}")
                true
            }
            if (keep) return@launch
            betweenWrites { withContext(Dispatchers.Main.immediate) { disconnect() } }
        }
    }

    fun shutDown() {
        shutDown = true
        disconnect()
    }

    fun connect() {
        releaseJob?.cancel()
        releaseJob = null
        if (shutDown) return
        // A bind that delivered a dead service would hold back every later attempt.
        if (bound && mutableState.value is PrivilegedServiceState.Failure) {
            unbindUserService()
            bound = false
        }
        if (
            bound ||
            nativeGateway != null ||
            nativeConnectionJob?.isActive == true ||
            mutableState.value is PrivilegedServiceState.Connecting
        ) {
            diagnosticLog.info(
                source = LOG_SOURCE,
                message =
                    "Connection request skipped. bound=$bound, " +
                        "state=${mutableState.value::class.java.simpleName}",
            )
            return
        }

        mutableState.value = PrivilegedServiceState.Connecting(
            PrivilegedBackendType.NATIVE_DAEMON,
        )
        val generation = ++connectionGeneration
        // Written with the connection when one follows, and on its own otherwise.
        val startingMessage =
            "Starting native daemon backend. api=${Build.VERSION.SDK_INT}, " +
                "clientVersion=${BuildConfig.VERSION_CODE}"
        nativeConnectionJob = connectionScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    NativeDaemonGateway(
                        nativeDaemonBootstrapper.launch(),
                    )
                }
            }
            if (generation != connectionGeneration) {
                result.getOrNull()?.close()
                diagnosticLog.info(
                    source = NATIVE_LOG_SOURCE,
                    message = "$startingMessage, superseded=true",
                    tier = DiagnosticLogTier.IMPORTANT,
                )
                return@launch
            }
            result.onSuccess { gateway ->
                nativeGateway = gateway
                val daemonInfo = gateway.info
                val serviceInfo = PrivilegedServiceInfo(
                    uid = daemonInfo.uid,
                    pid = daemonInfo.pid,
                    apiLevel = Build.VERSION.SDK_INT,
                    backendType = PrivilegedBackendType.NATIVE_DAEMON,
                )
                mutableState.value = PrivilegedServiceState.Connected(
                    serviceInfo,
                )
                Log.i(
                    NATIVE_LOG_SOURCE,
                    "Native daemon connected. " +
                        "protocol=${daemonInfo.protocolVersion}, " +
                        "uid=${daemonInfo.uid}, pid=${daemonInfo.pid}",
                )
                diagnosticLog.info(
                    source = NATIVE_LOG_SOURCE,
                    message =
                        "Native daemon connected. " +
                            "protocol=${daemonInfo.protocolVersion}, " +
                            "uid=${daemonInfo.uid}, pid=${daemonInfo.pid}, " +
                            "api=${Build.VERSION.SDK_INT}, clientVersion=${BuildConfig.VERSION_CODE}",
                    tier = DiagnosticLogTier.IMPORTANT,
                )
            }.onFailure { error ->
                Log.w(TAG, "Native daemon backend unavailable", error)
                diagnosticLog.info(
                    source = NATIVE_LOG_SOURCE,
                    message = startingMessage,
                    tier = DiagnosticLogTier.IMPORTANT,
                )
                diagnosticLog.warning(
                    source = NATIVE_LOG_SOURCE,
                    message =
                        "Native daemon startup failed; falling back to " +
                            "UserService. ${error::class.java.simpleName}: " +
                            error.message.orEmpty(),
                )
                bindUserService()
            }
        }
    }

    private fun bindUserService() {
        mutableState.value = PrivilegedServiceState.Connecting(
            PrivilegedBackendType.USER_SERVICE,
        )
        diagnosticLog.info(
            source = LOG_SOURCE,
            message =
                "Binding UserService fallback. api=${Build.VERSION.SDK_INT}, " +
                    "clientVersion=${BuildConfig.VERSION_CODE}",
            tier = DiagnosticLogTier.IMPORTANT,
        )
        runCatching {
            PrivilegeAccess.bindService(PrivilegedServiceKind.APP_OPS, connection)
            bound = true
            diagnosticLog.info(
                source = LOG_SOURCE,
                message =
                    "bindUserService returned; waiting for connection callback.",
            )
            startConnectionTimeout()
        }.onFailure { error ->
            Log.e(TAG, "Unable to bind UserService", error)
            diagnosticLog.error(
                source = LOG_SOURCE,
                message = "bindUserService threw an exception.",
                error = error,
            )
            bound = false
            mutableState.value = PrivilegedServiceState.Failure(
                PrivilegedServiceFailureReason.BIND_FAILED,
            )
        }
    }

    fun retry() {
        diagnosticLog.info(
            source = NATIVE_LOG_SOURCE,
            message = "Manual privileged backend retry requested.",
            tier = DiagnosticLogTier.IMPORTANT,
        )
        reconnectBudget.reset()
        disconnect()
        connect()
    }

    fun disconnect() {
        connectionGeneration++
        nativeConnectionJob?.cancel()
        nativeConnectionJob = null
        connectionTimeoutJob?.cancel()
        nativeGateway?.close()
        nativeGateway = null
        if (bound) unbindUserService()

        if (
            bound ||
            service != null ||
            mutableState.value !is PrivilegedServiceState.Disconnected
        ) {
            diagnosticLog.info(
                source = NATIVE_LOG_SOURCE,
                message = "Privileged backend connection state cleared.",
                tier = DiagnosticLogTier.IMPORTANT,
            )
        }
        service = null
        bound = false
        mutableState.value = PrivilegedServiceState.Disconnected
    }

    private fun startConnectionTimeout() {
        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = connectionScope.launch {
            delay(CONNECTION_TIMEOUT_MILLIS)
            if (
                (mutableState.value as? PrivilegedServiceState.Connecting)
                    ?.backendType == PrivilegedBackendType.USER_SERVICE
            ) {
                diagnosticLog.error(
                    source = LOG_SOURCE,
                    message =
                        "UserService connection callback timed out after " +
                            "${CONNECTION_TIMEOUT_MILLIS / 1_000}s.",
                )
                // Without this, connect() would skip every later attempt as already bound.
                unbindUserService()
                bound = false
                mutableState.value = PrivilegedServiceState.Failure(
                    PrivilegedServiceFailureReason.BIND_TIMED_OUT,
                )
            }
        }
    }

    private fun unbindUserService() {
        runCatching {
            PrivilegeAccess.unbindService(PrivilegedServiceKind.APP_OPS, connection, remove = false)
        }.onFailure { error ->
            Log.w(TAG, "Unable to unbind UserService", error)
            diagnosticLog.warning(
                source = LOG_SOURCE,
                message =
                    "Unable to unbind UserService: " +
                        "${error::class.java.simpleName}: " +
                        error.message.orEmpty(),
            )
        }
    }

    override suspend fun getPackageOps(packageName: String): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackageOps(packageName) }
                ?: service?.getPackageOps(packageName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getPackageOp(
        packageName: String,
        operationName: String,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackageOp(packageName, operationName) }
                ?: service?.getPackageOp(packageName, operationName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getUidOps(uid: Int): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getUidOps(uid) }
                ?: service?.getUidOps(uid)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getUidStates(packageName: String): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getUidStates(packageName) }
                ?: service?.getUidStates(packageName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getOpStates(operationName: String): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getOpStates(operationName) }
                ?: service?.getOpStates(operationName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getWatchers(): ShellCommandResult =
        withContext(Dispatchers.IO) {
            val result = executeNative { it.getWatchers() }
                ?: service?.getWatchers()
                ?: throw IllegalStateException("Privileged service is unavailable")
            result.copy(stdout = WatcherResponseCodec.decode(result.stdout))
        }

    override suspend fun getHistory(
        operationName: String,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getHistory(operationName) }
                ?: service?.getHistory(operationName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getPackagePermissions(
        packageName: String,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackagePermissions(packageName) }
                ?: service?.getPackagePermissions(packageName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun setRevokedCompat(
        userId: Int,
        packageName: String,
        permissionName: String,
        revoked: Boolean,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative {
                it.setRevokedCompat(userId, packageName, permissionName, revoked)
            }
                ?: service?.setRevokedCompat(
                    userId,
                    packageName,
                    permissionName,
                    revoked,
                )
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun setPackageOpMode(
        packageName: String,
        operationName: String,
        mode: AppOpMode,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.setPackageOpMode(packageName, operationName, mode) } ?: service?.setPackageOpMode(
                    packageName,
                    operationName,
                    mode.shellValue,
                )
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun setUidOpMode(
        packageName: String,
        operationName: String,
        mode: AppOpMode,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.setUidOpMode(packageName, operationName, mode) } ?: service?.setUidOpMode(
                    packageName,
                    operationName,
                    mode.shellValue,
                )
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun listUsers(): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.listUsers() }
                ?: service?.listUsers()
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getPackageTimes(): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackageTimes() }
                ?: service?.getPackageTimes()
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getProcesses(packageName: String): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getProcesses(packageName) }
                ?: service?.getProcesses(packageName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun listPackagesForUser(
        userId: Int,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.listPackagesForUser(userId) }
                ?: service?.listPackagesForUser(userId)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getPackageOpsForUser(
        userId: Int,
        packageName: String,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackageOpsForUser(userId, packageName) }
                ?: service?.getPackageOpsForUser(userId, packageName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun getPackageOpForUser(
        userId: Int,
        packageName: String,
        operationName: String,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.getPackageOpForUser(userId, packageName, operationName) }
                ?: service?.getPackageOpForUser(userId, packageName, operationName)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun setPackageOpModeForUser(
        userId: Int,
        packageName: String,
        operationName: String,
        mode: AppOpMode,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.setPackageOpModeForUser(userId, packageName, operationName, mode) }
                ?: service?.setPackageOpModeForUser(userId, packageName, operationName, mode.shellValue)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    override suspend fun setUidOpModeForUser(
        userId: Int,
        packageName: String,
        operationName: String,
        mode: AppOpMode,
    ): ShellCommandResult =
        withContext(Dispatchers.IO) {
            executeNative { it.setUidOpModeForUser(userId, packageName, operationName, mode) }
                ?: service?.setUidOpModeForUser(userId, packageName, operationName, mode.shellValue)
                ?: throw IllegalStateException("Privileged service is unavailable")
        }

    private suspend fun executeNative(
        action: suspend (NativeDaemonGateway) -> ShellCommandResult,
    ): ShellCommandResult? {
        if (nativeGateway == null && service == null) reconnect()
        val gateway = nativeGateway ?: return null
        try {
            return action(gateway)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (invalid: InvalidDaemonArgumentException) {
            // Rejected before anything was sent, so the connection is fine.
            throw invalid
        } catch (error: Exception) {
            gateway.close()
            // Done before the caller hears of the failure, so its next command
            // finds no connection and brings it back instead of using a closed one.
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                // An old command must never disconnect a newly established backend.
                if (nativeGateway === gateway) {
                    nativeGateway = null
                    mutableLossCount.incrementAndGet()
                    mutableState.value = PrivilegedServiceState.Failure(
                        PrivilegedServiceFailureReason.INITIALIZATION_FAILED,
                    )
                    diagnosticLog.warning(
                        source = NATIVE_LOG_SOURCE,
                        message = "Native command connection lost: ${error.message}",
                    )
                    // The screens follow the state, so it recovers without another command.
                    connectionScope.launch { reconnect() }
                }
            }
            throw error
        }
    }

    private companion object {
        const val TAG = "PrivilegedService"
        const val LOG_SOURCE = "UserService"
        const val NATIVE_LOG_SOURCE = "NativeBackend"
        const val CONNECTION_TIMEOUT_MILLIS = 12_000L
        const val BACKGROUND_CONNECT_TIMEOUT_MILLIS = 20_000L
        const val RELEASE_DELAY_MILLIS = 15_000L
    }
}
