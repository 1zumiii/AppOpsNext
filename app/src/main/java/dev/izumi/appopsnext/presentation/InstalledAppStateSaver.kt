package dev.izumi.appopsnext.presentation

import androidx.compose.runtime.saveable.listSaver
import dev.izumi.appopsnext.apps.model.InstalledApp

/**
 * Keeps the opened app across activity recreation, such as a rotation. Every
 * field is saved: the detail view model takes an app that differs in any of
 * them for another one, and starts over.
 */
internal val InstalledAppStateSaver = listSaver<InstalledApp?, Any>(
    save = { app ->
        app?.let {
            listOf(
                it.label, it.packageName, it.uid, it.isSystemApp, it.userId ?: NO_USER,
                it.firstInstallTimeMillis ?: NO_TIME, it.lastUpdateTimeMillis ?: NO_TIME,
            )
        }.orEmpty()
    },
    restore = { values ->
        values.takeIf { it.size == SAVED_FIELD_COUNT }?.let {
            InstalledApp(
                label = it[0] as String,
                packageName = it[1] as String,
                uid = it[2] as Int,
                isSystemApp = it[3] as Boolean,
                userId = (it[4] as Int).takeIf { id -> id != NO_USER },
                firstInstallTimeMillis = (it[5] as Long).takeIf { time -> time != NO_TIME },
                lastUpdateTimeMillis = (it[6] as Long).takeIf { time -> time != NO_TIME },
            )
        }
    },
)

private const val SAVED_FIELD_COUNT = 7
private const val NO_USER = -1
private const val NO_TIME = -1L
