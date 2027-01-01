package dev.callguard

fun Config.activeLists(allow: Boolean) = libraries.filter { it.id in current.enabled && it.allow == allow }

data class ListChange(val next: Config, val added: Boolean, val affected: List<String>)

fun Config.toggleNumber(number: String, allow: Boolean): ListChange {
    require(number.startsWith("+") && Numbers.normalize(number, current.region) == number)
    val targets = activeLists(allow)
    val adding = targets.none { number in it.patterns }
    val target = targets.firstOrNull()
    val modified = mutableSetOf<String>()
    val updated = libraries.map { lib ->
        when {
            lib.id == target?.id && adding -> lib.copy(patterns = lib.patterns + number)
            lib.id in current.enabled && number in lib.patterns && (adding || lib.allow == allow) ->
                lib.copy(patterns = lib.patterns - number)
            else -> lib
        }.also { if (it !== lib) modified.add(lib.id) }
    }
    var next = copy(libraries = updated)
    if (target == null) {
        val base = current.name + if (allow) "白名单" else "黑名单"
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }
            .first { candidate -> libraries.none { it.name == candidate } }
        val created = Library(name = name, allow = allow, patterns = listOf(number))
        next = copy(libraries = updated + created).edit(current.copy(enabled = current.enabled + created.id))
    }
    val affected = profiles.filter { it.id != active && it.enabled.any(modified::contains) }.map { it.name }
    return ListChange(next, adding, affected)
}

class HistoryRules(config: Config, allow: Boolean) {
    private val patterns = config.activeLists(allow).flatMap { it.patterns }.toSet()
    private val wildcards = patterns.filter { pattern -> pattern.any { it in "*?[" } }

    operator fun contains(number: String) = number in patterns

    fun matchingWildcard(number: String): String? {
        val digits = number.removePrefix("+")
        return wildcards.firstOrNull { matchesRule(it, digits) }
    }
}
