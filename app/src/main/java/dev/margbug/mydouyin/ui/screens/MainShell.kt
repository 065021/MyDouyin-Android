package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.CoreState
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.SettingsStore
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.ui.cupertino.CupertinoTabItem
import dev.margbug.mydouyin.ui.cupertino.FloatingLiquidGlassBottomBar
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalLiquidGlassEnabled
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.AppSessionState
import dev.margbug.mydouyin.ui.state.DouyinSubTab
import dev.margbug.mydouyin.ui.state.HgTab
import dev.margbug.mydouyin.ui.theme.AppMode
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import dev.margbug.mydouyin.ui.theme.MyDouyinTheme
import kotlinx.coroutines.launch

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
    val sessionState = remember { AppSessionState() }

    var activeMode by remember { mutableStateOf(AppMode.DOUYIN) }
    var rootTab by remember { mutableStateOf(RootTab.HOME) }
    var overlay by remember { mutableStateOf<OverlayRoute>(OverlayRoute.None) }

    var showSubTabBar by remember { mutableStateOf(true) }
    var hasInnerFullScreenOverlay by remember { mutableStateOf(false) }

    var dyRefreshSignal by remember { mutableIntStateOf(0) }
    var hgRefreshSignal by remember { mutableIntStateOf(0) }
    var biliRefreshSignal by remember { mutableIntStateOf(0) }

    val hazeState = remember { HazeState() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    fun openDouyinVideoInFeed(v: DyVideo) {
        val current = sessionState.douyin.feedVideos
        sessionState.douyin.feedVideos = listOf(v) + current.filterNot { it.id == v.id }
        sessionState.douyin.feedPageIndex = 0
        sessionState.douyin.activeTab = DouyinSubTab.RECOMMEND
        sessionState.douyin.selectedGridVideo = null
        sessionState.douyin.activeLiveRoom = null
        activeMode = AppMode.DOUYIN
        rootTab = RootTab.HOME
    }

    BackHandler(enabled = overlay != OverlayRoute.None || rootTab != RootTab.HOME) {
        if (overlay != OverlayRoute.None) {
            overlay = OverlayRoute.None
        } else {
            rootTab = RootTab.HOME
        }
    }

    LaunchedEffect(activeMode, rootTab) {
        if (rootTab != RootTab.HOME || (activeMode != AppMode.DOUYIN && activeMode != AppMode.HONGGUO && activeMode != AppMode.BILI)) {
            hasInnerFullScreenOverlay = false
        }
    }

    MyDouyinTheme(themeMode = settings.themeMode, appMode = activeMode) {
        val c = LocalCupertinoColors.current
        val fullBleedDarkFeed = (activeMode == AppMode.DOUYIN && sessionState.douyin.activeTab == DouyinSubTab.RECOMMEND) ||
            (activeMode == AppMode.HONGGUO && sessionState.hongguo.activeTab == HgTab.DISCOVER)
        val isDarkMediaBackdrop = (rootTab == RootTab.HOME && fullBleedDarkFeed) ||
            overlay != OverlayRoute.None ||
            hasInnerFullScreenOverlay

        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                val lightBars = !c.isDark && !isDarkMediaBackdrop
                controller.isAppearanceLightStatusBars = lightBars
                controller.isAppearanceLightNavigationBars = lightBars
            }
        }

        CompositionLocalProvider(
            LocalHazeState provides hazeState,
            LocalLiquidGlassEnabled provides settings.liquidGlassEnabled,
            LocalOnDarkMedia provides isDarkMediaBackdrop
        ) {
            Surface(
                color = c.background,
                modifier = Modifier.fillMaxSize()
            ) {
                when (val cs = coreState) {
                    is CoreState.Initializing -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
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
                                onPreferredQnChanged = { qn ->
                                    settingsStore.update { it.copy(biliPreferredQn = qn) }
                                },
                                onBack = { overlay = OverlayRoute.None }
                            )
                            OverlayRoute.None -> {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    // Full-bleed edge-to-edge backdrop captured by Haze for OPPO Soft Light refraction
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .hazeSource(state = hazeState)
                                    ) {
                                        when (rootTab) {
                                            RootTab.HOME -> {
                                                when (activeMode) {
                                                    AppMode.DOUYIN -> DouyinScreen(
                                                        repo = repo,
                                                        settings = settings,
                                                        state = sessionState.douyin,
                                                        refreshSignal = dyRefreshSignal,
                                                        isScreenActive = (rootTab == RootTab.HOME && activeMode == AppMode.DOUYIN && overlay == OverlayRoute.None),
                                                        showSubTabs = showSubTabBar,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        }
                                                    )
                                                    AppMode.HONGGUO -> HongguoScreen(
                                                        repo = repo,
                                                        settings = settings,
                                                        state = sessionState.hongguo,
                                                        refreshSignal = hgRefreshSignal,
                                                        isScreenActive = (rootTab == RootTab.HOME && activeMode == AppMode.HONGGUO && overlay == OverlayRoute.None),
                                                        showSubTabs = showSubTabBar,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        },
                                                        onOpenSeries = { sid, ep ->
                                                            overlay = OverlayRoute.HongguoPlayer(sid, ep)
                                                        }
                                                    )
                                                    AppMode.BILI -> BiliScreen(
                                                        repo = repo,
                                                        state = sessionState.bili,
                                                        refreshSignal = biliRefreshSignal,
                                                        showSubTabs = showSubTabBar,
                                                        onFullScreenOverlayChange = { inner ->
                                                            hasInnerFullScreenOverlay = inner
                                                        },
                                                        onOpenVideo = { bvid, cid ->
                                                            overlay = OverlayRoute.BiliPlayer(bvid, cid)
                                                        }
                                                    )
                                                }
                                            }
                                            RootTab.SEARCH -> SearchScreen(
                                                repo = repo,
                                                state = sessionState.search,
                                                onOpenDouyinVideo = ::openDouyinVideoInFeed,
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
                                                state = sessionState.history,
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
                                                            scope.launch {
                                                                val existing = sessionState.douyin.feedVideos.firstOrNull { it.id == item.id }
                                                                val target = existing ?: runCatching { repo.dyVideo(item.id) }.getOrNull()
                                                                if (target != null) {
                                                                    openDouyinVideoInFeed(target)
                                                                } else {
                                                                    activeMode = AppMode.DOUYIN
                                                                    rootTab = RootTab.HOME
                                                                }
                                                            }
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

                                    // Floating Soft-Light Top Mode Bar + Hide/Show Sub-Tab Toggle
                                    AnimatedVisibility(
                                        visible = rootTab == RootTab.HOME && !hasInnerFullScreenOverlay,
                                        enter = fadeIn() + slideInVertically { -it },
                                        exit = fadeOut() + slideOutVertically { -it },
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .fillMaxWidth()
                                    ) {
                                        val arrowRotation by animateFloatAsState(
                                            targetValue = if (showSubTabBar) 0f else 180f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                            label = "subTabToggleRot"
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .statusBarsPadding()
                                                .padding(top = 8.dp, start = 14.dp, end = 14.dp)
                                        ) {
                                            LiquidGlassSegmentedControl(
                                                items = AppMode.entries,
                                                selectedIndex = activeMode.ordinal,
                                                labelOf = { it.label },
                                                accentOf = { it.accent },
                                                onSelect = { activeMode = AppMode.entries[it] },
                                                modifier = Modifier.weight(1f)
                                            )
                                            SoftLightSurface(
                                                shape = CircleShape,
                                                blurRadius = 28.dp,
                                                elevation = 10.dp,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .cupertinoPressScale(0.92f)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        showSubTabBar = !showSubTabBar
                                                    }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowUp,
                                                    contentDescription = if (showSubTabBar) "隐藏子栏" else "展开子栏",
                                                    tint = if (c.isDark || isDarkMediaBackdrop) Color.White else Color(0xFF1C1C1E),
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .align(Alignment.Center)
                                                        .graphicsLayer { rotationZ = arrowRotation }
                                                )
                                            }
                                        }
                                    }

                                    // Floating Soft-Light Bottom Capsule Bar (tap/drag; re-tapping 首页 refreshes active home feed)
                                    AnimatedVisibility(
                                        visible = !hasInnerFullScreenOverlay,
                                        enter = fadeIn() + slideInVertically { it },
                                        exit = fadeOut() + slideOutVertically { it },
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                    ) {
                                        FloatingLiquidGlassBottomBar(
                                            tabs = listOf(
                                                CupertinoTabItem("首页", Icons.Default.Home),
                                                CupertinoTabItem("搜索", Icons.Default.Search),
                                                CupertinoTabItem("历史", Icons.Default.History),
                                                CupertinoTabItem("我的", Icons.Default.Person)
                                            ),
                                            selectedIndex = rootTab.ordinal,
                                            onSelect = { idx -> rootTab = RootTab.entries[idx] },
                                            onReselect = { idx ->
                                                if (RootTab.entries[idx] == RootTab.HOME) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    when (activeMode) {
                                                        AppMode.DOUYIN -> dyRefreshSignal++
                                                        AppMode.HONGGUO -> hgRefreshSignal++
                                                        AppMode.BILI -> biliRefreshSignal++
                                                    }
                                                }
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
