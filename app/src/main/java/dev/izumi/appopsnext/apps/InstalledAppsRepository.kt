package dev.izumi.appopsnext.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import dev.izumi.appopsnext.apps.model.InstalledApp
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext

class InstalledAppsRepository(
    context: Context,
) {
    private val packageManager = context.packageManager
    private val userManager by lazy { context.getSystemService(UserManager::class.java) }

    private val requestedPermissionsCache by lazy {
        val cache = RequestedPermissionsCache(SystemClock::elapsedRealtime)
        context.getSystemService(LauncherApps::class.java).registerCallback(
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) {
                    cache.invalidate(setOf(packageName))
                }

                override fun onPackageChanged(packageName: String, user: UserHandle) {
                    cache.invalidate(setOf(packageName))
                }

                override fun onPackageRemoved(packageName: String, user: UserHandle) {
                    cache.invalidate(setOf(packageName))
                }

                override fun onPackagesAvailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) {
                    cache.invalidate(packageNames.toSet())
                }

                override fun onPackagesUnavailable(packageNames: Array<String>, user: UserHandle, replacing: Boolean) {
                    cache.invalidate(packageNames.toSet())
                }
            },
            Handler(Looper.getMainLooper()),
        )
        cache
    }
    private val cacheMutex = Mutex()
    private var cached: List<InstalledApp>? = null
    private var cachedLocale: Locale? = null
    private var cachedAtNanos = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeRequestedPermissions(
        app: InstalledApp,
        currentUserId: Int,
        loadOtherUser: suspend (InstalledApp) -> Set<String>?,
    ): Flow<RequestedPermissions> = flow<RequestedPermissions> {
        val key = RequestedPermissionsKey(
            userId = app.userId ?: currentUserId,
            packageName = app.packageName,
            uid = app.uid,
            firstInstallTimeMillis = app.firstInstallTimeMillis,
            lastUpdateTimeMillis = app.lastUpdateTimeMillis,
        )
        val cache = try {
            requestedPermissionsCache
        } catch (_: RuntimeException) {
            emit(RequestedPermissions.Unavailable)
            return@flow
        }
        val crossUser = key.userId != currentUserId
        emitAll(cache.revision.transformLatest { revision ->
            val cachedPermissions = cache.get(key)
            if (cachedPermissions != null) {
                emit(cachedPermissions)
                return@transformLatest
            }
            emit(RequestedPermissions.Loading)
            val permissions = when {
                !crossUser -> readRequestedPermissions(app)
                canReadOtherUser(app.uid) -> loadOtherUser(app)?.let { RequestedPermissions.Available(it) }
                else -> null
            }
            if (permissions == null) {
                emit(RequestedPermissions.Unavailable)
            } else if (cache.put(key, permissions, revision, crossUser)) {
                emit(permissions)
            }
        })
    }.flowOn(Dispatchers.IO)

    private fun canReadOtherUser(uid: Int): Boolean = try {
        !userManager.isQuietModeEnabled(UserHandle.getUserHandleForUid(uid))
    } catch (_: RuntimeException) {
        false
    }

    @Suppress("DEPRECATION") // PackageInfo.sharedUserId also identifies single-package shared UIDs.
    private fun readRequestedPermissions(app: InstalledApp): RequestedPermissions.Available? =
        try {
            val info = packageManager.getPackageInfo(
                app.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
            if (info.applicationInfo?.uid == app.uid &&
                (app.firstInstallTimeMillis == null || info.firstInstallTime == app.firstInstallTimeMillis)
            ) {
                val exclusiveUid = info.sharedUserId == null && runCatching {
                    packageManager.getPackagesForUid(app.uid)?.singleOrNull() == app.packageName
                }.getOrDefault(false)
                RequestedPermissions.Available(info.requestedPermissions.orEmpty().toSet(), exclusiveUid)
            } else {
                null
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: RuntimeException) {
            null
        }

    suspend fun loadInstalledApp(packageName: String): InstalledApp? = withContext(Dispatchers.IO) {
        try {
            toInstalledApp(packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    /**
     * The install times of those of [packageNames] that are installed, also
     * while hidden. Freezers can hide an app instead of disabling it. It keeps
     * its settings then, but the usual queries leave it out as if it were gone.
     */
    suspend fun installTimes(packageNames: Collection<String>): Map<String, Long> = withContext(Dispatchers.IO) {
        packageNames.mapNotNull { name ->
            try {
                packageManager.getPackageInfo(name, HiddenPackages.QUERY)
                    .takeIf(HiddenPackages::isInstalled)
                    ?.let { name to it.firstInstallTime }
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }.toMap()
    }

    suspend fun isHidden(packageName: String): Boolean =
        loadInstalledApp(packageName) == null && installTimes(listOf(packageName)).isNotEmpty()

    suspend fun loadInstalledApps(forceRefresh: Boolean = false): List<InstalledApp> =
        withContext(Dispatchers.IO) {
            cacheMutex.withLock {
                val locale = Locale.getDefault()
                val now = System.nanoTime()
                val previous = cached
                if (!forceRefresh && previous != null && cachedLocale == locale &&
                    now - cachedAtNanos < 60_000_000_000L) return@withLock previous
                val labelCollator = Collator.getInstance(Locale.getDefault())
                val loaded = packageManager
                    .getInstalledPackages(
                        PackageManager.PackageInfoFlags.of(0),
                    )
                    .mapNotNull(::toInstalledApp)
                    .sortedWith { left, right ->
                        labelCollator.compare(left.label, right.label)
                    }
                cached = loaded
                cachedLocale = locale
                cachedAtNanos = System.nanoTime()
                loaded
            }
        }

    private fun toInstalledApp(packageInfo: PackageInfo): InstalledApp? {
        val applicationInfo = packageInfo.applicationInfo ?: return null
        val label = runCatching {
            applicationInfo.loadLabel(packageManager).toString()
        }.getOrDefault(applicationInfo.packageName)

        return InstalledApp(
            label = label.ifBlank { applicationInfo.packageName },
            packageName = applicationInfo.packageName,
            uid = applicationInfo.uid,
            isSystemApp = applicationInfo.flags.hasAnyFlag(
                ApplicationInfo.FLAG_SYSTEM or
                    ApplicationInfo.FLAG_UPDATED_SYSTEM_APP,
            ),
            firstInstallTimeMillis = packageInfo.firstInstallTime,
            lastUpdateTimeMillis = packageInfo.lastUpdateTime,
        )
    }

    private fun Int.hasAnyFlag(flags: Int): Boolean = this and flags != 0
}
