package dev.izumi.appopsnext.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckerTest {
    @Test fun `the latest page redirect names the release tag`() {
        assertEquals(
            "v1.6.5",
            UpdateChecker.tagOfReleaseUrl("https://github.com/1zumiii/AppOpsNext/releases/tag/v1.6.5"),
        )
    }

    @Test fun `a beta build is offered the highest published version`() {
        val releases = listOf(
            PublishedRelease("v1.6.6-beta3", null, draft = true),
            PublishedRelease("v1.6.6-beta2", null, draft = false),
            PublishedRelease("v1.6.6-beta1", null, draft = false),
            PublishedRelease("v1.6.5", null, draft = false),
        )
        assertEquals("v1.6.6-beta2", UpdateChecker.newestRelease(releases)?.tag)
    }

    @Test fun `a release outranks the betas that led to it`() {
        val releases = listOf(
            PublishedRelease("v1.6.6", null, draft = false),
            PublishedRelease("v1.6.6-beta2", null, draft = false),
        )
        assertEquals("v1.6.6", UpdateChecker.newestRelease(releases.reversed())?.tag)
        assertNull(UpdateChecker.newestRelease(emptyList()))
    }

    @Test fun `a redirect elsewhere names no tag`() {
        assertNull(UpdateChecker.tagOfReleaseUrl("https://github.com/1zumiii/AppOpsNext/releases"))
        assertNull(UpdateChecker.tagOfReleaseUrl("https://github.com/someone/Other/releases/tag/v9.9.9"))
        assertNull(UpdateChecker.tagOfReleaseUrl("http://github.com/1zumiii/AppOpsNext/releases/tag/v9.9.9"))
        assertNull(UpdateChecker.tagOfReleaseUrl("https://example.com/1zumiii/AppOpsNext/releases/tag/v9.9.9"))
        assertNull(UpdateChecker.tagOfReleaseUrl("not a url"))
    }

    @Test fun `the fallback APK is named after the tag`() {
        val apk = UpdateChecker.apkOfTag("v1.7.3")
        assertEquals("AppOpsNext-v1.7.3.apk", apk?.name)
        assertEquals(
            "https://github.com/1zumiii/AppOpsNext/releases/download/v1.7.3/AppOpsNext-v1.7.3.apk",
            apk?.url,
        )
        assertNull(UpdateChecker.apkOfTag("v1/../x"))
    }

    @Test fun `a checksum file yields its hash`() {
        val hash = "05fc359d073544e10dd1e1fbc67b31fb33d43f6b0db55fa8b040d198b34d3e75"
        assertEquals(hash, UpdateChecker.sha256OfChecksumFile("$hash  AppOpsNext-v1.7.3.apk\n"))
        assertEquals(hash, UpdateChecker.sha256OfChecksumFile(hash.uppercase()))
        assertNull(UpdateChecker.sha256OfChecksumFile("not a hash"))
        assertNull(UpdateChecker.sha256OfChecksumFile(""))
    }

    @Test fun `only this repository's release downloads are accepted`() {
        assertTrue(
            UpdateChecker.isReleaseDownload(
                "https://github.com/1zumiii/AppOpsNext/releases/download/v1.7.3/AppOpsNext-v1.7.3.apk",
            ),
        )
        assertFalse(UpdateChecker.isReleaseDownload("http://github.com/1zumiii/AppOpsNext/releases/download/v1/a.apk"))
        assertFalse(UpdateChecker.isReleaseDownload("https://github.com/someone/Other/releases/download/v1/a.apk"))
        assertFalse(UpdateChecker.isReleaseDownload("https://example.com/1zumiii/AppOpsNext/releases/download/v1/a.apk"))
    }
}
