package dev.callguard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable fun Libraries(config: Config, save: (Config) -> Unit) {
    val profile = config.current
    var editing by remember { mutableStateOf<Library?>(null) }
    var deleting by remember { mutableStateOf<Library?>(null) }
    Panel {
        Title("共享规则库")
        Note("在「${profile.name}」中勾选要使用的库。编辑会影响所有引用它的配置集。")
        Button(onClick = { editing = Library(name = "", allow = false) }) { Text("＋ 新建规则库") }
    }
    config.libraries.forEach { lib ->
        Panel {
            Title(lib.name)
            Note("${if (lib.allow) "白名单" else "黑名单"}  ·  ${lib.patterns.size} 条规则  ·  ${if (lib.id in profile.enabled) "已启用" else "未启用"}")
            if (lib.patterns.isNotEmpty()) Text(lib.patterns.take(3).joinToString("\n"))
            Row {
                TextButton(onClick = { editing = lib }) { Text("编辑规则") }
                TextButton(onClick = { deleting = lib }) { Text("删除", color = Rust) }
            }
        }
    }
    deleting?.let { lib ->
        Confirm("从全部配置集中删除「${lib.name}」和其中的规则？", { deleting = null }) {
            deleting = null
            save(config.removeLibrary(lib.id))
        }
    }
    editing?.let { lib ->
        val existing = config.libraries.any { it.id == lib.id }
        var name by remember { mutableStateOf(lib.name) }
        var allow by remember { mutableStateOf(lib.allow) }
        var rules by remember { mutableStateOf(lib.patterns.joinToString("\n")) }
        var error by remember { mutableStateOf("") }
        var pending by remember { mutableStateOf<Library?>(null) }
        fun submit(updated: Library) {
            editing = null
            if (existing) save(config.copy(libraries = config.libraries.map { if (it.id == updated.id) updated else it }))
            else save(config.copy(libraries = config.libraries + updated).edit(profile.copy(enabled = profile.enabled + updated.id)))
        }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(if (existing) "编辑规则库" else "新建并启用") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(30) }, label = { Text("规则库名称") }, singleLine = true)
                    Choices(listOf("黑名单", "白名单"), if (allow) 1 else 0) { allow = it == 1 }
                    OutlinedTextField(rules, { rules = it }, label = { Text("每行一条规则") },
                        placeholder = { Text("+97150123????\n+8617[0-2]*\n*8888") }, minLines = 4, maxLines = 8)
                    Note("* 任意位，? 一位，[025] 枚举，[0-5] 范围。未带区号按 +${profile.region.code} 保存。")
                    if (error.isNotEmpty()) Note(error, true)
                }
            },
            confirmButton = { TextButton(onClick = {
                try {
                    require(name.isNotBlank() && config.libraries.none { it.id != lib.id && it.name == name.trim() }) { "请输入不重复的名称" }
                    val patterns = rules.lineSequence().filter { it.isNotBlank() }.map { Numbers.pattern(it, profile.region) }.distinct().toList()
                    val next = lib.copy(name = name.trim(), allow = allow, patterns = patterns)
                    if (patterns.any { '*' in it && it.count(Char::isDigit) < 5 || '?' in it && it.count(Char::isDigit) < 4 })
                        pending = next else submit(next)
                } catch (e: IllegalArgumentException) {
                    error = e.message ?: "请检查号码规则"
                }
            }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } })
        pending?.let { next ->
            Confirm("此库包含大范围通配符，可能${if (next.allow) "放行" else "拦截"}大量号码。仍要保存吗？",
                { pending = null }) { submit(next) }
        }
    }
}

private fun stamp(millis: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

@Composable private fun Counts(feed: Feed) {
    Text("共 ${feed.count} 条    +971  ·  ${feed.ae}    +86  ·  ${feed.cn}")
    Note(if (feed.updated == 0L) "尚未载入数据" else "上次更新  " + stamp(feed.updated))
}

@Composable fun Sources(config: Config, feeds: List<Feed>, hasToken: Boolean, save: (Config) -> Unit,
                        pick: () -> Unit, setToken: (String) -> Unit, sync: () -> Unit, clear: () -> Unit) {
    val p = config.current
    var dialog by remember { mutableStateOf("") }
    Panel {
        Title("当前配置 · ${p.name}")
        if (p.strict) Note("白名单模式无需进行骚扰查询。")
        else {
            Toggle("自动识别骚扰号码", p.identify) { save(config.edit(p.copy(identify = it, online = it && p.online))) }
            Note("先检查个人规则，再匹配本地号码库。默认不联网。")
            if (p.identify && feeds.all { it.count == 0 } && (!p.online || !hasToken))
                Note("暂无可用数据，请先导入文件或配置 PhoneBlock。", true)
        }
    }
    Panel {
        Title("本地骚扰库")
        Counts(feeds.first())
        Note("所有配置集共享。导入 UTF-8 文本或 CSV，首列为带 + 的完整国际号码，每行一个。导入成功后替换原库。")
        Row {
            TextButton(onClick = pick) { Text("导入号码") }
            if (feeds.first().count > 0) TextButton(onClick = { dialog = "清空" }) { Text("清空本地库", color = Rust) }
        }
    }
    Panel {
        Title("PhoneBlock 社区库")
        Counts(feeds.last())
        Note(if (BuildConfig.DEBUG) "当前为测试环境，需使用 PhoneBlock 测试令牌。" else "需使用已授权的 PhoneBlock 令牌。")
        Row {
            TextButton(onClick = { dialog = "令牌" }) { Text(if (hasToken) "更换令牌" else "配置令牌") }
            if (hasToken) TextButton(onClick = { dialog = "移除" }) { Text("移除令牌", color = Rust) }
        }
        OutlinedButton(enabled = hasToken, onClick = sync) { Text("联网同步离线库") }
        Note("手动同步不会上传来电信息。首次全量下载，后续每天最多增量更新一次。")
        HorizontalDivider()
        Text("最低举报票数")
        val levels = listOf(2, 4, 10, 20, 50, 100)
        Choices(levels.map { it.toString() }, levels.indexOf(p.votes)) {
            save(config.edit(p.copy(votes = levels[it])))
        }
        if (!p.strict) {
            Toggle("来电时联网补查", p.online && hasToken && p.identify) {
                if (!it) save(config.edit(p.copy(online = false)))
                else dialog = if (hasToken) "联网" else "令牌"
            }
            Note("仅在本地没有命中时，发送号码哈希前四位和令牌。服务商可见 IP 和查询时间。未授权通讯录时由系统跳过联系人。")
        }
    }
    when (dialog) {
        "清空" -> Confirm("清空所有配置共享的手动导入号码？", { dialog = "" }) { dialog = ""; clear() }
        "移除" -> Confirm("清除本机令牌并停用所有配置的联网补查？离线库仍保留。", { dialog = "" }) {
            dialog = ""; setToken("")
        }
        "联网" -> Confirm("为「${p.name}」启用自动识别和 PhoneBlock 在线补查？会发送部分哈希，无法保证匿名。",
            { dialog = "" }) { dialog = ""; save(config.edit(p.copy(identify = true, online = true))) }
        "令牌" -> {
            var token by remember { mutableStateOf("") }
            AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("PhoneBlock 访问令牌") },
                text = { OutlinedTextField(token, { token = it }, visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Bearer 令牌，不含前缀") }, singleLine = true) },
                confirmButton = { TextButton(enabled = token.isNotBlank(), onClick = { dialog = ""; setToken(token) }) { Text("保存") } },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } })
        }
    }
}

@Composable fun History(events: List<Event>, refresh: () -> Unit, clear: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Panel {
        Title("最近筛选")
        Note("仅在本机保留最近 100 条，用号码尾号显示。Android 未交给应用的来电不会出现在这里。")
        Row {
            TextButton(onClick = refresh) { Text("刷新") }
            if (events.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("清空记录", color = Rust) }
        }
    }
    if (events.isEmpty()) Panel { Note("暂无筛选记录") }
    else Panel {
        events.forEachIndexed { i, event ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Note(stamp(event.time))
            Text(event.message)
        }
    }
    if (confirm) Confirm("清空本机筛选记录？", { confirm = false }) { confirm = false; clear() }
}
