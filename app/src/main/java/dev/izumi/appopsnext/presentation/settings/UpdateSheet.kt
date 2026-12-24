package dev.izumi.appopsnext.presentation.settings

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.izumi.appopsnext.AppOpsNextApplication
import dev.izumi.appopsnext.BuildConfig
import dev.izumi.appopsnext.R
import dev.izumi.appopsnext.presentation.components.AppBottomSheet
import dev.izumi.appopsnext.update.ReleaseNotes
import dev.izumi.appopsnext.update.UpdateDownloadState
import dev.izumi.appopsnext.update.UpdateProblem
import dev.izumi.appopsnext.update.UpdateState

/**
 * Shows an available version with its release notes, and downloads and
 * installs it on request. Shizuku or root installs it at once. Otherwise the
 * system installer asks the user to confirm, and when this app may not install
 * apps yet, it offers the setting that allows it. The sheet stays open while
 * the APK downloads and installs, and the download can be cancelled there.
 */
@Composable
fun UpdateSheet(
    update: UpdateState.Available,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val installer = (context.applicationContext as AppOpsNextApplication).updateInstaller
    val download by installer.state.collectAsStateWithLifecycle()
    val state = download.takeIf { it.version() == update.versionName } ?: UpdateDownloadState.Idle
    var installWhenReady by remember { mutableStateOf(false) }
    val apk = update.apk

    fun openRelease() {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl))) }
    }

    fun downloadAndInstall() {
        if (apk == null) return
        installWhenReady = true
        if (state is UpdateDownloadState.Ready) {
            installer.install(state)
            installWhenReady = false
        } else {
            installer.start(update.versionName, apk)
        }
    }

    LaunchedEffect(state, installWhenReady) {
        if (installWhenReady && state is UpdateDownloadState.Ready) {
            installWhenReady = false
            installer.install(state)
        }
    }

    val downloading = state is UpdateDownloadState.Downloading
    val installing = state is UpdateDownloadState.Installing
    val chinese = LocalConfiguration.current.locales[0].language == "zh"
    val notes = remember(update.notes, chinese) { ReleaseNotes.forLanguage(update.notes, chinese) }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        dismissible = !state.isBusy,
        title = { Text(stringResource(R.string.update_available, update.versionName)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (apk != null && apk.size > 0) {
                        stringResource(
                            R.string.update_sheet_summary,
                            BuildConfig.VERSION_NAME,
                            Formatter.formatShortFileSize(context, apk.size),
                        )
                    } else {
                        stringResource(R.string.update_sheet_current, BuildConfig.VERSION_NAME)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    apk == null -> Text(stringResource(R.string.update_sheet_no_apk))
                    state is UpdateDownloadState.Downloading -> DownloadProgress(state)
                    installing -> InstallProgress()
                    state is UpdateDownloadState.Failed -> Text(
                        text = stringResource(problemMessage(state.problem)),
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Unit
                }
                if (notes.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
        },
        leadingButton = if (apk != null && !state.isBusy) {
            { TextButton(onClick = ::openRelease) { Text(stringResource(R.string.update_sheet_open_page)) } }
        } else {
            null
        },
        dismissButton = {
            if (downloading) {
                TextButton(onClick = installer::cancel) { Text(stringResource(R.string.action_cancel)) }
            } else if (!installing) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_sheet_later)) }
            }
        },
        confirmButton = {
            when {
                apk == null -> Button(onClick = ::openRelease) {
                    Text(stringResource(R.string.update_sheet_open_page))
                }
                state.isBusy -> Unit
                state is UpdateDownloadState.Ready -> Button(onClick = ::downloadAndInstall) {
                    Text(stringResource(R.string.update_sheet_install))
                }
                state is UpdateDownloadState.Failed -> Button(onClick = ::downloadAndInstall) {
                    Text(stringResource(R.string.update_sheet_retry))
                }
                else -> Button(onClick = ::downloadAndInstall) {
                    Text(stringResource(R.string.update_sheet_download))
                }
            }
        },
    )
}

@Composable
private fun DownloadProgress(state: UpdateDownloadState.Downloading) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Until the first bytes arrive GitHub is still redirecting to its file host,
        // which takes a few seconds on a slow network: a moving bar reads as busy, 0 % as stuck.
        if (state.total > 0 && state.done > 0) {
            val fraction = (state.done.toFloat() / state.total).coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.update_sheet_downloading_percent, (fraction * 100).toInt()))
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.update_sheet_downloading))
        }
    }
}

@Composable
private fun InstallProgress() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.update_sheet_installing))
    }
}

private fun UpdateDownloadState.version(): String? = when (this) {
    UpdateDownloadState.Idle -> null
    is UpdateDownloadState.Downloading -> version
    is UpdateDownloadState.Ready -> version
    is UpdateDownloadState.Installing -> version
    is UpdateDownloadState.Failed -> version
}

private fun problemMessage(problem: UpdateProblem): Int = when (problem) {
    UpdateProblem.Download -> R.string.update_problem_download
    UpdateProblem.Checksum -> R.string.update_problem_checksum
    UpdateProblem.Package -> R.string.update_problem_package
    UpdateProblem.Signature -> R.string.update_problem_signature
}
