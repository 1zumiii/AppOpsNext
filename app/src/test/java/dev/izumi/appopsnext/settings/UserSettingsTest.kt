package dev.izumi.appopsnext.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserSettingsTest {
    @Test
    fun `defaults hide system apps show fallback notices and keep automatic policy opt in`() {
        val settings = UserSettings()

        assertTrue(settings.hideSystemApps)
        assertFalse(settings.suppressDenyFallbackNotice)
        assertFalse(settings.suppressPermissionFlagNotice)
        assertFalse(settings.suppressSensorBlockNotice)
        assertFalse(settings.autoApplyNewAppTemplate)
    }

    @Test
    fun `an unset filter defaults to related permissions`() = runBlocking {
        val repository = UserSettingsRepository(InMemorySettings(emptyPreferences()))

        assertTrue(UserSettings().showRelatedAppPermissions)
        assertTrue(repository.showRelatedAppPermissions.first())
    }

    @Test
    fun `the default does not replace saved all permissions or related permissions`() = runBlocking {
        val key = booleanPreferencesKey("show_related_app_permissions")
        val repository = UserSettingsRepository(InMemorySettings(preferencesOf(key to false)))

        assertFalse(repository.showRelatedAppPermissions.first())
        repository.setShowRelatedAppPermissions(true)
        assertTrue(repository.showRelatedAppPermissions.first())
        repository.setShowRelatedAppPermissions(false)
        assertFalse(repository.showRelatedAppPermissions.first())
    }

    private class InMemorySettings(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val updated = transform(data.value)
            data.value = updated
            return updated
        }
    }
}
