package dev.izumi.appopsnext.presentation.app_detail

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.apps.model.InstalledApp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The last complete display for one installation and filter. Never used for writes. */
internal data class CachedAppDetail(val entries: List<AppOpEntry>, val relatedOperations: Set<String>?)

internal class AppDetailDisplayCache(
    file: File,
    private val scope: CoroutineScope,
    private val platform: String,
) {
    private val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = scope,
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { file },
    )
    val details = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { preferences ->
            buildMap {
                for ((key, value) in preferences.asMap()) {
                    if (value is String) AppDetailDisplayCacheCodec.decode(value)?.let { put(key.name, it) }
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun keyOf(app: InstalledApp, related: Boolean): String? =
        AppDetailDisplayCacheCodec.keyOf(app, related, platform)

    fun save(app: InstalledApp, related: Boolean, entries: List<AppOpEntry>, relatedOperations: Set<String>?) {
        val key = keyOf(app, related) ?: return
        val record = CachedAppDetail(entries.map { it.copy(details = null) }, relatedOperations)
        if (details.value[key] == record) return
        val savedAt = System.currentTimeMillis()
        scope.launch {
            val body = AppDetailDisplayCacheCodec.encode(record) ?: return@launch
            try {
                store.edit { preferences ->
                    val pref = stringPreferencesKey(key)
                    val previous = preferences[pref]
                    if (previous?.substringAfter('\n') == body ||
                        (previous?.substringBefore('\n')?.toLongOrNull() ?: 0L) > savedAt
                    ) return@edit
                    preferences[pref] = "$savedAt\n$body"
                    val oldest = preferences.asMap().entries
                        .sortedBy { (it.value as? String)?.substringBefore('\n')?.toLongOrNull() ?: 0L }
                        .take((preferences.asMap().size - MAX_CACHED_DISPLAYS).coerceAtLeast(0))
                    oldest.forEach { preferences.remove(it.key) }
                }
            } catch (_: IOException) {
                // A full or inaccessible disk does not affect the live detail page.
            }
        }
    }

    private companion object {
        const val MAX_CACHED_DISPLAYS = 24
    }
}

internal object AppDetailDisplayCacheCodec {
    fun keyOf(app: InstalledApp, related: Boolean, platform: String): String? {
        val installed = app.firstInstallTimeMillis ?: return null
        val updated = app.lastUpdateTimeMillis ?: return null
        return "$platform|${app.uid}|${app.packageName}|$installed|$updated|$related"
    }

    fun encode(detail: CachedAppDetail): String? {
        val related = detail.relatedOperations
        if (detail.entries.size > MAX_OPERATIONS || (related?.size ?: 0) > MAX_OPERATIONS ||
            related?.any { !token.matches(it) } == true ||
            detail.entries.any { !token.matches(it.name) || !token.matches(it.mode) }
        ) return null
        return buildString {
            appendLine(related?.sorted()?.joinToString("\t") ?: "-")
            for (entry in detail.entries) {
                append(entry.name).append('\t').append(entry.mode).append('\t')
                appendLine(if (entry.hasUidModePrefix) "1" else "0")
            }
        }.takeIf { it.length <= MAX_RECORD_LENGTH }
    }

    fun decode(encoded: String): CachedAppDetail? {
        if (encoded.length > MAX_RECORD_LENGTH + 24) return null
        val lines = encoded.removeSuffix("\n").split('\n')
        if (lines.size !in 2..MAX_OPERATIONS + 2 || lines[0].toLongOrNull() == null) return null
        val related = when (lines[1]) {
            "-" -> null
            "" -> emptySet()
            else -> lines[1].split('\t').takeIf { names ->
                names.size <= MAX_OPERATIONS && names.all(token::matches)
            }?.toSet() ?: return null
        }
        val entries = lines.drop(2).map { line ->
            val fields = line.split('\t')
            if (fields.size != 3 || !token.matches(fields[0]) || !token.matches(fields[1]) ||
                fields[2] !in setOf("0", "1")
            ) return null
            AppOpEntry(fields[0], fields[1], details = null, hasUidModePrefix = fields[2] == "1")
        }
        return CachedAppDetail(entries, related)
    }

    private const val MAX_OPERATIONS = 256
    private const val MAX_RECORD_LENGTH = 24_000
    private val token = Regex("[A-Za-z0-9_.:-]{1,128}")
}
