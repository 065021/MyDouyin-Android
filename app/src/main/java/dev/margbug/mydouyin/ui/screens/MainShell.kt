package dev.margbug.mydouyin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.cupertino.CupertinoBottomTabBar
import dev.margbug.mydouyin.ui.cupertino.CupertinoSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.CupertinoTabItem
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import dev.margbug.mydouyin.ui.theme.MyDouyinTheme

private enum class RootTab(val title: String) {
    HOME("首页"),
    SEARCH("搜索"),
    HISTORY("历史"),
    MINE("我的")
}

private sealed interface OverlayRoute {
    data object None : OverlayRoute
    data object DouyinLogin : OverlayRoute
    data class HongguoPlayer(val seriesId: String, val episodeIndex: Int) : OverlayRoute
    data class BiliPlayer(val bvid: String, val cid: Long) : OverlayRoute
}

@Composable
fun MainShell(
    repo: CoreRepository,
    settingsStore: SettingsStore
) {
    val coreState by CoreManager.state.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    var activeMode by remember { mutableStateOf(AppMode.DOUYIN) }
    var rootTab by remember { mutableStateOf(RootTab.HOME) }
    var overlay by remember { mutableStateOf<OverlayRoute>(OverlayRoute.None) }
    var pinnedDouyinVideo by remember { mutableStateOf<DyVideo?>(null) }

    BackHandler(enabled = overlay != OverlayRoute.None || rootTab != RootTab.HOME) {
        if (overlay != OverlayRoute.None) {
            overlay = OverlayRoute.None
        } else {
            rootTab = RootTab.HOME
        }
    }

    MyDouyinTheme(themeMode = settings.themeMode, appMode = activeMode) {
        val c = LocalCupertinoColors.current
        Surface(
            color = c.background,
            modifier = Modifier.fillMaxSize()
        ) {
            when (val cs = coreState) {
                is CoreState.Initializing -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(color = c.accent)
                            Text("正在启动 Rust 核心引擎...", color = c.secondaryLabel)
                        }
                    }
                }
                is CoreState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("核心启动失败：${cs.message}", color = c.systemRed)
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
                        OverlayRoute.None -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (rootTab) {
                                        RootTab.HOME -> {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(c.background)
                                                    .statusBarsPadding()
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                                ) {
                                                    CupertinoSegmentedControl(
                                                        items = AppMode.entries,
                                                        selectedIndex = activeMode.ordinal,
                                                        labelOf = { it.label },
                                                        accentOf = { it.accent },
                                                        onSelect = { activeMode = AppMode.entries[it] },
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                    when (activeMode) {
                                                        AppMode.DOUYIN -> DouyinScreen(
                                                            repo = repo,
                                                            settings = settings,
                                                            initialVideo = pinnedDouyinVideo,
                                                            isScreenActive = true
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
                                        RootTab.SEARCH -> SearchScreen(
                                            repo = repo,
                                            onOpenDouyinVideo = { v ->
                                                pinnedDouyinVideo = v
                                                activeMode = AppMode.DOUYIN
                                                rootTab = RootTab.HOME
                                            },
                                            onOpenHongguoSeries = { sid, ep ->
                                                activeMode = AppMode.HONGGUO
                                                overlay = OverlayRoute.HongguoPlayer(sid, ep)
                                            },
                                            onOpenBiliVideo = { bvid, cid ->
                                                activeMode = AppMode.BILI
                                                overlay = OverlayRoute.BiliPlayer(bvid, cid)
                                            }
                                        )
                                        RootTab.HISTORY -> HistoryScreen(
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
                                                        rootTab = RootTab.HOME
                                                    }
                                                }
                                            }
                                        )
                                        RootTab.MINE -> SettingsScreen(
                                            repo = repo,
                                            settingsStore = settingsStore,
                                            settings = settings,
                                            onOpenDouyinLogin = { overlay = OverlayRoute.DouyinLogin }
                                        )
                                    }
                                }

                                CupertinoBottomTabBar(
                                    tabs = listOf(
                                        CupertinoTabItem("首页", Icons.Default.Home),
                                        CupertinoTabItem("搜索", Icons.Default.Search),
                                        CupertinoTabItem("历史", Icons.Default.History),
                                        CupertinoTabItem("我的", Icons.Default.Person)
                                    ),
                                    selectedIndex = rootTab.ordinal,
                                    onSelect = { idx -> rootTab = RootTab.entries[idx] }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
