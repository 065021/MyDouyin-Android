package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.ThemeMode
import dev.margbug.mydouyin.data.model.BiliAccount
import dev.margbug.mydouyin.data.model.DyUser
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repo: CoreRepository,
    settingsStore: SettingsStore,
    settings: AppSettings,
    onOpenDouyinLogin: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val coreState by CoreManager.state.collectAsState()

    var dyLoggedIn by remember { mutableStateOf(false) }
    var dyUser by remember { mutableStateOf<DyUser?>(null) }
    var biliLoggedIn by remember { mutableStateOf(false) }
    var biliAcc by remember { mutableStateOf<BiliAccount?>(null) }
    var showBiliQr by remember { mutableStateOf(false) }

    fun refreshAccounts() {
        scope.launch {
            runCatching { repo.dySelf() }.onSuccess {
                dyLoggedIn = it.loggedIn
                dyUser = it.user
            }
            runCatching { repo.biliAuthStatus() }.onSuccess {
                biliLoggedIn = it.loggedIn
                biliAcc = it.account
            }
        }
    }

    LaunchedEffect(Unit) { refreshAccounts() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置与账号") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text("外观主题", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { settingsStore.update { it.copy(themeMode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }

            HorizontalDivider()
            Text("播放与弹幕", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("默认开启弹幕")
                Switch(
                    checked = settings.danmakuEnabled,
                    onCheckedChange = { v -> settingsStore.update { it.copy(danmakuEnabled = v) } }
                )
            }

            Column {
                Text("弹幕透明度 (${(settings.danmakuOpacity * 100).toInt()}%)")
                Slider(
                    value = settings.danmakuOpacity,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuOpacity = v) } },
                    valueRange = 0.2f..1.0f
                )
            }

            Text("默认倍速")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                    FilterChip(
                        selected = settings.defaultSpeed == sp,
                        onClick = { settingsStore.update { it.copy(defaultSpeed = sp) } },
                        label = { Text("${sp}x") }
                    )
                }
            }

            HorizontalDivider()
            Text("账号管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("抖音账号", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (dyLoggedIn) "已登录：${dyUser?.name ?: "用户"}" else "未登录（免登录浏览公开内容）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onOpenDouyinLogin) {
                        Text(if (dyLoggedIn) "切换" else "登录")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("哔哩哔哩账号", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (biliLoggedIn) "已登录：${biliAcc?.name ?: ""} (Lv${biliAcc?.level ?: 0})" else "未登录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (biliLoggedIn) {
                        TextButton(onClick = {
                            scope.launch {
                                runCatching { repo.biliLogout() }
                                refreshAccounts()
                            }
                        }) { Text("退出") }
                    } else {
                        TextButton(onClick = { showBiliQr = true }) { Text("扫码登录") }
                    }
                }
            }

            HorizontalDivider()
            Text("Go 原生核心诊断", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val statusStr = when (val s = coreState) {
                is CoreState.Ready -> "运行中 · 127.0.0.1:${s.port} (CENC/DASH/FLV 媒体代理已就绪)"
                is CoreState.Error -> "异常：${s.message}"
                is CoreState.Initializing -> "正在初始化..."
            }
            Text(statusStr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (showBiliQr) {
        BiliQrLoginDialog(
            repo = repo,
            onSuccess = {
                showBiliQr = false
                refreshAccounts()
            },
            onDismiss = { showBiliQr = false }
        )
    }
}
