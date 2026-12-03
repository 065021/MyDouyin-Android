package dev.margbug.mydouyin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.MyDouyinTheme

private sealed interface OverlayRoute {
    data object None : OverlayRoute
    data object DouyinLogin : OverlayRoute
    data class HongguoPlayer(val seriesId: String, val episodeIndex: Int) : OverlayRoute
    data class BiliPlayer(val bvid: String, val cid: Long) : OverlayRoute
    data object Search : OverlayRoute
    data object History : OverlayRoute
    data object Settings : OverlayRoute
}

@Composable
fun MainShell(
    repo: CoreRepository,
    settingsStore: SettingsStore
) {
    val coreState by CoreManager.state.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    var activeMode by remember { mutableStateOf(AppMode.DOUYIN) }
    var overlay by remember { mutableStateOf<OverlayRoute>(OverlayRoute.None) }
    var pinnedDouyinVideo by remember { mutableStateOf<DyVideo?>(null) }

    BackHandler(enabled = overlay != OverlayRoute.None) {
        overlay = OverlayRoute.None
    }

    MyDouyinTheme(themeMode = settings.themeMode, appMode = activeMode) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            when (val cs = coreState) {
                is CoreState.Initializing -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text("正在启动 Go 原生协议与媒体核心...")
                        }
                    }
                }
                is CoreState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("核心启动失败：${cs.message}", color = MaterialTheme.colorScheme.error)
                    }
                }
                is CoreState.Ready -> {
                    when (val ov = overlay) {
                        OverlayRoute.DouyinLogin -> DouyinLoginScreen(
                            repo = repo,
                            onLoginSuccess = { overlay = OverlayRoute.None },
                            onBack = { overlay = OverlayRoute.None }
                        )
                        is OverlayRoute.HongguoPlayer -> HongguoPlayerScreen(
                            repo = repo,
                            settings = settings,
                            seriesId = ov.seriesId,
                            initialEpisodeIndex = ov.episodeIndex,
                            onBack = { overlay = OverlayRoute.None }
                        )
                        is OverlayRoute.BiliPlayer -> BiliPlayerScreen(
                            repo = repo,
                            settings = settings,
                            initialBvid = ov.bvid,
                            initialCid = ov.cid,
                            onOpenVideo = { bvid, cid -> overlay = OverlayRoute.BiliPlayer(bvid, cid) },
                            onBack = { overlay = OverlayRoute.None }
                        )
                        OverlayRoute.Search -> SearchScreen(
                            repo = repo,
                            onOpenDouyinVideo = { v ->
                                pinnedDouyinVideo = v
                                activeMode = AppMode.DOUYIN
                                overlay = OverlayRoute.None
                            },
                            onOpenHongguoSeries = { sid, ep ->
                                activeMode = AppMode.HONGGUO
                                overlay = OverlayRoute.HongguoPlayer(sid, ep)
                            },
                            onOpenBiliVideo = { bvid, cid ->
                                activeMode = AppMode.BILI
                                overlay = OverlayRoute.BiliPlayer(bvid, cid)
                            },
                            onBack = { overlay = OverlayRoute.None }
                        )
                        OverlayRoute.History -> HistoryScreen(
                            repo = repo,
                            onOpenItem = { item ->
                                when (item.src) {
                                    "hongguo" -> {
                                        activeMode = AppMode.HONGGUO
                                        overlay = OverlayRoute.HongguoPlayer(item.id, item.ep.coerceAtLeast(1))
                                    }
                                    "bili" -> {
                                        activeMode = AppMode.BILI
                                        overlay = OverlayRoute.BiliPlayer(item.id, item.cid)
                                    }
                                    else -> {
                                        activeMode = AppMode.DOUYIN
                                        overlay = OverlayRoute.None
                                    }
                                }
                            },
                            onBack = { overlay = OverlayRoute.None }
                        )
                        OverlayRoute.Settings -> SettingsScreen(
                            repo = repo,
                            settingsStore = settingsStore,
                            settings = settings,
                            onOpenDouyinLogin = { overlay = OverlayRoute.DouyinLogin },
                            onBack = { overlay = OverlayRoute.None }
                        )
                        OverlayRoute.None -> {
                            Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                                TopModeBar(
                                    activeMode = activeMode,
                                    onSelectMode = { activeMode = it },
                                    onSearch = { overlay = OverlayRoute.Search },
                                    onHistory = { overlay = OverlayRoute.History },
                                    onSettings = { overlay = OverlayRoute.Settings }
                                )
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (activeMode) {
                                        AppMode.DOUYIN -> DouyinScreen(
                                            repo = repo,
                                            settings = settings,
                                            initialVideo = pinnedDouyinVideo,
                                            onOpenLogin = { overlay = OverlayRoute.DouyinLogin }
                                        )
                                        AppMode.HONGGUO -> HongguoScreen(
                                            repo = repo,
                                            onOpenSeries = { sid, ep ->
                                                overlay = OverlayRoute.HongguoPlayer(sid, ep)
                                            }
                                        )
                                        AppMode.BILI -> BiliScreen(
                                            repo = repo,
                                            onOpenVideo = { bvid, cid ->
                                                overlay = OverlayRoute.BiliPlayer(bvid, cid)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopModeBar(
    activeMode: AppMode,
    onSelectMode: (AppMode) -> Unit,
    onSearch: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(4.dp)
        ) {
            AppMode.entries.forEach { mode ->
                val selected = mode == activeMode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) mode.accent else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onSelectMode(mode) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSearch, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Search, contentDescription = "搜索")
            }
            IconButton(onClick = onHistory, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.History, contentDescription = "历史")
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Settings, contentDescription = "设置")
            }
        }
    }
}
