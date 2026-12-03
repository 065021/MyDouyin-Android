package dev.margbug.mydouyin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.BiliLiveRoom
import dev.margbug.mydouyin.data.model.BiliVideo
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.ExoVideoPlayer
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.BiliSessionState
import dev.margbug.mydouyin.ui.state.BiliSubTab
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

@Composable
fun BiliScreen(
    repo: CoreRepository,
    state: BiliSessionState,
    refreshSignal: Int = 0,
    showSubTabs: Boolean = true,
    onFullScreenOverlayChange: (Boolean) -> Unit = {},
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()

    fun currentQueryKey() = "${state.activeTab}_${state.selectedRegionTid}_${state.selectedRankRid}"

    fun loadData(reset: Boolean) {
        scope.launch {
            state.loading = true
            state.error = null
            val nextPage = if (reset) 1 else state.page + 1
            runCatching {
                if (state.homePartitions.isEmpty()) {
                    val parts = repo.biliPartitions()
                    state.homePartitions = parts.home.filter { it.id != 0 }
                    state.rankPartitions = parts.rank
                    if (state.homePartitions.isNotEmpty() && state.selectedRegionTid == 1005) {
                        state.selectedRegionTid = state.homePartitions.first().id
                    }
                }
                when (state.activeTab) {
                    BiliSubTab.RECOMMEND -> {
                        val list = repo.biliRecommend(nextPage)
                        state.videos = if (reset) list else state.videos + list
                    }
                    BiliSubTab.REGION -> {
                        val res = repo.biliRegion(state.selectedRegionTid, nextPage)
                        state.videos = if (reset) res.items else state.videos + res.items
                    }
                    BiliSubTab.POPULAR -> {
                        val res = repo.biliPopular(nextPage)
                        state.videos = if (reset) res.items else state.videos + res.items
                    }
                    BiliSubTab.RANK -> {
                        state.videos = repo.biliRanking(state.selectedRankRid)
                    }
                    BiliSubTab.LIVE -> {
                        val res = repo.biliLiveRecommend(nextPage)
                        state.liveRooms = if (reset) res.items else state.liveRooms + res.items
                    }
                }
                state.page = nextPage
                state.loadedKey = currentQueryKey()
                if (reset) {
                    if (state.activeTab == BiliSubTab.LIVE) state.liveGridState.scrollToItem(0)
                    else state.gridState.scrollToItem(0)
                }
            }.onFailure { state.error = it.message }
            state.loading = false
        }
    }

    LaunchedEffect(state.activeTab, state.selectedRegionTid, state.selectedRankRid) {
        if (state.loadedKey != currentQueryKey()) {
            state.videos = emptyList()
            state.liveRooms = emptyList()
            loadData(reset = true)
        }
    }

    LaunchedEffect(refreshSignal) {
        if (refreshSignal > state.lastRefreshSignal) {
            state.lastRefreshSignal = refreshSignal
            state.videos = emptyList()
            state.liveRooms = emptyList()
            loadData(reset = true)
        }
    }

    LaunchedEffect(state.activeLiveRoom) {
        onFullScreenOverlayChange(state.activeLiveRoom != null)
    }

    DisposableEffect(Unit) {
        onDispose { onFullScreenOverlayChange(false) }
    }

    state.activeLiveRoom?.let { room ->
        BiliLiveOverlay(
            repo = repo,
            room = room,
            onClose = { state.activeLiveRoom = null }
        )
        return
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTopPad by animateDpAsState(
        targetValue = statusTop + if (showSubTabs) 104.dp else 60.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "biliContentTopPad"
    )
    val floatingBottomPad = navBottom + 100.dp

    Box(modifier = modifier.fillMaxSize().background(c.background)) {
        Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
            if (state.activeTab == BiliSubTab.REGION && state.homePartitions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    items(state.homePartitions, key = { it.id }) { p ->
                        val sel = p.id == state.selectedRegionTid
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (sel) c.accent else c.cardBackground)
                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                .clickable { state.selectedRegionTid = p.id }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(p.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else if (state.activeTab == BiliSubTab.RANK && state.rankPartitions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    items(state.rankPartitions, key = { it.id }) { p ->
                        val sel = p.id == state.selectedRankRid
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (sel) c.accent else c.cardBackground)
                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                .clickable { state.selectedRankRid = p.id }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(p.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (state.loading && state.videos.isEmpty() && state.liveRooms.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent)
                }
            } else if (state.error != null && state.videos.isEmpty() && state.liveRooms.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.error ?: "加载失败", color = c.secondaryLabel, modifier = Modifier.padding(16.dp))
                        Button(
                            onClick = { loadData(true) },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                        ) { Text("重试") }
                    }
                }
            } else if (state.activeTab == BiliSubTab.LIVE) {
                LazyVerticalGrid(
                    state = state.liveGridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.liveRooms, key = { it.roomId }) { rm ->
                        BiliLiveCard(room = rm, onClick = { state.activeLiveRoom = rm })
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = state.gridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.videos, key = { "${it.bvid}_${it.aid}" }) { v ->
                        BiliVideoCard(video = v, onClick = { onOpenVideo(v.bvid, v.cid) })
                    }
                    if (state.activeTab != BiliSubTab.RANK && state.videos.isNotEmpty()) {
                        item {
                            Button(
                                onClick = { loadData(false) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.cardBackground, contentColor = c.systemBlue),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("加载更多") }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSubTabs,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 56.dp, start = 14.dp, end = 14.dp)
        ) {
            LiquidGlassSegmentedControl(
                items = BiliSubTab.entries,
                selectedIndex = state.activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { state.activeTab = BiliSubTab.entries[it] },
                height = 36.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun BiliVideoCard(
    video: BiliVideo,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            AsyncImage(
                model = CoreManager.imageUrl("bili", video.cover),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (video.durationMs > 0) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = video.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = c.label
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = video.author,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatCount(video.view),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
            }
        }
    }
}

@Composable
private fun BiliLiveCard(
    room: BiliLiveRoom,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 4.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            AsyncImage(
                model = CoreManager.imageUrl("bili", room.cover),
                contentDescription = room.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            CupertinoGlassSurface(
                shape = RoundedCornerShape(6.dp),
                color = c.accent.copy(alpha = 0.88f),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    text = room.areaName.ifBlank { "直播" },
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Column(modifier = Modifier.padding(10.dp)) {
            Text(room.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = c.label)
            Text("${room.uname} · ${formatCount(room.online)}人气", maxLines = 1, style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun BiliLiveOverlay(
    repo: CoreRepository,
    room: BiliLiveRoom,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    var proxyUrl by remember(room.roomId) { mutableStateOf<String?>(null) }
    var routeId by remember(room.roomId) { mutableStateOf("") }
    var err by remember(room.roomId) { mutableStateOf<String?>(null) }

    DisposableEffect(room.roomId) {
        onDispose {
            val rid = routeId
            if (rid.isNotBlank()) {
                kotlinx.coroutines.MainScope().launch { repo.releaseStream(rid) }
            }
        }
    }

    LaunchedEffect(room.roomId) {
        runCatching { repo.biliLivePlay(room.roomId) }
            .onSuccess {
                routeId = it.routeId
                proxyUrl = it.proxyUrl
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
                    id = room.roomId.toString(),
                    title = room.title,
                    artist = room.uname,
                    sourceLabel = "B站直播",
                    artworkUrl = CoreManager.imageUrl("bili", room.cover).orEmpty()
                ),
                onError = { err = it },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        SoftLightSurface(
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
                    Text(room.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(room.uname, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (err != null) {
            Text(err ?: "", color = Color(0xFFFF6961), modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }
    }
}
