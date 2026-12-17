package dev.izumi.appopsnext.update

import dev.izumi.appopsnext.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Asks GitHub for the latest release and reports whether it is newer.
 *
 * Checking for updates and downloading one are the only network requests the
 * app makes. They send no identifying information beyond what any HTTPS
 * request carries and read public GitHub pages only. The check itself never
 * downloads the APK: [UpdateInstaller] does that when the user asks for it.
 *
 * The API allows 60 requests an hour for each address, which a carrier or VPN
 * address shared by many people uses up quickly. When it is used up, the
 * redirect of the public "latest release" page names the same release.
 *
 * A beta build is offered the next beta as well as the next release, so it
 * reads the recent releases instead of the latest one, which skips prereleases.
 * The redirect fallback names releases only. It finds the APK by its name
 * and the SHA-256 in the `.sha256` file published beside it.
 */
class UpdateChecker(
    private val currentVersion: String = BuildConfig.VERSION_NAME,
    private val includePrereleases: Boolean = AppVersion.isPrerelease(currentVersion),
) {
    suspend fun check(): UpdateState = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = fetch(if (includePrereleases) RECENT_RELEASES_ENDPOINT else LATEST_RELEASE_ENDPOINT)
            when {
                body != null && includePrereleases -> fromRecent(JSONArray(body))
                body != null -> fromApi(JSONObject(body))
                code == HTTP_FORBIDDEN || code == HTTP_TOO_MANY_REQUESTS -> fromLatestPage()
                else -> UpdateState.Failed
            }
        }.getOrDefault(UpdateState.Failed)
    }

    private fun fromApi(json: JSONObject): UpdateState {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) {
            return UpdateState.UpToDate
        }
        val release = parseRelease(json) ?: return UpdateState.Failed
        return fromRelease(release)
    }

    private fun fromRecent(json: JSONArray): UpdateState {
        val releases = (0 until json.length()).mapNotNull { index ->
            json.optJSONObject(index)?.let(::parseRelease)
        }
        val newest = newestRelease(releases) ?: return UpdateState.UpToDate
        return fromRelease(newest)
    }

    /** The page skips drafts and prereleases itself, as the API endpoint does. */
    private fun fromLatestPage(): UpdateState {
        val location = latestPageRedirect() ?: return UpdateState.Failed
        val tag = tagOfReleaseUrl(location) ?: return UpdateState.Failed
        if (!AppVersion.isNewer(tag, currentVersion)) return UpdateState.UpToDate
        return fromRelease(
            PublishedRelease(tag = tag, url = location, draft = false, apk = apkByName(tag)),
        )
    }

    private fun fromRelease(release: PublishedRelease): UpdateState =
        if (AppVersion.isNewer(release.tag, currentVersion)) {
            UpdateState.Available(
                versionName = release.tag.removePrefix("v"),
                releaseUrl = release.url ?: RELEASES_PAGE,
                notes = release.notes,
                apk = release.apk,
            )
        } else {
            UpdateState.UpToDate
        }

    /** The APK named after the tag, when its `.sha256` file can be read. */
    private fun apkByName(tag: String): UpdateApk? {
        val apk = apkOfTag(tag) ?: return null
        val sha256 = fetchText(apk.url + ".sha256")?.let(::sha256OfChecksumFile) ?: return null
        return apk.copy(sha256 = sha256, size = contentLength(apk.url))
    }

    private fun fetchText(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            connection.inputStream.use { it.readBoundedResponse(MAX_CHECKSUM_BYTES) }
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** The size the download reports, or 0. Only shown to the user: the SHA-256 decides. */
    private fun contentLength(url: String): Long {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "HEAD"
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                connection.contentLengthLong.coerceAtLeast(0L)
            } else {
                0L
            }
        } catch (_: Exception) {
            0L
        } finally {
            connection.disconnect()
        }
    }

    /** The status code, and the body when the request succeeded. */
    private fun fetch(endpoint: String): Pair<Int?, String?> {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) return code to null
            if (connection.contentLengthLong > MAX_BODY_BYTES) return code to null
            code to connection.inputStream.use { it.readBoundedResponse(MAX_BODY_BYTES) }
        } catch (_: Exception) {
            null to null
        } finally {
            connection.disconnect()
        }
    }

    /** Where the latest release page redirects, read without following it or loading the page. */
    private fun latestPageRedirect(): String? {
        val connection = URL(RELEASES_PAGE).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "HEAD"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode !in 300..399) return null
            connection.getHeaderField("Location")
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val RELEASES_PAGE =
            "https://github.com/1zumiii/AppOpsNext/releases/latest"
        private const val LATEST_RELEASE_ENDPOINT =
            "https://api.github.com/repos/1zumiii/AppOpsNext/releases/latest"
        /** Newest first. Ten reaches past any run of betas this project has published. */
        private const val RECENT_RELEASES_ENDPOINT =
            "https://api.github.com/repos/1zumiii/AppOpsNext/releases?per_page=10"
        private const val USER_AGENT = "AppOpsNext"
        private const val TIMEOUT_MILLIS = 10_000
        private const val MAX_BODY_BYTES = 512 * 1024
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val RELEASE_TAG_PATH = "/1zumiii/AppOpsNext/releases/tag/"
        private const val RELEASE_DOWNLOAD_PATH = "/1zumiii/AppOpsNext/releases/download/"
        private const val MAX_CHECKSUM_BYTES = 4 * 1024

        /** A release as the API describes it, or null when it names no tag. */
        internal fun parseRelease(json: JSONObject): PublishedRelease? {
            val tag = json.optString("tag_name").takeIf(String::isNotBlank) ?: return null
            return PublishedRelease(
                tag = tag,
                url = json.optString("html_url").takeIf(String::isNotBlank),
                draft = json.optBoolean("draft"),
                notes = json.optString("body"),
                apk = json.optJSONArray("assets")?.let(::apkOfAssets),
            )
        }

        /**
         * The one APK among the assets, with its SHA-256 digest. A release
         * without exactly one, or whose APK has no digest or lives anywhere
         * but this repository's download path, offers no APK.
         */
        internal fun apkOfAssets(assets: JSONArray): UpdateApk? {
            val apks = (0 until assets.length())
                .mapNotNull(assets::optJSONObject)
                .filter { it.optString("name").endsWith(".apk") }
            val asset = apks.singleOrNull() ?: return null
            val sha256 = asset.optString("digest")
                .takeIf { it.startsWith("sha256:") }
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf(::isSha256)
                ?: return null
            val url = asset.optString("browser_download_url").takeIf(::isReleaseDownload) ?: return null
            return UpdateApk(
                name = asset.optString("name"),
                url = url,
                sha256 = sha256,
                size = asset.optLong("size").coerceAtLeast(0L),
            )
        }

        /** The APK the release workflow names after the tag, still without its SHA-256. */
        internal fun apkOfTag(tag: String): UpdateApk? {
            if (tag.isBlank() || '/' in tag) return null
            val name = "AppOpsNext-$tag.apk"
            return UpdateApk(
                name = name,
                url = "https://github.com$RELEASE_DOWNLOAD_PATH$tag/$name",
                sha256 = "",
                size = 0L,
            )
        }

        /** The hash of a `.sha256` file, which reads "hash  name". */
        internal fun sha256OfChecksumFile(text: String): String? =
            text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf(::isSha256)

        internal fun isReleaseDownload(url: String): Boolean {
            val parsed = runCatching { URL(url) }.getOrNull() ?: return false
            return parsed.protocol == "https" &&
                parsed.host == "github.com" &&
                parsed.path.startsWith(RELEASE_DOWNLOAD_PATH)
        }

        private fun isSha256(value: String): Boolean =
            value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

        /** The highest published version, beta or not. Drafts are skipped. */
        internal fun newestRelease(releases: List<PublishedRelease>): PublishedRelease? =
            releases
                .filterNot(PublishedRelease::draft)
                .maxWithOrNull { left, right -> AppVersion.compare(left.tag, right.tag) }

        /** The tag a release page of this repository names, or null for any other address. */
        internal fun tagOfReleaseUrl(url: String): String? {
            val path = runCatching { URL(url) }.getOrNull()
                ?.takeIf { it.protocol == "https" && it.host == "github.com" }
                ?.path
                ?: return null
            return path.takeIf { it.startsWith(RELEASE_TAG_PATH) }
                ?.removePrefix(RELEASE_TAG_PATH)
                ?.let { URLDecoder.decode(it, Charsets.UTF_8) }
                ?.takeIf { it.isNotBlank() && '/' !in it }
        }
    }
}

internal data class PublishedRelease(
    val tag: String,
    val url: String?,
    val draft: Boolean,
    val notes: String = "",
    val apk: UpdateApk? = null,
)
