package dev.margbug.mydouyin.ui.screens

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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.DanmakuItem
import dev.margbug.mydouyin.data.model.DyTab
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.data.model.HubHistoryItem
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class DouyinSubTab(val label: String) {
    RECOMMEND("推荐"),
    PICKS("精选"),
    LIVE("直播")
}

@Composable
fun DouyinScreen(
    repo: CoreRepository,
    settings: AppSettings,
    initialVideo: DyVideo? = null,
    isScreenActive: Boolean = true,
    showSubTabs: Boolean = true,
    onFullBleedStateChange: (Boolean) -> Unit = {},
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    var activeTab by remember { mutableStateOf(DouyinSubTab.RECOMMEND) }
    var feedVideos by remember(initialVideo) {
        mutableStateOf(if (initialVideo != null) listOf(initialVideo) else emptyList())
    }
    var feedLoading by remember { mutableStateOf(false) }
    var feedError by remember { mutableStateOf<String?>(null) }

    var picksTabs by remember { mutableStateOf<List<DyTab>>(emptyList()) }
    var selectedPicksTab by remember { mutableIntStateOf(0) }
    var picksVideos by remember { mutableStateOf<List<DyVideo>>(emptyList()) }
    var picksLoading by remember { mutableStateOf(false) }

    var liveRooms by remember { mutableStateOf<List<DyVideo>>(emptyList()) }
    var liveLoading by remember { mutableStateOf(false) }
    var activeLiveRoom by remember { mutableStateOf<DyVideo?>(null) }

    var selectedGridVideo by remember { mutableStateOf<DyVideo?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeTab) {
        onFullBleedStateChange(activeTab == DouyinSubTab.RECOMMEND)
    }

    LaunchedEffect(selectedGridVideo, activeLiveRoom) {
        onFullScreenOverlayChange(selectedGridVideo != null || activeLiveRoom != null)
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    fun loadMoreFeed() {
        if (feedLoading) return
        scope.launch {
            feedLoading = true
            feedError = null
            runCatching { repo.dyFeed() }
                .onSuccess { items ->
                    val existingIds = feedVideos.mapTo(HashSet()) { it.id }
                    feedVideos = feedVideos + items.filter { it.id !in existingIds }
                }
                .onFailure { feedError = it.message }
            feedLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (feedVideos.isEmpty()) loadMoreFeed()
    }

    LaunchedEffect(activeTab, selectedPicksTab) {
        if (activeTab == DouyinSubTab.PICKS && picksVideos.isEmpty()) {
            picksLoading = true
            runCatching { repo.dyPicks(selectedPicksTab, reset = true) }
                .onSuccess { res ->
                    if (res.tabs.isNotEmpty()) picksTabs = res.tabs
                    picksVideos = res.items
                }
            picksLoading = false
        } else if (activeTab == DouyinSubTab.LIVE && liveRooms.isEmpty()) {
            liveLoading = true
            runCatching { repo.dyLiveList(reset = true) }
                .onSuccess { liveRooms = it }
            liveLoading = false
        }
    }

    selectedGridVideo?.let { video ->
        DouyinFullScreenSinglePlayer(
            repo = repo,
            settings = settings,
            video = video,
            onClose = { selectedGridVideo = null }
        )
        return
    }

    activeLiveRoom?.let { room ->
        DouyinLivePlayerOverlay(
            repo = repo,
            room = room,
            onClose = { activeLiveRoom = null }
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
        when (activeTab) {
            DouyinSubTab.RECOMMEND -> {
                DouyinFeedPager(
                    repo = repo,
                    settings = settings,
                    videos = feedVideos,
                    loading = feedLoading,
                    error = feedError,
                    isScreenActive = isScreenActive,
                    onNeedMore = { loadMoreFeed() },
                    onRefresh = {
                        feedVideos = emptyList()
                        loadMoreFeed()
                    }
                )
            }
            DouyinSubTab.PICKS -> {
                Column(modifier = Modifier.fillMaxSize().background(c.background).padding(top = gridTopPad)) {
                    if (picksTabs.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            items(picksTabs, key = { it.id }) { tab ->
                                val sel = selectedPicksTab == tab.id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (sel) c.accent else c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
                                        .clickable {
                                            selectedPicksTab = tab.id
                                            picksVideos = emptyList()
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
                    if (picksLoading && picksVideos.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(picksVideos, key = { it.id }) { item ->
                                DouyinVideoCard(item = item, onClick = { selectedGridVideo = item })
                            }
                            if (picksVideos.isNotEmpty()) {
                                item {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                runCatching { repo.dyPicks(selectedPicksTab, reset = false) }
                                                    .onSuccess { res ->
                                                        val seen = picksVideos.mapTo(HashSet()) { it.id }
                                                        picksVideos = picksVideos + res.items.filter { it.id !in seen }
                                                    }
                                            }
                                        },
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
                    if (liveLoading && liveRooms.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = gridTopPad, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(liveRooms, key = { it.id }) { room ->
                                DouyinVideoCard(
                                    item = room,
                                    badge = "LIVE ${room.live?.viewers.orEmpty()}".trim(),
                                    onClick = { activeLiveRoom = room }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hideable Liquid Glass segmented sub-tab bar floating under top mode capsule
        AnimatedVisibility(
            visible = showSubTabs,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            LiquidGlassSegmentedControl(
                items = DouyinSubTab.entries,
                selectedIndex = activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { activeTab = DouyinSubTab.entries[it] },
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
    videos: List<DyVideo>,
    loading: Boolean,
    error: String?,
    isScreenActive: Boolean,
    onNeedMore: () -> Unit,
    onRefresh: () -> Unit
) {
    val c = LocalCupertinoColors.current
    if (videos.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            when {
                loading -> CircularProgressIndicator(color = c.accent)
                error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error, color = Color.White, modifier = Modifier.padding(16.dp))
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

    val pagerState = rememberPagerState(pageCount = { videos.size })
    val scope = rememberCoroutineScope()
    LaunchedEffect(pagerState.currentPage, videos.size) {
        if (pagerState.currentPage >= videos.size - 2) {
            onNeedMore()
        }
    }

    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize().background(Color.Black)
    ) { page ->
        DouyinVideoPage(
            repo = repo,
            settings = settings,
            video = videos[page],
            isActive = isScreenActive && pagerState.currentPage == page,
            hasFloatingBottomBar = true,
            onSkipNext = if (page < videos.lastIndex) {
                { scope.launch { pagerState.animateScrollToPage(page + 1) } }
            } else null,
            onSkipPrevious = if (page > 0) {
                { scope.launch { pagerState.animateScrollToPage(page - 1) } }
            } else null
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
    onSkipNext: (() -> Unit)? = null,
    onSkipPrevious: (() -> Unit)? = null
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val clock = remember(video.id) { PlaybackClock() }
    var proxyUrl by remember(video.id) { mutableStateOf<String?>(null) }
    var routeId by remember(video.id) { mutableStateOf("") }
    var isPlaying by remember(video.id) { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var danmakuList by remember(video.id) { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var posMs by remember(video.id) { mutableLongStateOf(0L) }
    var durMs by remember(video.id) { mutableLongStateOf(video.durationMs) }
    var showComments by remember { mutableStateOf(false) }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var localLiked by remember(video.id) { mutableStateOf(false) }
    var showHeartBurst by remember { mutableStateOf(false) }

    val heartScale by animateFloatAsState(
        targetValue = if (showHeartBurst) 1.25f else 0.7f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "heartBurst"
    )

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(550L)
            showHeartBurst = false
        }
    }

    DisposableEffect(video.id) {
        onDispose {
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(isActive, video.id) {
        if (isActive && proxyUrl == null && !video.isAlbum && video.playUrl.isNotBlank()) {
            playError = null
            runCatching { repo.dyPlay(video.playUrl, vod = true) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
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
        if (isActive && danmakuList.isEmpty() && !video.isAlbum) {
            runCatching { repo.dyDanmaku(video.id, video.durationMs.coerceAtLeast(30_000L)) }
                .onSuccess { danmakuList = it }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { isPlaying = !isPlaying },
                    onDoubleTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        localLiked = true
                        showHeartBurst = true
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
                        artworkUrl = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }).orEmpty().orEmpty()
                    )
                }
                if (proxyUrl != null) {
                    ExoVideoPlayer(
                        url = proxyUrl,
                        isActive = isActive,
                        isPlayingRequested = isPlaying,
                        speed = speed,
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
                    speed = speed,
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    playbackClock = clock,
                    mediaMeta = trackMeta,
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (d > 0) durMs = d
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
                modifier = Modifier.statusBarsPadding().padding(top = 104.dp, bottom = 180.dp)
            )
        }

        AnimatedVisibility(
            visible = showHeartBurst,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = Color(0xFFFF2D55),
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer { scaleX = heartScale; scaleY = heartScale }
            )
        }

        if (!isPlaying && !showHeartBurst) {
            CupertinoGlassSurface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.Center).size(66.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "播放",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp).align(Alignment.Center)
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

        // Bottom info + subtle progress bar
        val bottomDockClearance = if (hasFloatingBottomBar) 96.dp else 18.dp
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                    )
                )
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 82.dp, bottom = bottomDockClearance, top = 46.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "@${video.author}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                if (video.desc.isNotBlank()) {
                    Text(
                        text = video.desc,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (durMs > 0 && !video.isAlbum) {
                    LinearProgressIndicator(
                        progress = { (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) },
                        color = c.accent,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(CircleShape)
                    )
                }
            }
        }

        // Right frosted glass action stack
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = bottomDockClearance + 2.dp)
        ) {
            AsyncImage(
                model = CoreManager.imageUrl("dy", video.avatar),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
            )
            CupertinoActionPill(
                icon = Icons.Default.Favorite,
                tint = if (localLiked) Color(0xFFFF2D55) else Color.White,
                label = formatCount((video.likes + if (localLiked) 1 else 0).toLong()),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    localLiked = !localLiked
                }
            )
            CupertinoActionPill(
                icon = Icons.AutoMirrored.Filled.Comment,
                label = formatCount(video.comments.toLong()),
                onClick = { showComments = true }
            )
            CupertinoActionPill(
                icon = Icons.Default.Subtitles,
                tint = if (showDanmaku) c.accent else Color.White,
                label = if (showDanmaku) "弹幕开" else "弹幕关",
                onClick = { showDanmaku = !showDanmaku }
            )
            CupertinoActionPill(
                icon = Icons.Default.Speed,
                label = "${speed}x",
                onClick = {
                    speed = when (speed) {
                        1.0f -> 1.5f
                        1.5f -> 2.0f
                        2.0f -> 0.75f
                        else -> 1.0f
                    }
                }
            )
        }
    }

    if (showComments) {
        CommentsSheet(
            title = "评论 (${formatCount(video.comments.toLong())})",
            imageSrc = "dy",
            loadInitial = { repo.dyComments(video.id, reset = true) },
            loadMore = { repo.dyComments(video.id, reset = false) },
            loadReplies = { cm -> repo.dyReplies(video.id, cm.id, reset = true) },
            onDismiss = { showComments = false }
        )
    }
}

@Composable
private fun CupertinoActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .cupertinoPressScale()
            .clickable(onClick = onClick)
    ) {
        CupertinoGlassSurface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.35f),
            modifier = Modifier.size(44.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(23.dp).align(Alignment.Center))
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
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
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        DouyinVideoPage(repo = repo, settings = settings, video = video, isActive = true)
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

@Composable
private fun DouyinLivePlayerOverlay(
    repo: CoreRepository,
    room: DyVideo,
    onClose: () -> Unit
) {
    var proxyUrl by remember(room.id) { mutableStateOf<String?>(null) }
    var routeId by remember(room.id) { mutableStateOf("") }
    var err by remember(room.id) { mutableStateOf<String?>(null) }

    DisposableEffect(room.id) {
        onDispose {
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(room.id) {
        val webRid = room.live?.webRid.orEmpty()
        if (webRid.isBlank()) {
            err = "缺少直播间 WebRID"
            return@LaunchedEffect
        }
        runCatching { repo.dyLivePlay(webRid) }
            .onSuccess { res ->
                routeId = res.routeId
                proxyUrl = res.proxyUrl
            }
            .onFailure { err = it.message }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (proxyUrl != null) {
            ExoVideoPlayer(
                url = proxyUrl,
                isActive = true,
                repeatMode = Player.REPEAT_MODE_OFF,
                mediaMeta = MediaTrackMeta(
                    id = room.id,
                    title = room.desc.ifBlank { "${room.author} 直播中" },
                    artist = room.author,
                    sourceLabel = "抖音直播",
                    artworkUrl = CoreManager.imageUrl("dy", room.cover.ifBlank { room.poster }).orEmpty()
                ),
                onError = { err = it },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        LiquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            onDarkMedia = true,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
                }
                Column {
                    Text(room.author, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(room.desc, color = Color.White.copy(alpha = 0.8f), maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (err != null) {
            Text(err ?: "", color = Color(0xFFFF6961), modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }
    }
}
