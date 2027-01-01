package dev.callguard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable fun Title(text: String) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable fun Note(text: String, warn: Boolean = false) {
    Text(text, color = if (warn) Rust else Muted, fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = change)
    }
}

@Composable fun Choices(labels: List<String>, index: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, name ->
            FilterChip(selected = i == index, onClick = { change(i) }, label = { Text(name) })
        }
    }
}

@Composable fun Confirm(message: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text("请确认") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = confirm) { Text("确定") } },
        dismissButton = { TextButton(onClick = cancel) { Text("取消") } })
}

@Composable fun Dashboard(config: Config, held: Boolean, granted: Boolean, requestRole: () -> Unit,
                          requestContacts: () -> Unit, save: (Config) -> Unit) {
    val p = config.current
    fun edit(next: Profile) = save(config.edit(next))
    var dialog by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    Surface(color = Ink, shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当前配置", color = Lime, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(if (p.identify && p.online && !p.strict) "离线优先 · 在线补查" else "仅本地判断",
                    color = Color.White, fontSize = 13.sp)
            }
            Box {
                Text(p.name + "  ▾", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clickable { menu = true }.padding(vertical = 5.dp))
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    config.profiles.forEach {
                        DropdownMenuItem(text = { Text(it.name + if (it.id == p.id) "  ✓" else "") },
                            onClick = { menu = false; save(config.copy(active = it.id)) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(Color(0xFF294A49), RoundedCornerShape(14.dp)).padding(4.dp)) {
                listOf("黑名单模式", "白名单模式").forEachIndexed { i, name ->
                    val selected = p.strict == (i == 1)
                    Box(Modifier.weight(1f).background(if (selected) Lime else Color.Transparent, RoundedCornerShape(11.dp))
                        .clickable { if (!selected) { if (i == 1) dialog = "白名单模式" else edit(p.copy(strict = false)) } }
                        .height(44.dp), contentAlignment = Alignment.Center) {
                        Text(name, fontWeight = FontWeight.Bold, color = if (selected) Ink else Color.White)
                    }
                }
            }
            Text(if (p.strict) "只放行白名单及启用的联系人例外" else "白名单优先，其他号码按启用的规则筛选",
                fontSize = 13.sp, color = Color(0xFFD2E6E1))
            if (!held) Button(onClick = requestRole, colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink)) {
                Text("设为来电筛选应用")
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("新建", "复制", "改名", "删除").forEach {
            TextButton(onClick = { dialog = it }, enabled = it != "删除" || config.profiles.size > 1) { Text(it) }
        }
    }
    Panel {
        Title("拦截方式")
        Choices(Action.entries.map { it.label }, p.action.ordinal) { edit(p.copy(action = Action.entries[it])) }
        if (p.action == Action.RECORD) Note("仅写入本地记录，不会拒接或静音。", true)
        HorizontalDivider()
        Toggle("放行通讯录联系人", !granted || p.contacts) { value ->
            if (!granted) requestContacts() else edit(p.copy(contacts = value))
        }
        if (!granted) Note("Android 会跳过已保存的联系人。关闭此例外需要先授权通讯录。")
    }
    Panel {
        Title("已选规则库 · ${p.enabled.size}")
        config.libraries.forEach { lib ->
            Toggle("${lib.name} · ${if (lib.allow) "放行" else "拦截"}", lib.id in p.enabled) {
                edit(p.copy(enabled = if (it) p.enabled + lib.id else p.enabled - lib.id))
            }
        }
        if (p.strict) Note("白名单以外的号码已统一处理，无需再查询骚扰库。")
        else Toggle("自动识别骚扰号码", p.identify) { edit(p.copy(identify = it, online = it && p.online)) }
        if (p.identify && !p.strict) Note("可在「识别」中查看数据量、导入号码和设置联网查询。")
    }
    Panel {
        Title("本地号码归属")
        Choices(listOf("阿联酋", "中国大陆", "中阿双区"), if (p.dualRegion) 2 else p.region.ordinal) {
            edit(p.copy(dualRegion = it == 2, region = Region.entries.getOrNull(it) ?: p.region))
        }
        Note(if (p.dualRegion) "两张卡共用此配置。带 + 或 00 的号码按国际区号处理，本地号码同时按两地校验。无法确定归属时放行，不联网。"
            else "仅用于未带国际区号的号码。中阿双卡可选「中阿双区」。")
    }
    Panel {
        Title("遵循系统场景")
        Note("不修改勿扰、睡眠、驾驶或音量。仅允许优先打扰时暂停应用拦截，由 Android 处理收藏联系人和重复来电。无法读取系统模式时也交由系统处理。")
    }
    when (dialog) {
        "白名单模式" -> Confirm("未命中白名单的号码将按「${p.action.label}」处理。通讯录例外按当前权限和设置执行。",
            { dialog = "" }) { dialog = ""; edit(p.copy(strict = true)) }
        "删除" -> Confirm("删除「${p.name}」并切换到其他配置？共享规则库会保留。", { dialog = "" }) {
            val others = config.profiles.filterNot { it.id == p.id }
            dialog = ""
            save(config.copy(active = others.first().id, profiles = others))
        }
        "" -> Unit
        else -> {
            var name by remember { mutableStateOf(when (dialog) { "复制" -> p.name + " 副本"; "改名" -> p.name; else -> "" }) }
            val valid = name.isNotBlank() && config.profiles.none { it.name == name.trim() }
            AlertDialog(onDismissRequest = { dialog = "" }, title = { Text(dialog + "配置集") },
                text = { OutlinedTextField(name, { name = it.take(24) }, label = { Text("不重复的配置名称") }, singleLine = true) },
                confirmButton = { TextButton(enabled = valid, onClick = {
                    val fresh = Profile(name = name.trim(), region = p.region, dualRegion = p.dualRegion)
                    val next = when (dialog) {
                        "改名" -> config.edit(p.copy(name = fresh.name))
                        "复制" -> config.copy(active = fresh.id, profiles = config.profiles + p.copy(id = fresh.id, name = fresh.name))
                        else -> config.copy(active = fresh.id, profiles = config.profiles + fresh)
                    }
                    dialog = ""
                    save(next)
                }) { Text(if (dialog == "改名") "保存" else "保存并切换") } },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } })
        }
    }
}
