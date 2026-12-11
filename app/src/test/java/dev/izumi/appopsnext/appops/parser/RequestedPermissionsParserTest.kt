package dev.izumi.appopsnext.appops.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestedPermissionsParserTest {
    private val dump = """
        Packages:
          Package [test.app] (abc123):
            appId=10025
            requested permissions:
              android.permission.CAMERA
            install permissions:
              android.permission.INTERNET: granted=true
            User 0: installed=false hidden=false
            User 10: installed=true hidden=false
              runtime permissions:
                android.permission.CAMERA: granted=false

        Hidden system packages:
          Package [test.app] (def456):
            appId=10025
            requested permissions:
              android.permission.READ_CONTACTS
            User 10: installed=true hidden=false
    """.trimIndent()

    @Test
    fun `reads declarations even when denied and ignores the hidden factory package`() {
        assertEquals(
            setOf("android.permission.CAMERA"),
            RequestedPermissionsParser.parse(dump, "test.app", 1_010_025),
        )
    }

    @Test
    fun `uninstalled user wrong identity and incomplete output are unknown`() {
        assertNull(RequestedPermissionsParser.parse(dump, "test.app", 10_025))
        assertNull(RequestedPermissionsParser.parse(dump, "test.app", 1_010_026))
        assertNull(RequestedPermissionsParser.parse(dump, "test.other", 1_010_025))
        assertNull(RequestedPermissionsParser.parse(dump.substringAfter("Hidden system packages:"), "test.app", 1_010_025))
        assertNull(RequestedPermissionsParser.parse(dump.replace("requested permissions:", "unexpected:"), "test.app", 1_010_025))
    }
}
