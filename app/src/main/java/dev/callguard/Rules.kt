package dev.callguard

import java.security.MessageDigest
import java.util.UUID

enum class Region(val code: String, val label: String) {
    AE("971", "阿联酋"), CN("86", "中国大陆")
}

enum class Action(val label: String) { REJECT("拒接"), SILENT("静音"), RECORD("仅记录") }

data class Library(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val allow: Boolean,
    val patterns: List<String> = emptyList()
)

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val region: Region = Region.AE,
    val strict: Boolean = false,
    val contacts: Boolean = true,
    val action: Action = Action.REJECT,
    val enabled: Set<String> = emptySet(),
    val identify: Boolean = false,
    val online: Boolean = false,
    val votes: Int = 10,
    val dualRegion: Boolean = false
)

data class Config(val active: String, val profiles: List<Profile>, val libraries: List<Library>) {
    val current get() = profiles.single { it.id == active }

    fun edit(updated: Profile) = copy(profiles = profiles.map { if (it.id == updated.id) updated else it })

    fun removeLibrary(id: String) = copy(
        profiles = profiles.map { it.copy(enabled = it.enabled - id) },
        libraries = libraries.filterNot { it.id == id }
    )

    companion object {
        fun initial(): Config {
            val list = listOf(Library(name = "个人白名单", allow = true), Library(name = "个人黑名单", allow = false))
            val daily = Profile(name = "日常", enabled = list.map { it.id }.toSet())
            return Config(daily.id, listOf(daily), list)
        }
    }
}

object Numbers {
    private val separators = Regex("""[ ()\-\u00a0]""")
    private val international = Regex("""\+[1-9][0-9]{6,14}""")

    private fun expand(value: String, region: Region): String = when {
        value.startsWith("+") -> value
        value.startsWith("00") -> "+" + value.drop(2)
        region == Region.AE && value.startsWith("971") && value.length in 11..12 -> "+$value"
        region == Region.CN && value.startsWith("86") && value.length == 13 -> "+$value"
        else -> "+" + region.code + value.removePrefix("0")
    }

    fun normalize(input: String, region: Region): String? {
        val compact = input.trim().replace(separators, "")
        if (!compact.startsWith("+") && !compact.startsWith("00") && compact.length < 7) return null
        return expand(compact, region).takeIf { international.matches(it) }
    }

    fun candidates(input: String, profile: Profile, format: (String, String) -> String?): List<String> {
        val compact = input.trim().replace(separators, "")
        val single = normalize(compact, profile.region) ?: return emptyList()
        if (!profile.dualRegion || compact.startsWith("+") || compact.startsWith("00")) return listOf(single)
        return Region.entries.mapNotNull { region ->
            format(compact, region.name)?.takeIf { international.matches(it) && it.startsWith("+" + region.code) }
        }.distinct()
    }

    // Persist local patterns as international patterns to keep shared libraries unambiguous.
    fun pattern(input: String, region: Region): String {
        val compact = input.trim().replace(Regex("""[ ()]"""), "")
        if (compact.none { it in "*?[]" }) {
            return requireNotNull(normalize(compact, region)) { "请输入完整号码，号段末尾请加 *" }
        }
        val full = if (compact.startsWith("*")) compact else expand(compact, region)
        val body = full.removePrefix("+")
        require(body.length in 1..100 && !body.startsWith("0") && !body.contains("**")) {
            "检查号码前缀、长度和连续的 *"
        }
        var i = 0
        var digits = 0
        while (i < body.length) {
            when (body[i++]) {
                '*' -> continue
                in '0'..'9', '?' -> Unit
                '[' -> {
                    val end = body.indexOf(']', i)
                    require(end > i) { "方括号内请填写数字或范围" }
                    while (i < end) {
                        val first = body[i++]
                        require(first in '0'..'9') { "集合只支持数字和范围" }
                        if (i < end && body[i] == '-') {
                            i++
                            require(i < end && body[i++] in first..'9') { "数字范围必须从小到大" }
                        }
                    }
                    i++
                }
                else -> throw IllegalArgumentException("仅支持数字、开头的 +、*、? 和 [0-9]")
            }
            digits++
        }
        require(digits <= 15) { "号码不能超过 15 位" }
        return full
    }
}

object Engine {
    init {
        System.loadLibrary("engine")
        System.loadLibrary("guard")
    }
    external fun match(pattern: String, number: String): Int
    external fun decide(allow: Boolean, deny: Boolean, strict: Boolean, flagged: Boolean, online: Boolean): Int
}

enum class Verdict(val label: String) {
    ALLOW("白名单"), DENY("黑名单"), STRICT("不在白名单"), SPAM("骚扰库命中"), QUERY("待查询"), PASS("无匹配");

    val blocked get() = this == DENY || this == STRICT || this == SPAM
}

data class Decision(val verdict: Verdict, val detail: String = verdict.label)

fun matchesRule(pattern: String, digits: String): Boolean {
    val match = Engine.match(pattern.removePrefix("+"), digits)
    check(match >= 0) { "号码匹配失败" }
    return match == 1
}

fun Config.screen(number: String, contact: Boolean, offlineHit: () -> String?): Decision {
    val profile = current
    if (contact && profile.contacts) return Decision(Verdict.ALLOW, "通讯录")
    val digits = number.removePrefix("+")
    fun hit(allow: Boolean) = libraries.firstOrNull { lib ->
        lib.id in profile.enabled && lib.allow == allow && lib.patterns.any { matchesRule(it, digits) }
    }
    val white = hit(true)
    val black = if (white == null) hit(false) else null
    val local = if (white == null && black == null && !profile.strict && profile.identify) offlineHit() else null
    val code = Engine.decide(white != null, black != null, profile.strict, local != null,
        profile.identify && profile.online && !contact)
    val result = checkNotNull(Verdict.entries.getOrNull(code - 1)) { "规则引擎未返回有效判断" }
    return Decision(result, white?.name ?: black?.name ?: local ?: result.label)
}

fun prefix(number: String): String {
    val bytes = MessageDigest.getInstance("SHA-1").digest(number.toByteArray())
    return "%02X%02X".format(bytes[0], bytes[1])
}

data class Reputation(val number: String, val votes: Int, val rating: String,
                      val white: Boolean = false, val black: Boolean = false, val archived: Boolean = false) {
    fun blocks(caller: String, threshold: Int): Boolean {
        if (caller != number || white) return false
        return black || (!archived && votes >= threshold && rating in
            setOf("C_PING", "D_POLL", "E_ADVERTISING", "F_GAMBLE", "G_FRAUD"))
    }
}
