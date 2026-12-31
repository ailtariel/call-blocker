package dev.callguard

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    @Test fun regionalForms() {
        for (raw in listOf("0501234567", "+971 50 123 4567", "00971501234567", "971501234567")) {
            assertEquals("+971501234567", Numbers.normalize(raw, Region.AE))
        }
        assertEquals("+8613800000000", Numbers.normalize("13800000000", Region.CN))
        assertEquals("+861012345678", Numbers.normalize("010-12345678", Region.CN))
        assertEquals("+971501234567", Numbers.normalize("+971501234567", Region.CN))
        assertNull(Numbers.normalize("999", Region.AE))
        assertNull(Numbers.normalize("110", Region.CN))
        assertNull(Numbers.normalize("+1234#56", Region.CN))
    }

    @Test fun validationAndNativeMatching() {
        val pattern = Numbers.pattern("05[0-2]1?3*", Region.AE)
        assertEquals("+9715[0-2]1?3*", pattern)
        assertEquals(1, Engine.match(pattern.drop(1), "971501234567"))
        assertEquals(0, Engine.match(pattern.drop(1), "971551234567"))
        for (bad in listOf("", "+", "[9-2]", "+971**", "[2", "[]", "+123X", "+86???[1-]")) {
            assertThrows(IllegalArgumentException::class.java) { Numbers.pattern(bad, Region.AE) }
        }
    }

    @Test fun profileSwitchAndPriority() {
        val white = Library(name = "friends", allow = true, patterns = listOf("*4567"))
        val black = Library(name = "prefix", allow = false, patterns = listOf("+9715*"))
        val day = Profile(name = "day", enabled = setOf(white.id, black.id))
        val night = Profile(name = "night", strict = true, enabled = setOf(white.id))
        val settings = Config(day.id, listOf(day, night), listOf(white, black))
        fun Config.result(n: String, contact: Boolean = false) = screen(n, contact) { error("Unnecessary database query") }.verdict
        assertEquals(Verdict.ALLOW, settings.result("+971501234567"))
        assertEquals(Verdict.DENY, settings.result("+971501234566"))
        assertEquals(Verdict.ALLOW, settings.result("+971501234566", true))
        assertEquals(Verdict.PASS, settings.result("+8613800000000"))
        val changed = settings.copy(active = night.id)
        assertEquals(Verdict.STRICT, changed.result("+8613800000000"))
        assertEquals(Verdict.STRICT, changed.removeLibrary(white.id).result("+971501234567"))
        assertEquals(Verdict.DENY, settings.removeLibrary(white.id).result("+971501234567"))
    }

    @Test fun offlineFirstAndNoContactUploads() {
        val number = "+8613800000000"
        val config = Config.initial()
        val profile = config.current.copy(identify = true, contacts = false)
        val local = config.edit(profile)
        val online = config.edit(profile.copy(online = true))
        assertEquals(Verdict.PASS, local.screen(number, false) { null }.verdict)
        assertEquals(Verdict.SPAM, online.screen(number, false) { "imported" }.verdict)
        assertEquals(Verdict.QUERY, online.screen(number, false) { null }.verdict)
        assertEquals(Verdict.PASS, online.screen(number, true) { null }.verdict)
        assertEquals(Verdict.STRICT, online.edit(profile.copy(strict = true, online = true))
            .screen(number, false) { null }.verdict)
    }

    @Test fun checkPrefixRequiresExactMatch() {
        val n = "+49123456789"
        assertEquals("5C97", prefix(n))
        val hit = Reputation(n, 10, "G_FRAUD")
        assertTrue(hit.blocks(n, 10))
        assertFalse(hit.blocks("+49123456780", 10))
        assertFalse(hit.blocks(n, 20))
        assertFalse(hit.copy(white = true).blocks(n, 10))
        assertFalse(hit.copy(archived = true).blocks(n, 10))
        assertFalse(hit.copy(rating = "A_LEGITIMATE").blocks(n, 10))
    }
}
