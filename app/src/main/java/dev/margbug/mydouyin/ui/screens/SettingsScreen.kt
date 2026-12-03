package dev.margbug.mydouyin.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.margbug.mydouyin.core.AppLauncher
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.ThemeMode
import dev.margbug.mydouyin.data.model.BiliAccount
import dev.margbug.mydouyin.data.model.DyUser
import dev.margbug.mydouyin.ui.cupertino.CupertinoGroupedSection
import dev.margbug.mydouyin.ui.cupertino.CupertinoListRow
import dev.margbug.mydouyin.ui.cupertino.CupertinoSwitch
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repo: CoreRepository,
    settingsStore: SettingsStore,
    settings: AppSettings,
    onOpenDouyinLogin: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coreState by CoreManager.state.collectAsState()

    var dyLoggedIn by remember { mutableStateOf(false) }
    var dyUser by remember { mutableStateOf<DyUser?>(null) }
    var biliLoggedIn by remember { mutableStateOf(false) }
    var biliAcc by remember { mutableStateOf<BiliAccount?>(null) }
    var showBiliQr by remember { mutableStateOf(false) }

    val dyAppInstalled = remember { AppLauncher.findInstalledDouyinPackage(context) != null }
    val biliAppInstalled = remember { AppLauncher.findInstalledBiliPackage(context) != null }
    val hgAppInstalled = remember { AppLauncher.findInstalledHongguoPackage(context) != null }

    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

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

    Column(
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("我的与设置", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.label)

        CupertinoGroupedSection(
            header = "账号授权（支持唤起手机已安装 App）",
            footer = "若手机已安装哔哩哔哩或抖音客户端，点击登录可直接拉起官方客户端完成快捷授权。"
        ) {
            CupertinoListRow(
                title = "抖音账号",
                subtitle = if (dyLoggedIn) {
                    "已登录：${dyUser?.name ?: "用户"}"
                } else if (dyAppInstalled) {
                    "未登录 · 支持保存二维码并唤起抖音扫一扫"
                } else {
                    "未登录（免登录浏览公开内容）"
                },
                value = if (dyLoggedIn) "切换" else "登录",
                icon = Icons.Default.MusicNote,
                iconBgColor = c.systemRed,
                showChevron = true,
                onClick = onOpenDouyinLogin
            )
            CupertinoListRow(
                title = "哔哩哔哩账号",
                subtitle = if (biliLoggedIn) {
                    "已登录：${biliAcc?.name ?: ""} (Lv${biliAcc?.level ?: 0})"
                } else if (biliAppInstalled) {
                    "未登录 · 检测到 B 站 App，支持一键拉起授权"
                } else {
                    "未登录 · 支持扫码登录"
                },
                value = if (biliLoggedIn) "退出" else "登录",
                icon = Icons.Default.Tv,
                iconBgColor = c.systemBlue,
                showChevron = !biliLoggedIn,
                showDivider = hgAppInstalled,
                onClick = {
                    if (biliLoggedIn) {
                        scope.launch {
                            runCatching { repo.biliLogout() }
                            refreshAccounts()
                        }
                    } else {
                        showBiliQr = true
                    }
                }
            )
            if (hgAppInstalled) {
                CupertinoListRow(
                    title = "红果短剧 App",
                    subtitle = "已检测到本机红果客户端 · 当前内置免登录直连协议",
                    value = "打开",
                    icon = Icons.Default.Movie,
                    iconBgColor = c.systemOrange,
                    showChevron = true,
                    showDivider = false,
                    onClick = { AppLauncher.launchHongguoApp(context) }
                )
            }
        }

        CupertinoGroupedSection(header = "外观与 OPPO 柔光视效") {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("界面风格（ColorOS 柔光视效）", style = MaterialTheme.typography.bodyMedium, color = c.label, fontWeight = FontWeight.Medium)
                LiquidGlassSegmentedControl(
                    items = ThemeMode.entries,
                    selectedIndex = settings.themeMode.ordinal,
                    labelOf = { it.label },
                    onSelect = { idx ->
                        settingsStore.update { it.copy(themeMode = ThemeMode.entries[idx]) }
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
            CupertinoListRow(
                title = "OPPO 柔光实时景深模糊",
                subtitle = "开启实时视频与卡片背景柔光模糊 + 羽化高光边缘",
                icon = Icons.Default.BlurOn,
                iconBgColor = c.systemIndigo,
                showDivider = false,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(liquidGlassEnabled = v) } }
                    )
                }
            )
        }

        CupertinoGroupedSection(
            header = "后台播放与 OPPO 流体云",
            footer = "通过系统 Media3 MediaSession 媒体会话接入 ColorOS 流体云胶囊与锁屏媒体卡片，切出桌面或锁屏时可继续播放音频并切换上下集。"
        ) {
            CupertinoListRow(
                title = "后台继续播放与流体云控制",
                subtitle = if (settings.backgroundPlayEnabled) "已开启 · 退到后台保持播放并显示流体云胶囊" else "未开启 · 退到后台时自动暂停",
                icon = Icons.Default.GraphicEq,
                iconBgColor = c.accent,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.backgroundPlayEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(backgroundPlayEnabled = v) } }
                    )
                }
            )
            CupertinoListRow(
                title = "系统通知与流体云授权",
                subtitle = if (hasNotifPermission) "已授权 · 播放时自动激活系统媒体卡片" else "未授权通知权限，点击立即开启以展示流体云",
                value = if (hasNotifPermission) "管理" else "开启",
                icon = Icons.Default.NotificationsActive,
                iconBgColor = if (hasNotifPermission) c.systemGreen else c.systemOrange,
                showChevron = true,
                showDivider = false,
                onClick = {
                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                }
            )
        }

        CupertinoGroupedSection(
            header = "120Hz 弹幕引擎与播放",
            footer = "采用 VSYNC 零重组渲染与防碰撞分轨算法，高刷屏幕下无卡顿、无重叠。"
        ) {
            CupertinoListRow(
                title = "默认开启弹幕",
                icon = Icons.Default.Subtitles,
                iconBgColor = c.systemIndigo,
                trailing = {
                    CupertinoSwitch(
                        checked = settings.danmakuEnabled,
                        onCheckedChange = { v -> settingsStore.update { it.copy(danmakuEnabled = v) } }
                    )
                }
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("弹幕透明度 ${(settings.danmakuOpacity * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel)
                Slider(
                    value = settings.danmakuOpacity,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuOpacity = v) } },
                    valueRange = 0.25f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = c.label, activeTrackColor = c.systemBlue)
                )
                Text("弹幕字号比例 ${String.format("%.1f", settings.danmakuFontScale)}x", style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel)
                Slider(
                    value = settings.danmakuFontScale,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuFontScale = v) } },
                    valueRange = 0.75f..1.35f,
                    colors = SliderDefaults.colors(thumbColor = c.label, activeTrackColor = c.systemBlue)
                )
                Text("弹幕滚动速度 ${String.format("%.1f", settings.danmakuSpeed)}x", style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel)
                Slider(
                    value = settings.danmakuSpeed,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuSpeed = v) } },
                    valueRange = 0.65f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = c.label, activeTrackColor = c.systemBlue)
                )
                Text("弹幕显示区域 ${(settings.danmakuAreaRatio * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel)
                Slider(
                    value = settings.danmakuAreaRatio,
                    onValueChange = { v -> settingsStore.update { it.copy(danmakuAreaRatio = v) } },
                    valueRange = 0.30f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = c.label, activeTrackColor = c.systemBlue)
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("默认播放倍速", style = MaterialTheme.typography.bodyMedium, color = c.label, fontWeight = FontWeight.Medium)
                val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                val selIdx = speeds.indexOf(settings.defaultSpeed).coerceAtLeast(1)
                LiquidGlassSegmentedControl(
                    items = speeds,
                    selectedIndex = selIdx,
                    labelOf = { "${it}x" },
                    onSelect = { idx ->
                        settingsStore.update { it.copy(defaultSpeed = speeds[idx]) }
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("B站默认清晰度", style = MaterialTheme.typography.bodyMedium, color = c.label, fontWeight = FontWeight.Medium)
                val qnOptions = remember { listOf(32 to "480P", 64 to "720P", 80 to "1080P", 112 to "1080P+") }
                val qnIdx = qnOptions.indexOfFirst { it.first == settings.biliPreferredQn }.coerceAtLeast(2)
                LiquidGlassSegmentedControl(
                    items = qnOptions,
                    selectedIndex = qnIdx,
                    labelOf = { it.second },
                    onSelect = { idx ->
                        settingsStore.update { it.copy(biliPreferredQn = qnOptions[idx].first) }
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        CupertinoGroupedSection(header = "底层内核诊断（跨平台 Rust C-ABI）") {
            val statusStr = when (val s = coreState) {
                is CoreState.Ready -> "127.0.0.1:${s.port} · ${s.engine}"
                is CoreState.Error -> "异常：${s.message}"
                is CoreState.Initializing -> "正在启动..."
            }
            val hgStr = when (val s = coreState) {
                is CoreState.Ready -> if (s.hgReady) "已连接（CENC AES-128-CTR 流式解密就绪）" else "未连接"
                else -> "等待中"
            }
            val versionLabel = remember {
                runCatching {
                    val info = context.packageManager.getPackageInfo(context.packageName, 0)
                    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                    "v${info.versionName.orEmpty()} (build $code)"
                }.getOrDefault("未知版本")
            }
            CupertinoListRow(
                title = "核心引擎",
                subtitle = statusStr,
                icon = Icons.Default.Memory,
                iconBgColor = c.systemGreen
            )
            CupertinoListRow(
                title = "红果协议桥接",
                subtitle = hgStr,
                icon = Icons.Default.Security,
                iconBgColor = c.systemPurple
            )
            CupertinoListRow(
                title = "应用版本",
                subtitle = versionLabel,
                icon = Icons.Default.Info,
                iconBgColor = c.systemBlue,
                showDivider = false
            )
        }

        Spacer(Modifier.navigationBarsPadding().height(104.dp))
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
