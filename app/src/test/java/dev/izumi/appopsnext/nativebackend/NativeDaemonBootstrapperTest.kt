package dev.izumi.appopsnext.nativebackend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeDaemonBootstrapperTest {

    @Test
    fun `prefers arm64-v8a on 64-bit ARM devices`() {
        assertEquals(
            "arm64-v8a/appopsnextd",
            NativeDaemonBootstrapper.resolveDaemonAssetPath(
                arrayOf("arm64-v8a", "armeabi-v7a", "armeabi"),
            ),
        )
    }

    @Test
    fun `falls back to armeabi-v7a on 32-bit ARM devices`() {
        assertEquals(
            "armeabi-v7a/appopsnextd",
            NativeDaemonBootstrapper.resolveDaemonAssetPath(
                arrayOf("armeabi-v7a", "armeabi"),
            ),
        )
    }

    @Test
    fun `returns null when no bundled ABI matches`() {
        assertNull(
            NativeDaemonBootstrapper.resolveDaemonAssetPath(
                arrayOf("x86_64", "x86"),
            ),
        )
        assertNull(
            NativeDaemonBootstrapper.resolveDaemonAssetPath(emptyArray()),
        )
    }
}
