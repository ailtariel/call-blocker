package dev.callguard

import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    @Test fun dualModeRequiresOneInterpretation() {
        val single = Profile(name = "day")
        val dual = single.copy(dualRegion = true)
        val ae = "+971501234567"
        val cn = "+8613800000000"
        fun candidates(raw: String) = Numbers.candidates(raw, dual) { n, iso ->
            when (n to iso) {
                "0501234567" to "AE" -> ae
                "13800000000" to "CN" -> cn
                "0123456789" to "CN" -> "+86123456789"
                "0123456789" to "AE" -> "+971123456789"
                else -> null
            }
        }
        assertEquals(ae, candidates("050 123 4567").single())
        assertEquals(cn, candidates("13800000000").single())
        assertEquals(cn, candidates("008613800000000").single())
        assertEquals(ae, candidates(ae).single())
        assertTrue(candidates("110").isEmpty())
        assertTrue(candidates("1234567").isEmpty())
        assertEquals(2, candidates("0123456789").size)
        assertNull(candidates("0123456789").singleOrNull())
        assertEquals(ae, Numbers.candidates("0501234567", single) { _, _ -> error("unexpected") }.single())
    }

    @Test fun toggleChangesActualDecisionAndPreservesWildcards() {
        val n = "+971501234567"
        val original = Config.initial()
        fun Config.verdict() = screen(n, false) { null }.verdict
        val blocked = original.toggleNumber(n, false).next
        assertEquals(Verdict.DENY, blocked.verdict())
        assertEquals(original, blocked.toggleNumber(n, false).next)
        val allowed = blocked.toggleNumber(n, true).next
        assertEquals(Verdict.ALLOW, allowed.verdict())
        assertEquals(original, allowed.toggleNumber(n, true).next)

        val custom = Library(name = "rule", allow = false, patterns = listOf(n, "+9715*"))
        val overlapping = blocked.copy(libraries = blocked.libraries + custom)
            .edit(blocked.current.copy(enabled = blocked.current.enabled + custom.id))
        val removed = overlapping.toggleNumber(n, false)
        assertFalse(removed.added)
        assertTrue(removed.next.libraries.none { n in it.patterns })
        val history = HistoryRules(removed.next, false)
        assertFalse(n in history)
        assertEquals("+9715*", history.matchingWildcard(n))
        assertEquals(Verdict.DENY, removed.next.verdict())
        assertEquals(Verdict.ALLOW, removed.next.toggleNumber(n, true).next.verdict())
    }

    @Test fun inactiveLibrariesStayUnchangedAndSharedChangesAreExplicit() {
        val n = "+8613800000000"
        val original = Config.initial()
        val empty = Profile(name = "new")
        val isolated = original.copy(active = empty.id, profiles = original.profiles + empty)
        val blocked = isolated.toggleNumber(n, false)
        assertTrue(blocked.affected.isEmpty())
        assertEquals(1, blocked.next.current.enabled.size)
        assertEquals(original.libraries, blocked.next.libraries.take(2))
        val shared = isolated.edit(empty.copy(enabled = original.current.enabled))
        assertEquals(listOf(original.current.name), shared.toggleNumber(n, true).affected)
        assertThrows(IllegalArgumentException::class.java) { shared.toggleNumber("••••1234", false) }
    }
}
