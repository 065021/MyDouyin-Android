package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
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
import dev.margbug.mydouyin.data.model.BiliPartition
import dev.margbug.mydouyin.data.model.BiliVideo
import dev.margbug.mydouyin.ui.components.ExoVideoPlayer
import dev.margbug.mydouyin.ui.components.formatCount
import dev.margbug.mydouyin.ui.components.formatDuration
import kotlinx.coroutines.launch

private enum class BiliSubTab(val label: String) {
    RECOMMEND("推荐"),
    REGION("分区"),
    POPULAR("热门"),
    RANK("排行榜"),
    LIVE("直播")
}

@Composable
fun BiliScreen(
    repo: CoreRepository,
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(BiliSubTab.RECOMMEND) }
    var homePartitions by remember { mutableStateOf<List<BiliPartition>>(emptyList()) }
    var rankPartitions by remember { mutableStateOf<List<BiliPartition>>(emptyList()) }
    var selectedRegionTid by remember { mutableIntStateOf(1005) }
    var selectedRankRid by remember { mutableIntStateOf(0) }

    var videos by remember { mutableStateOf<List<BiliVideo>>(emptyList()) }
    var liveRooms by remember { mutableStateOf<List<BiliLiveRoom>>(emptyList()) }
    var activeLiveRoom by remember { mutableStateOf<BiliLiveRoom?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(1) }

    fun loadData(reset: Boolean) {
        scope.launch {
            loading = true
            error = null
            val nextPage = if (reset) 1 else page + 1
            runCatching {
                if (homePartitions.isEmpty()) {
                    val parts = repo.biliPartitions()
                    homePartitions = parts.home.filter { it.id != 0 }
                    rankPartitions = parts.rank
                    if (homePartitions.isNotEmpty() && selectedRegionTid == 1005) {
                        selectedRegionTid = homePartitions.first().id
                    }
                }
                when (activeTab) {
                    BiliSubTab.RECOMMEND -> {
                        val list = repo.biliRecommend(nextPage)
                        videos = if (reset) list else videos + list
                    }
                    BiliSubTab.REGION -> {
                        val res = repo.biliRegion(selectedRegionTid, nextPage)
                        videos = if (reset) res.items else videos + res.items
                    }
                    BiliSubTab.POPULAR -> {
                        val res = repo.biliPopular(nextPage)
                        videos = if (reset) res.items else videos + res.items
                    }
                    BiliSubTab.RANK -> {
                        videos = repo.biliRanking(selectedRankRid)
                    }
                    BiliSubTab.LIVE -> {
                        val res = repo.biliLiveRecommend(nextPage)
                        liveRooms = if (reset) res.items else liveRooms + res.items
                    }
                }
                page = nextPage
            }.onFailure { error = it.message }
            loading = false
        }
    }

    LaunchedEffect(activeTab, selectedRegionTid, selectedRankRid) {
        videos = emptyList()
        liveRooms = emptyList()
        loadData(reset = true)
    }

    activeLiveRoom?.let { room ->
        BiliLiveOverlay(
            repo = repo,
            room = room,
            onClose = { activeLiveRoom = null }
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            items(BiliSubTab.entries) { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        if (activeTab == BiliSubTab.REGION && homePartitions.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
            ) {
                items(homePartitions, key = { it.id }) { p ->
                    AssistChip(
                        onClick = { selectedRegionTid = p.id },
                        label = { Text(p.name) },
                        colors = if (p.id == selectedRegionTid) {
                            AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                        } else AssistChipDefaults.assistChipColors()
                    )
                }
            }
        } else if (activeTab == BiliSubTab.RANK && rankPartitions.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
            ) {
                items(rankPartitions, key = { it.id }) { p ->
                    AssistChip(
                        onClick = { selectedRankRid = p.id },
                        label = { Text(p.name) },
                        colors = if (p.id == selectedRankRid) {
                            AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                        } else AssistChipDefaults.assistChipColors()
                    )
                }
            }
        }

        if (loading && videos.isEmpty() && liveRooms.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (error != null && videos.isEmpty() && liveRooms.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error ?: "加载失败", modifier = Modifier.padding(16.dp))
                    Button(onClick = { loadData(true) }) { Text("重试") }
                }
            }
        } else if (activeTab == BiliSubTab.LIVE) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(liveRooms, key = { it.roomId }) { rm ->
                    BiliLiveCard(room = rm, onClick = { activeLiveRoom = rm })
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(videos, key = { "${it.bvid}_${it.aid}" }) { v ->
                    BiliVideoCard(video = v, onClick = { onOpenVideo(v.bvid, v.cid) })
                }
                if (activeTab != BiliSubTab.RANK && videos.isNotEmpty()) {
                    item {
                        OutlinedButton(
                            onClick = { loadData(false) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("加载更多") }
                    }
                }
            }
        }
    }
}

@Composable
fun BiliVideoCard(
    video: BiliVideo,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
                AsyncImage(
                    model = CoreManager.imageUrl("bili", video.cover),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (video.durationMs > 0) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    ) {
                        Text(
                            text = formatDuration(video.durationMs),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = video.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatCount(video.view),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun BiliLiveCard(
    room: BiliLiveRoom,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)) {
                AsyncImage(
                    model = CoreManager.imageUrl("bili", room.cover),
                    contentDescription = room.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                ) {
                    Text(
                        text = room.areaName.ifBlank { "直播" },
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(8.dp)) {
                Text(room.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text("${room.uname} · ${formatCount(room.online)}人气", maxLines = 1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BiliLiveOverlay(
    repo: CoreRepository,
    room: BiliLiveRoom,
    onClose: () -> Unit
) {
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
                onError = { err = it },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(8.dp)
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
            }
            Column {
                Text(room.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(room.uname, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (err != null) {
            Text(err ?: "", color = Color(0xFFFF8A80), modifier = Modifier.align(Alignment.Center).padding(24.dp))
        }
    }
}
