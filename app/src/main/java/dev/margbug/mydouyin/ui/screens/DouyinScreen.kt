package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.core.DouyinWebBridge
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DanmakuItem
import dev.margbug.mydouyin.data.model.DyQuality
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.data.model.HubHistoryItem
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.DouyinSessionState
import dev.margbug.mydouyin.ui.state.DouyinSubTab
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

@Composable
fun DouyinScreen(
    repo: CoreRepository,
    settings: AppSettings,
    state: DouyinSessionState,
    refreshSignal: Int = 0,
    isScreenActive: Boolean = true,
    showSubTabs: Boolean = true,
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var widescreenActive by remember { mutableStateOf(false) }

    fun loadMoreFeed(reset: Boolean = false) {
        if (state.feedLoading) return
        scope.launch {
            state.feedLoading = true
            state.feedError = null
            runCatching { repo.dyFeed() }
                .onSuccess { items ->
                    if (reset) {
                        state.feedVideos = items
                        state.feedPageIndex = 0
                    } else {
                        val existingIds = state.feedVideos.mapTo(HashSet()) { it.id }
                        state.feedVideos = state.feedVideos + items.filter { it.id !in existingIds }
                    }
                }
                .onFailure { state.feedError = it.message }
            state.feedLoading = false
        }
    }

    fun loadPicks(tab: Int, reset: Boolean) {
        scope.launch {
            state.picksLoading = true
            runCatching { repo.dyPicks(tab, reset = reset) }
                .onSuccess { res ->
                    if (res.tabs.isNotEmpty()) state.picksTabs = res.tabs
                    if (reset) {
                        state.picksVideos = res.items
                        state.loadedPicksTab = tab
                        state.picksGridState.scrollToItem(0)
                    } else {
                        val seen = state.picksVideos.mapTo(HashSet()) { it.id }
                        state.picksVideos = state.picksVideos + res.items.filter { it.id !in seen }
                    }
                }
            state.picksLoading = false
        }
    }

    fun loadLive(reset: Boolean) {
        if (state.liveLoading && !reset) return
        scope.launch {
            state.liveLoading = true
            state.liveError = null
            runCatching { repo.dyLiveList(reset = reset) }
                .onSuccess { list ->
                    if (reset) {
                        state.liveRooms = list
                        state.liveGridState.scrollToItem(0)
                    } else {
                        val seen = state.liveRooms.mapTo(HashSet()) { it.id }
                        state.liveRooms = state.liveRooms + list.filter { it.id !in seen }
                    }
                    state.liveLoaded = true
                }
                .onFailure { state.liveError = it.message }
            state.liveLoading = false
        }
    }

    LaunchedEffect(state.liveGridState, state.liveRooms.size, state.activeTab) {
        if (state.activeTab == DouyinSubTab.LIVE && state.liveRooms.isNotEmpty()) {
            snapshotFlow { state.liveGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastIdx ->
                    if (lastIdx >= state.liveRooms.size - 4 && !state.liveLoading) {
                        loadLive(reset = false)
                    }
                }
        }
    }

    LaunchedEffect(Unit) {
        if (state.feedVideos.isEmpty()) loadMoreFeed(reset = false)
    }

    LaunchedEffect(state.activeTab, state.selectedPicksTab) {
        if (state.activeTab == DouyinSubTab.PICKS &&
            (state.picksVideos.isEmpty() || state.loadedPicksTab != state.selectedPicksTab)
        ) {
            loadPicks(state.selectedPicksTab, reset = true)
        } else if (state.activeTab == DouyinSubTab.LIVE && !state.liveLoaded) {
            loadLive(reset = true)
        }
    }

    LaunchedEffect(refreshSignal) {
        if (refreshSignal > state.lastRefreshSignal) {
            state.lastRefreshSignal = refreshSignal
            when (state.activeTab) {
                DouyinSubTab.RECOMMEND -> {
                    state.savedPositions.clear()
                    state.feedVideos = emptyList()
                    state.feedPageIndex = 0
                    loadMoreFeed(reset = true)
                }
                DouyinSubTab.PICKS -> {
                    state.picksVideos = emptyList()
                    loadPicks(state.selectedPicksTab, reset = true)
                }
                DouyinSubTab.LIVE -> {
                    state.liveRooms = emptyList()
                    loadLive(reset = true)
                }
            }
        }
    }

    LaunchedEffect(state.selectedGridVideo, state.activeLiveRoom, widescreenActive) {
        onFullScreenOverlayChange(state.selectedGridVideo != null || state.activeLiveRoom != null || widescreenActive)
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    state.selectedGridVideo?.let { video ->
        DouyinFullScreenSinglePlayer(
            repo = repo,
            settings = settings,
            video = video,
            onClose = { state.selectedGridVideo = null }
        )
        return
    }

    state.activeLiveRoom?.let { room ->
        DouyinLivePlayerOverlay(
            repo = repo,
            room = room,
            onClose = { state.activeLiveRoom = null }
        )
        return
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gridTopPad by animateDpAsState(
        targetValue = statusTop + if (showSubTabs) 106.dp else 60.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "dyGridTopPad"
    )
    val floatingBottomPad = navBottom + 100.dp

    Box(modifier = modifier.fillMaxSize()) {
        when (state.activeTab) {
            DouyinSubTab.RECOMMEND -> {
                DouyinFeedPager(
                    repo = repo,
                    settings = settings,
                    state = state,
                    isScreenActive = isScreenActive,
                    onNeedMore = { loadMoreFeed(reset = false) },
                    onRefresh = {
                        state.feedVideos = emptyList()
                        loadMoreFeed(reset = true)
                    },
                    onWidescreenChange = { ws -> widescreenActive = ws }
                )
            }
            DouyinSubTab.PICKS -> {
                Column(modifier = Modifier.fillMaxSize().background(c.background).padding(top = gridTopPad)) {
                    if (state.picksTabs.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            items(state.picksTabs, key = { it.id }) { tab ->
                                val sel = state.selectedPicksTab == tab.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (sel) c.accent else c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
                                        .clickable {
                                            state.selectedPicksTab = tab.id
                                            state.picksVideos = emptyList()
                                            state.loadedPicksTab = -1
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = tab.name,
                                        color = if (sel) Color.White else c.label,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                    if (state.picksLoading && state.picksVideos.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyVerticalGrid(
                            state = state.picksGridState,
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.picksVideos, key = { it.id }) { item ->
                                DouyinVideoCard(item = item, onClick = { state.selectedGridVideo = item })
                            }
                            if (state.picksVideos.isNotEmpty()) {
                                item {
                                    Button(
                                        onClick = { loadPicks(state.selectedPicksTab, reset = false) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = c.cardBackground, contentColor = c.systemBlue),
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("加载更多") }
                                }
                            }
                        }
                    }
                }
            }
            DouyinSubTab.LIVE -> {
                Box(modifier = Modifier.fillMaxSize().background(c.background)) {
                    when {
                        state.liveLoading && state.liveRooms.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = c.accent)
                            }
                        }
                        state.liveError != null && state.liveRooms.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp)
                            ) {
                                Text(
                                    text = state.liveError ?: "直播列表加载失败",
                                    color = c.secondaryLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    onClick = { loadLive(reset = true) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("重试") }
                            }
                        }
                        state.liveRooms.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.align(Alignment.Center).padding(24.dp)
                            ) {
                                Text(
                                    text = "暂无推荐直播间",
                                    color = c.secondaryLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    onClick = { loadLive(reset = true) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                                ) { Text("刷新直播") }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                state = state.liveGridState,
                                columns = GridCells.Fixed(2),
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = gridTopPad, bottom = floatingBottomPad),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(state.liveRooms, key = { it.id }) { room ->
                                    DouyinVideoCard(
                                        item = room,
                                        badge = "LIVE ${room.live?.viewers.orEmpty()}".trim(),
                                        onClick = { state.activeLiveRoom = room }
                                    )
                                }
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                    ) {
                                        if (state.liveLoading) {
                                            CircularProgressIndicator(color = c.accent, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                        } else {
                                            TextButton(onClick = { loadLive(reset = false) }) {
                                                Text("加载更多直播", color = c.systemBlue)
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

        AnimatedVisibility(
            visible = showSubTabs && !widescreenActive,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            LiquidGlassSegmentedControl(
                items = DouyinSubTab.entries,
                selectedIndex = state.activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { state.activeTab = DouyinSubTab.entries[it] },
                height = 36.dp,
                modifier = Modifier.width(224.dp)
            )
        }
    }
}

@Composable
private fun DouyinFeedPager(
    repo: CoreRepository,
    settings: AppSettings,
    state: DouyinSessionState,
    isScreenActive: Boolean,
    onNeedMore: () -> Unit,
    onRefresh: () -> Unit,
    onWidescreenChange: (Boolean) -> Unit
) {
    val c = LocalCupertinoColors.current
    val videos = state.feedVideos
    if (videos.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            when {
                state.feedLoading -> CircularProgressIndicator(color = c.accent)
                state.feedError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.feedError ?: "", color = Color.White, modifier = Modifier.padding(16.dp))
                    Button(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                    ) { Text("重试") }
                }
                else -> Button(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                ) { Text("加载推荐视频") }
            }
        }
        return
    }

    val safeInitPage = state.feedPageIndex.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = safeInitPage, pageCount = { videos.size })
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? Activity
    var widescreenMode by remember { mutableStateOf(false) }

    fun setWidescreen(enabled: Boolean) {
        widescreenMode = enabled
        onWidescreenChange(enabled)
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = widescreenMode) {
        setWidescreen(false)
    }

    DisposableEffect(Unit) {
        onDispose {
            if (widescreenMode) {
                onWidescreenChange(false)
                activity?.let { act ->
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(act.window, act.window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, videos.size) {
        state.feedPageIndex = pagerState.currentPage
        if (pagerState.currentPage >= videos.size - 2) {
            onNeedMore()
        }
    }

    LaunchedEffect(state.feedPageIndex) {
        if (state.feedPageIndex != pagerState.currentPage && state.feedPageIndex in videos.indices) {
            pagerState.scrollToPage(state.feedPageIndex)
        }
    }

    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize().background(Color.Black)
    ) { page ->
        val vid = videos[page]
        DouyinVideoPage(
            repo = repo,
            settings = settings,
            video = vid,
            isActive = isScreenActive && pagerState.currentPage == page,
            hasFloatingBottomBar = true,
            savedPositionMs = state.savedPositions[vid.id] ?: 0L,
            onSavePosition = { ms -> state.savedPositions[vid.id] = ms },
            onSkipNext = if (page < videos.lastIndex) {
                { scope.launch { pagerState.animateScrollToPage(page + 1) } }
            } else null,
            onSkipPrevious = if (page > 0) {
                { scope.launch { pagerState.animateScrollToPage(page - 1) } }
            } else null,
            externalWidescreenMode = widescreenMode,
            onExternalSetWidescreen = { setWidescreen(it) }
        )
    }
}

@Composable
private fun DouyinVideoPage(
    repo: CoreRepository,
    settings: AppSettings,
    video: DyVideo,
    isActive: Boolean,
    hasFloatingBottomBar: Boolean = false,
    savedPositionMs: Long = 0L,
    onSavePosition: (Long) -> Unit = {},
    onSkipNext: (() -> Unit)? = null,
    onSkipPrevious: (() -> Unit)? = null,
    onWidescreenChange: (Boolean) -> Unit = {},
    externalWidescreenMode: Boolean? = null,
    onExternalSetWidescreen: ((Boolean) -> Unit)? = null
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val activity = context as? Activity
    val haptic = LocalHapticFeedback.current
    val clock = remember(video.id) { PlaybackClock() }
    var proxyUrl by remember(video.id) { mutableStateOf<String?>(null) }
    var routeId by remember(video.id) { mutableStateOf("") }
    var isPlaying by remember(video.id) { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var longPressBoosting by remember(video.id) { mutableStateOf(false) }
    var showSpeedPicker by remember(video.id) { mutableStateOf(false) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var danmakuList by remember(video.id) { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var posMs by remember(video.id) { mutableLongStateOf(savedPositionMs) }
    val initialResumeMs = remember(video.id) { savedPositionMs }
    var durMs by remember(video.id) { mutableLongStateOf(video.durationMs) }
    var seekToMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var videoWidth by remember(video.id) { mutableIntStateOf(video.width) }
    var videoHeight by remember(video.id) { mutableIntStateOf(video.height) }
    val isManagedWidescreen = externalWidescreenMode != null && onExternalSetWidescreen != null
    var localWidescreenMode by remember(video.id) { mutableStateOf(false) }
    val widescreenMode = externalWidescreenMode ?: localWidescreenMode
    var showControls by remember(video.id) { mutableStateOf(true) }
    var menuExpanded by remember(video.id) { mutableStateOf(false) }
    var showComments by remember(video.id) { mutableStateOf(false) }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var localLiked by remember(video.id) { mutableStateOf(false) }

    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (longPressBoosting) boostSpeed else speed
    val isWidescreenVideo = videoWidth > 0 && videoHeight > 0 && (videoWidth.toFloat() / videoHeight.toFloat()) > 1.15f

    fun setWidescreen(enabled: Boolean) {
        if (isManagedWidescreen) {
            onExternalSetWidescreen?.invoke(enabled)
            return
        }
        localWidescreenMode = enabled
        onWidescreenChange(enabled)
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = !isManagedWidescreen && localWidescreenMode) {
        setWidescreen(false)
    }

    LaunchedEffect(showComments) {
        if (showComments) {
            DouyinWebBridge.warm(context)
        }
    }

    DisposableEffect(video.id) {
        onDispose {
            if (!isManagedWidescreen && localWidescreenMode) {
                onWidescreenChange(false)
                activity?.let { act ->
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    WindowCompat.getInsetsController(act.window, act.window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(isActive, video.id) {
        if (isActive && proxyUrl == null && !video.isAlbum && (video.isLive || video.playUrl.isNotBlank())) {
            playError = null
            val playTask = if (video.isLive) {
                val webRid = video.live?.webRid.orEmpty()
                val hlsFallback = video.live?.hls.orEmpty().ifBlank { video.playUrl }
                runCatching {
                    val res = repo.dyLivePlay(webRid, hlsFallback)
                    res.routeId to res.proxyUrl
                }
            } else {
                runCatching {
                    val res = repo.dyPlay(video.playUrl, vod = true)
                    res.routeId to res.proxyUrl
                }
            }
            playTask
                .onSuccess { (rid, url) ->
                    routeId = rid
                    proxyUrl = url
                    repo.saveHistory(
                        HubHistoryItem(
                            src = "douyin",
                            id = video.id,
                            title = video.desc.ifBlank { video.author },
                            author = video.author,
                            cover = video.cover.ifBlank { video.poster },
                            durMs = video.durationMs
                        )
                    )
                }
                .onFailure { playError = it.message }
        }
        if (isActive && danmakuList.isEmpty() && !video.isAlbum && !video.isLive) {
            runCatching { repo.dyDanmaku(video.id, video.durationMs.coerceAtLeast(30_000L)) }
                .onSuccess { danmakuList = it }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(video.id, widescreenMode) {
                detectTapGestures(
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            longPressBoosting = false
                        }
                    },
                    onTap = {
                        showControls = !showControls
                        if (!showControls) menuExpanded = false
                    },
                    onDoubleTap = {
                        isPlaying = !isPlaying
                    },
                    onLongPress = {
                        if (!video.isAlbum) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressBoosting = true
                        }
                    }
                )
            }
    ) {
        if (video.isAlbum && video.album != null) {
            val photos = video.album.photos
            val hState = rememberPagerState(pageCount = { photos.size.coerceAtLeast(1) })
            HorizontalPager(state = hState, modifier = Modifier.fillMaxSize()) { idx ->
                val p = photos[idx]
                AsyncImage(
                    model = CoreManager.imageUrl("dy", p.url.ifBlank { p.fallbackUrl }),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isActive && video.album.musicUrl.isNotBlank()) {
                LaunchedEffect(video.album.musicUrl) {
                    if (proxyUrl == null) {
                        runCatching { repo.dyPlay(video.album.musicUrl, vod = true) }
                            .onSuccess {
                                routeId = it.routeId
                                proxyUrl = it.proxyUrl
                            }
                    }
                }
                val trackMeta = remember(video.id) {
                    MediaTrackMeta(
                        id = video.id,
                        title = video.desc.ifBlank { "@${video.author}" },
                        artist = "@${video.author}",
                        sourceLabel = "抖音 · 图文配乐",
                        artworkUrl = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }).orEmpty()
                    )
                }
                if (proxyUrl != null) {
                    ExoVideoPlayer(
                        url = proxyUrl,
                        isActive = isActive,
                        isPlayingRequested = isPlaying,
                        speed = effectiveSpeed,
                        playbackClock = clock,
                        mediaMeta = trackMeta,
                        onIsPlayingChanged = { playing -> isPlaying = playing },
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        modifier = Modifier.size(1.dp)
                    )
                }
            }
        } else {
            val trackMeta = remember(video.id) {
                MediaTrackMeta(
                    id = video.id,
                    title = video.desc.ifBlank { "@${video.author}" },
                    artist = "@${video.author}",
                    sourceLabel = "抖音",
                    artworkUrl = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }).orEmpty()
                )
            }
            if (proxyUrl != null) {
                ExoVideoPlayer(
                    url = proxyUrl,
                    isActive = isActive,
                    isPlayingRequested = isPlaying,
                    speed = effectiveSpeed,
                    repeatMode = if (video.isLive) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE,
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    seekToMs = seekToMs,
                    initialPositionMs = initialResumeMs,
                    playbackClock = clock,
                    mediaMeta = trackMeta,
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (p > 0L) onSavePosition(p)
                        if (d > 0) durMs = d
                    },
                    onSeekConsumed = { seekToMs = null },
                    onVideoSizeChanged = { w, h ->
                        videoWidth = w
                        videoHeight = h
                    },
                    onIsPlayingChanged = { playing -> isPlaying = playing },
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onError = { playError = it },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = CoreManager.imageUrl("dy", video.poster.ifBlank { video.cover }),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            DanmakuOverlay(
                items = danmakuList,
                clock = clock,
                enabled = showDanmaku && isActive,
                opacity = settings.danmakuOpacity,
                speedFactor = settings.danmakuSpeed,
                fontScale = settings.danmakuFontScale,
                areaRatio = settings.danmakuAreaRatio,
                modifier = if (widescreenMode) {
                    Modifier.padding(top = 24.dp, bottom = 72.dp)
                } else {
                    Modifier.statusBarsPadding().padding(top = 104.dp, bottom = 180.dp)
                }
            )
        }

        AnimatedVisibility(
            visible = longPressBoosting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (widescreenMode) 18.dp else 108.dp)
        ) {
            SoftLightSurface(
                shape = CircleShape,
                onDarkMedia = true,
                blurRadius = 24.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(Icons.Default.FastForward, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "${boostSpeed}x 倍速播放中",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!isPlaying) {
            SoftLightSurface(
                shape = CircleShape,
                onDarkMedia = true,
                blurRadius = 22.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clickable { isPlaying = true }
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "播放",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp).align(Alignment.Center)
                )
            }
        }

        if (playError != null) {
            CupertinoGlassSurface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
            ) {
                Text(
                    text = playError ?: "",
                    color = Color(0xFFFF6961),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (widescreenMode) {
                    SoftLightSurface(
                        shape = RoundedCornerShape(22.dp),
                        onDarkMedia = true,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            IconButton(onClick = { setWidescreen(false) }) {
                                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "退出全屏", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "@${video.author} · ${video.desc}",
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                val bottomDockClearance = when {
                    widescreenMode -> 14.dp
                    hasFloatingBottomBar -> 92.dp
                    else -> 16.dp
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(start = 14.dp, end = 14.dp, bottom = bottomDockClearance, top = 36.dp)
                ) {
                    if (!widescreenMode) {
                        if ((isWidescreenVideo || widescreenMode) && !video.isAlbum) {
                            SoftLightSurface(
                                shape = CircleShape,
                                onDarkMedia = true,
                                blurRadius = 22.dp,
                                modifier = Modifier.clickable { setWidescreen(true) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Icon(Icons.Default.Fullscreen, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text("全屏观看", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AsyncImage(
                                model = CoreManager.imageUrl("dy", video.avatar),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                            )
                            Text(
                                text = "@${video.author}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (video.desc.isNotBlank()) {
                            Text(
                                text = video.desc,
                                color = Color.White.copy(alpha = 0.90f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    val dockMenuActions = buildList {
                        add(
                            DockMenuAction(
                                label = if (localLiked) "已赞" else formatCount((video.likes + if (localLiked) 1 else 0).toLong()),
                                icon = Icons.Default.Favorite,
                                active = localLiked,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    localLiked = !localLiked
                                }
                            )
                        )
                        add(
                            DockMenuAction(
                                label = if (showDanmaku) "弹幕开" else "弹幕关",
                                icon = Icons.Default.Subtitles,
                                active = showDanmaku,
                                onClick = { showDanmaku = !showDanmaku }
                            )
                        )
                        add(
                            DockMenuAction(
                                label = "${speed}x",
                                icon = Icons.Default.Speed,
                                active = speed != 1.0f,
                                onClick = {
                                    showSpeedPicker = true
                                    menuExpanded = false
                                }
                            )
                        )
                        if (!video.isAlbum) {
                            add(
                                DockMenuAction(
                                    label = "-10s",
                                    icon = Icons.Default.Replay10,
                                    onClick = { seekToMs = (posMs - 10_000L).coerceAtLeast(0L) }
                                )
                            )
                            add(
                                DockMenuAction(
                                    label = "+10s",
                                    icon = Icons.Default.Forward10,
                                    onClick = { seekToMs = (posMs + 10_000L).coerceAtMost(durMs.coerceAtLeast(0L)) }
                                )
                            )
                        }
                        if ((isWidescreenVideo || widescreenMode) && !video.isAlbum) {
                            add(
                                DockMenuAction(
                                    label = if (widescreenMode) "竖屏" else "全屏",
                                    icon = if (widescreenMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    active = widescreenMode,
                                    onClick = {
                                        setWidescreen(!widescreenMode)
                                        menuExpanded = false
                                    }
                                )
                            )
                        }
                        if (widescreenMode) {
                            add(
                                DockMenuAction(
                                    label = "评论",
                                    icon = Icons.AutoMirrored.Filled.Comment,
                                    onClick = {
                                        showComments = true
                                        menuExpanded = false
                                    }
                                )
                            )
                        }
                    }

                    CompactPlayerDock(
                        isPlaying = isPlaying,
                        onTogglePlay = { isPlaying = !isPlaying },
                        posMs = posMs,
                        durMs = if (video.isAlbum) 0L else durMs,
                        onSeek = { seekToMs = it },
                        menuExpanded = menuExpanded,
                        onToggleMenu = { menuExpanded = !menuExpanded },
                        menuActions = dockMenuActions,
                        rightIcon = if (widescreenMode) Icons.Default.FullscreenExit else Icons.AutoMirrored.Filled.Comment,
                        rightContentDescription = if (widescreenMode) "退出全屏" else "评论",
                        onRightClick = {
                            if (widescreenMode) {
                                setWidescreen(false)
                            } else {
                                showComments = true
                            }
                        },
                        compact = widescreenMode
                    )
                }
            }
        }

        if (showSpeedPicker) {
            SoftLightOptionOverlay(
                title = "选择播放倍速",
                options = SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                onSelect = { idx ->
                    speed = SPEED_OPTIONS[idx]
                    showSpeedPicker = false
                },
                onDismiss = { showSpeedPicker = false }
            )
        }
    }

    if (showComments) {
        CommentsSheet(
            title = "评论 (${formatCount(video.comments.toLong())})",
            imageSrc = "dy",
            loadInitial = { repo.dyComments(video.id, reset = true) },
            loadMore = { repo.dyComments(video.id, reset = false) },
            loadReplies = { cm, reset, _, cursor ->
                val cursorInt = if (reset) 0 else cursor.toIntOrNull() ?: 0
                val webVal = runCatching {
                    DouyinWebBridge.fetchReplies(context, video.id, cm.id, cursorInt)
                }.getOrNull()
                if (webVal != null && webVal.items.isNotEmpty()) {
                    webVal
                } else {
                    repo.dyReplies(video.id, cm.id, reset = reset)
                }
            },
            onDismiss = { showComments = false }
        )
    }
}

@Composable
private fun DouyinVideoCard(
    item: DyVideo,
    badge: String? = null,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.75f)) {
            AsyncImage(
                model = CoreManager.imageUrl("dy", item.cover.ifBlank { item.poster }),
                contentDescription = item.desc,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (!badge.isNullOrBlank()) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(8.dp),
                    color = c.accent.copy(alpha = 0.9f),
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                ) {
                    Text(
                        badge,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = item.desc.ifBlank { item.author },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = c.label
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "@${item.author}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = c.secondaryLabel
            )
        }
    }
}

@Composable
private fun DouyinFullScreenSinglePlayer(
    repo: CoreRepository,
    settings: AppSettings,
    video: DyVideo,
    onClose: () -> Unit
) {
    var widescreenActive by remember { mutableStateOf(false) }
    BackHandler { onClose() }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        DouyinVideoPage(
            repo = repo,
            settings = settings,
            video = video,
            isActive = true,
            onWidescreenChange = { widescreenActive = it }
        )
        if (!widescreenActive) {
            CupertinoGlassSurface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .size(40.dp)
                    .clickable(onClick = onClose)
            ) {
                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp).align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun DouyinLivePlayerOverlay(
    repo: CoreRepository,
    room: DyVideo,
    onClose: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()
    var fullscreen by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var isPlaying by remember(room.id) { mutableStateOf(true) }
    var proxyUrl by remember(room.id) { mutableStateOf<String?>(null) }
    var routeId by remember(room.id) { mutableStateOf("") }
    var liveQualities by remember(room.id) { mutableStateOf<List<DyQuality>>(room.qualities) }
    var activeQuality by remember(room.id) {
        mutableStateOf(room.live?.defaultQuality.orEmpty().ifBlank { room.qualities.firstOrNull()?.name.orEmpty() })
    }
    var showQualityPicker by remember(room.id) { mutableStateOf(false) }
    var err by remember(room.id) { mutableStateOf<String?>(null) }
    var reloadTrigger by remember(room.id) { mutableIntStateOf(0) }

    fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        activity?.let { act ->
            act.requestedOrientation = if (enabled) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enabled) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun switchLiveQuality(q: DyQuality) {
        scope.launch {
            err = null
            val oldRid = routeId
            routeId = ""
            proxyUrl = null
            activeQuality = q.name
            if (oldRid.isNotBlank()) repo.releaseStream(oldRid)
            runCatching { repo.dyLivePlay(room.live?.webRid.orEmpty(), q.playUrl, forceDirect = true) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    isPlaying = true
                }
                .onFailure { err = it.message }
        }
    }

    BackHandler {
        if (fullscreen) setFullscreen(false) else onClose()
    }

    DisposableEffect(room.id) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(room.id, reloadTrigger) {
        err = null
        val oldRid = routeId
        if (oldRid.isNotBlank()) {
            routeId = ""
            repo.releaseStream(oldRid)
        }
        proxyUrl = null
        val webRid = room.live?.webRid.orEmpty()
        val hlsFallback = room.live?.hls.orEmpty().ifBlank { room.playUrl }
        if (webRid.isBlank() && hlsFallback.isBlank()) {
            err = "缺少直播间拉流地址"
            return@LaunchedEffect
        }
        runCatching { repo.dyLivePlay(webRid, hlsFallback) }
            .onSuccess { res ->
                routeId = res.routeId
                proxyUrl = res.proxyUrl
                val qs = res.video?.qualities.orEmpty()
                if (qs.isNotEmpty()) {
                    liveQualities = qs
                }
                val defQ = res.video?.live?.defaultQuality.orEmpty()
                if (defQ.isNotBlank()) {
                    activeQuality = defQ
                }
            }
            .onFailure { err = it.message }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(room.id) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { isPlaying = !isPlaying }
                )
            }
    ) {
        if (proxyUrl != null) {
            ExoVideoPlayer(
                url = proxyUrl,
                isActive = true,
                isPlayingRequested = isPlaying,
                repeatMode = Player.REPEAT_MODE_OFF,
                mediaMeta = MediaTrackMeta(
                    id = room.id,
                    title = room.desc.ifBlank { "${room.author} 直播中" },
                    artist = room.author,
                    sourceLabel = "抖音直播",
                    artworkUrl = CoreManager.imageUrl("dy", room.cover.ifBlank { room.poster }).orEmpty()
                ),
                onIsPlayingChanged = { isPlaying = it },
                onError = { err = it },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AsyncImage(
                model = CoreManager.imageUrl("dy", room.cover.ifBlank { room.poster }),
                contentDescription = room.desc,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            if (err == null) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
        }

        if (!isPlaying && err == null && proxyUrl != null) {
            SoftLightSurface(
                shape = CircleShape,
                onDarkMedia = true,
                blurRadius = 22.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clickable { isPlaying = true }
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(36.dp).align(Alignment.Center))
            }
        }

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            SoftLightSurface(
                shape = RoundedCornerShape(22.dp),
                onDarkMedia = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(onClick = { if (fullscreen) setFullscreen(false) else onClose() }) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(room.author, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(room.desc, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    if (liveQualities.size > 1) {
                        TextButton(onClick = { showQualityPicker = true }) {
                            Text(
                                text = activeQuality.ifBlank { "画质" },
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    IconButton(onClick = { setFullscreen(!fullscreen) }) {
                        Icon(
                            imageVector = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "横屏切换",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        if (showQualityPicker && liveQualities.isNotEmpty()) {
            SoftLightOptionOverlay(
                title = "选择直播清晰度",
                options = liveQualities.map { q -> q.name to (q.name == activeQuality) },
                onSelect = { idx ->
                    val next = liveQualities[idx]
                    showQualityPicker = false
                    if (next.name != activeQuality) {
                        switchLiveQuality(next)
                    }
                },
                onDismiss = { showQualityPicker = false }
            )
        }

        if (err != null) {
            SoftLightSurface(
                shape = RoundedCornerShape(16.dp),
                onDarkMedia = true,
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(err ?: "", color = Color(0xFFFF6961), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { reloadTrigger++ },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                    ) { Text("重试") }
                }
            }
        }
    }
}
