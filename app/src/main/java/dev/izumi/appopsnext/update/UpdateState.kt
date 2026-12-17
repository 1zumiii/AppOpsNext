package dev.izumi.appopsnext.update

sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data class Available(
        val versionName: String,
        val releaseUrl: String,
        /** The release notes as published, in Markdown. Empty when only the release page could be read. */
        val notes: String = "",
        /** The APK to install in the app. Null when the release has none the app can verify. */
        val apk: UpdateApk? = null,
    ) : UpdateState

    data object Failed : UpdateState
}

/** A release APK, with the SHA-256 that GitHub publishes for it. */
data class UpdateApk(
    val name: String,
    val url: String,
    val sha256: String,
    /** In bytes, or 0 when unknown. */
    val size: Long,
)
