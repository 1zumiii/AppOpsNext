package dev.izumi.appopsnext.presentation.app_detail

import dev.izumi.appopsnext.appops.model.AppOpEntry
import dev.izumi.appopsnext.apps.model.InstalledApp
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppDetailDisplayCacheTest {
    private val app = InstalledApp("Example", "test.example", 10_025, false, null, 100, 200)
    private val camera = AppOpEntry("CAMERA", "ignore", "time=+2s ago", true)
    private val detail = CachedAppDetail(listOf(camera.copy(details = null)), setOf("CAMERA"))

    @Test
    fun `a fresh store restores the completed related list without stale access times`() = runBlocking {
        val project = generateSequence(File(".").canonicalFile, File::getParentFile)
            .first { File(it, "settings.gradle.kts").isFile }
        val tmp = File(project, "tmp").apply { mkdirs() }
        val folder = Files.createTempDirectory(tmp.toPath(), "app-detail-cache-test-").toFile()
        val file = File(folder, "detail.preferences_pb")
        try {
            suspend fun withCache(block: suspend (AppDetailDisplayCache) -> Unit) {
                val job = SupervisorJob()
                try {
                    block(AppDetailDisplayCache(file, CoroutineScope(job + Dispatchers.IO), "platform"))
                } finally {
                    job.cancelAndJoin()
                }
            }
            // Two stores write and read a real file on Dispatchers.IO. A busy CI runner
            // has gone past 5 seconds here, so the limit only guards against a hang.
            withTimeout(30_000) {
                withCache { cache ->
                    val key = requireNotNull(cache.keyOf(app, related = true))
                    cache.save(app, related = true, listOf(camera), setOf("CAMERA"))
                    assertEquals(detail, cache.details.first { key in it }[key])
                }
                withCache { cache ->
                    val key = requireNotNull(cache.keyOf(app, related = true))
                    assertEquals(detail, cache.details.first { key in it }[key])
                }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `cache identity changes for profile mode update reinstall and platform`() {
        val codec = AppDetailDisplayCacheCodec
        val original = codec.keyOf(app, true, "platform")
        assertNotEquals(original, codec.keyOf(app.copy(uid = 1_010_025, userId = 10), true, "platform"))
        assertNotEquals(original, codec.keyOf(app, false, "platform"))
        assertNotEquals(original, codec.keyOf(app.copy(lastUpdateTimeMillis = 300), true, "platform"))
        assertNotEquals(original, codec.keyOf(app.copy(firstInstallTimeMillis = 300), true, "platform"))
        assertNotEquals(original, codec.keyOf(app, true, "new-platform"))
        assertNull(codec.keyOf(app.copy(firstInstallTimeMillis = null), true, "platform"))
    }

    @Test
    fun `damaged records do not become a display`() {
        val codec = AppDetailDisplayCacheCodec
        assertNull(codec.decode("123\nCAMERA\nCAMERA\tallow"))
        assertNull(codec.decode("123\nCAMERA\nCAMERA\tallow\tinvalid"))
        assertEquals(detail, codec.decode("123\n${codec.encode(detail)}"))
    }
}
