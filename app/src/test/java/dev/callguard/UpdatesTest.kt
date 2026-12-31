package dev.callguard

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    private val page = "https://github.com/ailtariel/call-blocker/releases/tag/v1.10.0"
    private val apk = Asset("a.APK", "$API/releases/assets/1")
    private val checksum = Asset("a.APK.sha256", "$API/releases/assets/2")

    @Test fun comparesNumericSegments() {
        assertEquals(0, compareVersions("V1.2", "1.2.0"))
        assertTrue(compareVersions("1.9", "v1.10") < 0)
        assertTrue(compareVersions("2.0.1", "2.0") > 0)
        assertTrue(compareVersions("1.9-2", "1.9-10") < 0)
    }

    @Test fun ignoresUnpublishedAndOldBuilds() {
        fun check(tag: String, draft: Boolean = false, pre: Boolean = false) =
            selectUpdate("1.9", tag, draft, pre, page, "", listOf(apk))
        assertNull(check("v2.0", draft = true))
        assertNull(check("v2.0", pre = true))
        assertNull(check("v1.9.0"))
        assertNull(check("v1.8"))
        assertThrows(IllegalArgumentException::class.java) { check("v../outside") }
        assertThrows(IllegalArgumentException::class.java) { check("") }
    }

    @Test fun selectsFirstApkAndMatchingSidecar() {
        val release = selectUpdate("1.9", "v1.10.0", false, false, page, "notes",
            listOf(checksum, apk, Asset("other.apk", "")))!!
        assertEquals("1.10.0", release.version)
        assertEquals(apk, release.apk)
        assertEquals(checksum, release.checksum)
        assertEquals("notes", release.notes)
    }

    @Test fun releasePageFallbackStaysInRepository() {
        fun release(url: String) = selectUpdate("1", "v2", false, false, url, "", emptyList())!!
        assertTrue(release(page).available)
        assertNull(release(page).apk)
        assertFalse(release("https://example.com").available)
        assertFalse(release("").available)
    }
}
