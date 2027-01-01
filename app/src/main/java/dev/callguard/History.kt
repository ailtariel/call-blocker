package dev.callguard

import android.Manifest
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun History(config: Config, events: List<Event>, revision: Int, refresh: () -> Unit,
                        clear: () -> Unit, change: (ListChange, Boolean) -> Unit) {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) {
        denied = !it
        refresh()
    }
    val granted = remember(revision) { context.canReadCalls() }
    var local by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var pending by remember(config) { mutableStateOf<Pair<ListChange, Boolean>?>(null) }
    val white = remember(config) { HistoryRules(config, true) }
    val black = remember(config) { HistoryRules(config, false) }
    val showSystem = granted && !local
    var system by remember(showSystem, revision) { mutableStateOf<List<Event>?>(null) }
    var failed by remember(showSystem, revision) { mutableStateOf(false) }
    LaunchedEffect(showSystem, revision) {
        if (showSystem) {
            try {
                system = withContext(Dispatchers.IO) { context.incomingCalls() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                failed = true
            }
        }
    }

    val rows = if (showSystem) system.orEmpty() else events
    key(showSystem) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if (granted) Choices(listOf("系统来电", "筛选记录"), if (local) 1 else 0) { local = it == 1 }
                            else Title("筛选记录")
                        }
                        TextButton(onClick = refresh) { Text("刷新") }
                    }
                    if (!granted) {
                        Note("授权后可查看手机保留的全部来电，包括安装前的记录。仅在本机读取。")
                        if (denied) Note("未获通话记录权限。若系统限制授权，仍可使用下方筛选记录。", true)
                        if (denied) OutlinedButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:${context.packageName}".toUri()))
                        }) { Text("查看应用权限") }
                        else Button(onClick = { permission.launch(Manifest.permission.READ_CALL_LOG) }) {
                            Text("读取系统来电")
                        }
                    }
                    if (showSystem) Note("手机保留的全部来电 · ${rows.size} 条")
                    else {
                        Note("本机最近 100 条筛选结果。旧版仅保存尾号。")
                        if (events.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("清空筛选记录", color = Rust) }
                    }
                    Note("「${config.current.name}」· 点名单加入，再点移出。切换时移除另一名单中的精确号码。通配符和联系人例外仍生效。")
                }
            }
            if (rows.isEmpty()) item {
                Panel {
                    when {
                        failed -> Note("无法读取系统来电，请检查通话记录权限，或切换到筛选记录。", true)
                        showSystem && system == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> Note(if (showSystem) "系统未返回来电记录" else "暂无筛选记录")
                    }
                }
            }
            items(rows) { event ->
                HistoryItem(event, showSystem, config.current, white, black) { number, allow ->
                    val result = config.toggleNumber(number, allow)
                    if (result.affected.isEmpty()) change(result, allow)
                    else pending = result to allow
                }
            }
        }
    }
    if (confirm) Confirm("仅清空本机筛选记录？系统通话记录将保留。", { confirm = false }) {
        confirm = false
        clear()
    }
    pending?.let { (result, allow) ->
        Confirm("共享规则库变更也会影响「${result.affected.joinToString("、")}」。继续修改？", { pending = null }) {
            pending = null
            change(result, allow)
        }
    }
}

@Composable private fun HistoryItem(event: Event, system: Boolean, profile: Profile, white: HistoryRules,
                                    black: HistoryRules, toggle: (String, Boolean) -> Unit) {
    val raw = event.number
    val numbers = remember(raw, profile.region, profile.dualRegion) {
        if (raw == null) emptyList() else profile.callerNumbers(raw)
    }
    var selection by remember(event, numbers) { mutableIntStateOf(if (numbers.size == 1) 0 else -1) }
    val number = numbers.getOrNull(selection)
    Panel {
        if (raw != null) Title(raw) else if (system) Title("隐藏或未知号码")
        Note(stamp(event.time) + "  ·  " + event.message)
        if (numbers.size > 1) {
            Note("请选择此号码的归属", true)
            Choices(numbers, selection) { selection = it }
        } else if (raw != null && number == null) Note("短号或无法识别的号码，未启用名单操作")
        else if (number != null && number != raw) Note("名单号码  $number")
        if (number != null) {
            val wildcard = remember(white, black, number) {
                white.matchingWildcard(number)?.let { "白名单通配符匹配  $it" }
                    ?: black.matchingWildcard(number)?.let { "黑名单通配符匹配  $it" }
            }
            if (wildcard != null) Note(wildcard)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (allow in listOf(false, true)) {
                    val selected = number in if (allow) white else black
                    val label = if (allow) "白名单" else "黑名单"
                    FilterChip(selected = selected, onClick = { toggle(number, allow) },
                        label = { Text(if (selected) "✓ 已在$label" else "＋ $label") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (allow) Lime else Rust,
                            selectedLabelColor = if (allow) Ink else androidx.compose.ui.graphics.Color.White))
                }
            }
        }
    }
}
