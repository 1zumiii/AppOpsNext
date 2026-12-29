package dev.izumi.appopsnext.presentation

import androidx.compose.runtime.saveable.SaverScope
import dev.izumi.appopsnext.apps.model.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Test

class InstalledAppStateSaverTest {
    private val app = InstalledApp(
        label = "Example",
        packageName = "org.example.app",
        uid = 10123,
        isSystemApp = false,
        firstInstallTimeMillis = 1_700_000_000_000,
        lastUpdateTimeMillis = 1_750_000_000_000,
    )

    @Test fun `a restored app equals the one that was open`() {
        assertEquals(app, restored(app))
    }

    @Test fun `unknown values stay unknown`() {
        val other = app.copy(userId = 10, firstInstallTimeMillis = null, lastUpdateTimeMillis = null)
        assertEquals(other, restored(other))
        assertEquals(null, restored(null))
    }

    private fun restored(value: InstalledApp?): InstalledApp? {
        val saved = with(InstalledAppStateSaver) { SaverScope { true }.save(value) }
        return saved?.let(InstalledAppStateSaver::restore)
    }
}
