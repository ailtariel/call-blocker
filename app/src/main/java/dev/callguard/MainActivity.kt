package dev.callguard

import android.Manifest
import android.app.role.RoleManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

val Ink = Color(0xFF153638)
val Pine = Color(0xFF006B5F)
val Mist = Color(0xFFF1F5F2)
val Muted = Color(0xFF526965)
val Rust = Color(0xFFA44228)
val Lime = Color(0xFFC2F3AC)

class MainActivity : ComponentActivity() {
    private val updater by viewModels<Updates>()
    private val store by lazy { Storage.get(this) }
    private val provider by lazy { PhoneBlock(this) }
    private val roles by lazy { getSystemService(RoleManager::class.java) }
    private var config by mutableStateOf<Config?>(null)
    private var busy by mutableStateOf(false)
    private var held by mutableStateOf(false)
    private var priority by mutableStateOf(false)
    private var contacts by mutableStateOf(false)
    private var historyRevision by mutableIntStateOf(0)
    private var events by mutableStateOf(listOf<Event>())
    private var feeds by mutableStateOf(listOf<Feed>())
    private var hasToken by mutableStateOf(false)
    private var failure by mutableStateOf<String?>(null)
    private val snackbar = SnackbarHostState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.ENABLE_APP_UPDATE) lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { updater.schedule() }
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Pine, background = Mist,
                onBackground = Ink, surface = Color.White, onSurface = Ink, surfaceContainerHigh = Color.White,
                surfaceContainer = Color.White, surfaceContainerLow = Mist, outline = Muted,
                secondaryContainer = Color(0xFFD4F0E3), onSecondaryContainer = Pine)) {
                Home()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        held = roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
            roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        priority = getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter ==
            android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        historyRevision++
        contacts = contactsGranted()
        if (!busy) runTask {}
    }

    private fun runTask(success: String? = null, action: () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                val next = withContext(Dispatchers.IO) {
                    action()
                    Snapshot(store.config(), store.events(), listOf(store.feed("file"), store.feed("pb")), provider.configured)
                }
                config = next.config
                events = next.events
                feeds = next.feeds
                hasToken = next.configured
                if (success != null) launch { snackbar.showSnackbar(success) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("call blocker", "Operation failed: ${e.javaClass.simpleName}")
                failure = when (e) {
                    is ProviderError, is IllegalArgumentException, is IllegalStateException -> e.message ?: "操作未完成"
                    is IOException -> "无法读取文件或下载数据，请检查文件和网络连接"
                    is SecurityException -> "无权读取所选文件，请重新选择"
                    is java.security.GeneralSecurityException -> "令牌无法解密，请重新配置"
                    else -> "未能读写本地数据，请检查可用存储空间"
                }
            } finally { busy = false }
        }
    }

    private data class Snapshot(val config: Config, val events: List<Event>, val feeds: List<Feed>, val configured: Boolean)

    private fun save(next: Config) = runTask { store.save(next) }

    private fun changeList(change: ListChange, allow: Boolean) {
        val label = if (allow) "白名单" else "黑名单"
        val message = if (change.added) "已加入$label" else "已从${label}移出"
        runTask(message) { store.save(change.next) }
    }

    @Composable private fun Home() {
        var page by remember { mutableIntStateOf(0) }
        val updates = if (BuildConfig.ENABLE_APP_UPDATE) updater else null
        val tabs = buildList {
            addAll(listOf("防护", "规则库", "识别", "记录"))
            if (updates != null) add(getString(R.string.update_about))
        }
        val role = rememberLauncherForActivityResult(StartActivityForResult()) {
            held = roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        }
        val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            contacts = granted
            if (granted) config?.let { save(it.edit(it.current.copy(contacts = false))) }
            else failure = "未获通讯录权限，联系人仍由系统直接放行。可在应用权限中开启通讯录。"
        }
        val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) runTask("本地号码库已更新") {
                val input = contentResolver.openInputStream(uri) ?: throw IOException()
                input.use { store.importFile(it) }
            }
        }
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
            Surface(color = Color.White) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp, 10.dp)) {
                    tabs.forEachIndexed { i, title ->
                        val selected = page == i
                        Box(Modifier.weight(1f).background(if (selected) Ink else Color.Transparent, RoundedCornerShape(20.dp))
                            .clickable { if (i == 3) runTask {}; page = i }.height(46.dp), contentAlignment = Alignment.Center) {
                            if (i == 4 && updates?.pending != null) {
                                Badge(Modifier.align(Alignment.TopEnd).padding(8.dp))
                            }
                            Text(title, color = if (selected) Lime else Muted, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(Modifier.fillMaxWidth().padding(20.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (page == 0) getString(R.string.app_name) else tabs[page], fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(when { !held -> "○  未启用筛选"; priority -> "●  优先勿扰 · 系统处理"; else -> "●  筛选服务已启用" }, fontSize = 13.sp,
                        color = if (held) Pine else Rust)
                }

                val state = config
                if (state != null) key(page) {
                    if (page == 3) History(state, events, historyRevision,
                        { historyRevision++; runTask {} }, { runTask { store.clearEvents() } }, ::changeList)
                    else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp, 4.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (page) {
                            0 -> Dashboard(state, held, contacts, {
                                if (roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING))
                                    role.launch(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                                else failure = "系统未提供来电筛选角色"
                            }, { permission.launch(Manifest.permission.READ_CONTACTS) }, ::save)
                            1 -> Libraries(state, ::save)
                            2 -> Sources(state, feeds, hasToken, ::save,
                                { picker.launch(arrayOf("*/*")) },
                                { token -> runTask("令牌设置已更新") {
                                    if (token.isEmpty()) store.save(state.copy(profiles = state.profiles.map { it.copy(online = false) }))
                                    provider.saveToken(token)
                                } },
                                { runTask("PhoneBlock 同步完成") { provider.sync() } },
                                { runTask("已清除导入库") { store.update("file", true) { 0L } } })
                            4 -> updates?.let { About(it) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
            if (busy) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                })
                var show by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(250)
                    show = true
                }
                if (show) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                    CircularProgressIndicator(color = Lime)
                }
            }
        }
        if (updates != null && !busy && failure == null) UpdatePrompt(updates)
        failure?.let {
            AlertDialog(onDismissRequest = { failure = null }, title = { Text("操作未完成") },
                text = { Text(it) }, confirmButton = { TextButton(onClick = { failure = null }) { Text("知道了") } })
        }
    }
}
