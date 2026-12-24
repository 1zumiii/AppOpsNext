package dev.izumi.appopsnext.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Process
import androidx.core.content.FileProvider
import dev.izumi.appopsnext.MainActivity
import dev.izumi.appopsnext.appops.UserUids
import dev.izumi.appopsnext.diagnostics.DiagnosticLogRepository
import dev.izumi.appopsnext.privilege.PrivilegeAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads a release APK, checks it, and installs it.
 *
 * Before anything is installed, the APK must match the SHA-256 that GitHub
 * publishes for it, carry this app's package name, and be signed with the
 * certificate of the installed app. Shizuku or root then installs it. When
 * neither is available or the install fails, the system installer opens and
 * asks the user to confirm, as for any other APK. Only the latest download is
 * kept, in the cache.
 */
class UpdateInstaller(
    private val context: Context,
    private val scope: CoroutineScope,
    private val diagnosticLog: DiagnosticLogRepository,
) {
    private val privilegedInstaller = PrivilegedApkInstaller(
        launcher = PrivilegeAccess::processLauncher,
        userId = UserUids.userIdOf(Process.myUid()),
        reopen = "${context.packageName}/${MainActivity::class.java.name}",
    )
    private val _state = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val state: StateFlow<UpdateDownloadState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(version: String, apk: UpdateApk) {
        if (_state.value.isBusy) return
        job = scope.launch {
            _state.value = UpdateDownloadState.Downloading(version, 0L, apk.size)
            _state.value = try {
                val file = withContext(Dispatchers.IO) { fetchAndCheck(version, apk) }
                UpdateDownloadState.Ready(version, file)
            } catch (cancelled: CancellationException) {
                _state.value = UpdateDownloadState.Idle
                throw cancelled
            } catch (problem: UpdateProblemException) {
                UpdateDownloadState.Failed(version, problem.problem)
            } catch (_: Exception) {
                UpdateDownloadState.Failed(version, UpdateProblem.Download)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = UpdateDownloadState.Idle
    }

    /** Forgets a finished or failed download so the next attempt starts fresh. */
    fun reset() {
        if (!_state.value.isBusy) _state.value = UpdateDownloadState.Idle
    }

    /**
     * Installs a finished download. With Shizuku or root this ends the app,
     * which opens again in the new version.
     */
    fun install(ready: UpdateDownloadState.Ready) {
        if (!_state.compareAndSet(ready, UpdateDownloadState.Installing(ready.version))) return
        scope.launch {
            val installed = installPrivileged(ready.file)
            _state.value = if (installed) UpdateDownloadState.Idle else ready
            if (!installed) openSystemInstaller(ready.file)
        }
    }

    private suspend fun installPrivileged(file: File): Boolean {
        if (!PrivilegeAccess.ensureReady(PRIVILEGE_TIMEOUT_MILLIS)) return false
        return when (val result = withContext(Dispatchers.IO) { privilegedInstaller.install(file) }) {
            PrivilegedApkInstaller.Result.Installed -> true
            is PrivilegedApkInstaller.Result.Failed -> {
                diagnosticLog.warning(
                    source = LOG_SOURCE,
                    message = "Privileged install failed, opening the system installer. " +
                        "mode=${PrivilegeAccess.mode.name}, reason=${result.reason}",
                )
                false
            }
        }
    }

    private fun openSystemInstaller(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, APK_MIME_TYPE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { error ->
            diagnosticLog.error(LOG_SOURCE, "Unable to open the system installer.", error)
        }
    }

    private suspend fun fetchAndCheck(version: String, apk: UpdateApk): File {
        if (!UpdateChecker.isReleaseDownload(apk.url)) throw UpdateProblemException(UpdateProblem.Download)
        val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
        val target = File(dir, apk.name)
        val partial = File(dir, apk.name + ".part")
        dir.listFiles()
            ?.filter { it != target && it != partial }
            ?.forEach { it.delete() }
        if (!target.isFile || sha256(target) != apk.sha256) {
            target.delete()
            download(version, apk, partial)
            if (sha256(partial) != apk.sha256) {
                partial.delete()
                throw UpdateProblemException(UpdateProblem.Checksum)
            }
            if (!partial.renameTo(target)) throw UpdateProblemException(UpdateProblem.Download)
        }
        val archive = archiveInfo(target)
        if (archive == null || archive.packageName != context.packageName) {
            target.delete()
            throw UpdateProblemException(UpdateProblem.Package)
        }
        if (!sameSigner(archive)) {
            target.delete()
            throw UpdateProblemException(UpdateProblem.Signature)
        }
        return target
    }

    private suspend fun download(version: String, apk: UpdateApk, partial: File) {
        val limit = if (apk.size > 0) apk.size else MAX_APK_BYTES
        val connection = URL(apk.url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: apk.size
            if (total > limit) throw IOException("APK larger than expected")
            var done = 0L
            var reported = 0L
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        done += count
                        if (done > limit) throw IOException("APK larger than expected")
                        output.write(buffer, 0, count)
                        if (reported == 0L || done - reported >= PROGRESS_STEP_BYTES) {
                            reported = done
                            _state.value = UpdateDownloadState.Downloading(version, done, total)
                        }
                    }
                }
            }
            _state.value = UpdateDownloadState.Downloading(version, done, total)
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(apk: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun sameSigner(archive: PackageInfo): Boolean {
        val installed = signers(
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES),
        )
        val downloaded = signers(archive)
        return installed.isNotEmpty() && downloaded.isNotEmpty() && downloaded.any { it in installed }
    }

    private fun signers(info: PackageInfo): Set<String> {
        val signing = info.signingInfo ?: return emptySet()
        val certificates = if (signing.hasMultipleSigners()) {
            signing.apkContentsSigners
        } else {
            signing.signingCertificateHistory
        }
        return certificates.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    private companion object {
        const val LOG_SOURCE = "UpdateInstaller"
        const val PRIVILEGE_TIMEOUT_MILLIS = 5_000L
        const val UPDATE_DIR = "updates"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val USER_AGENT = "AppOpsNext"
        const val TIMEOUT_MILLIS = 20_000
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_STEP_BYTES = 256 * 1024L
        /** Used when the release names no size. The APK is about 30 MB. */
        const val MAX_APK_BYTES = 200L * 1024 * 1024

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().toHex()
        }

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState

    data class Downloading(
        val version: String,
        val done: Long,
        /** In bytes, or 0 when unknown. */
        val total: Long,
    ) : UpdateDownloadState

    data class Ready(val version: String, val file: File) : UpdateDownloadState

    data class Installing(val version: String) : UpdateDownloadState

    data class Failed(val version: String, val problem: UpdateProblem) : UpdateDownloadState

    /** Whether work is under way that a new download must not interrupt. */
    val isBusy: Boolean get() = this is Downloading || this is Installing
}

enum class UpdateProblem {
    /** The download did not finish. */
    Download,

    /** The file differs from the one GitHub published. */
    Checksum,

    /** The file is not an APK of this app. */
    Package,

    /** The APK is signed with another certificate than the installed app. */
    Signature,
}

private class UpdateProblemException(val problem: UpdateProblem) : Exception(problem.name)
