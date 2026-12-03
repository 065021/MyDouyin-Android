package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.*
import dev.margbug.mydouyin.ui.components.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HongguoPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    seriesId: String,
    initialEpisodeIndex: Int = 1,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<HgSeriesDetailResponse?>(null) }
    var currentEp by remember { mutableStateOf<HgEpisode?>(null) }
    var proxyUrl by remember { mutableStateOf<String?>(null) }
    var routeId by remember { mutableStateOf("") }
    var qualities by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedQuality by remember { mutableStateOf("") }
    var danmakuList by remember { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var isPlaying by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showEpisodesSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }

    fun releaseCurrentStream() {
        val rid = routeId
        routeId = ""
        if (rid.isNotBlank()) {
            scope.launch { repo.releaseStream(rid) }
        }
    }

    fun playEpisode(ep: HgEpisode, quality: String = selectedQuality) {
        scope.launch {
            loading = true
            error = null
            releaseCurrentStream()
            proxyUrl = null
            currentEp = ep
            danmakuList = emptyList()
            runCatching { repo.hgPlay(ep.id, quality) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    if (res.qualities.isNotEmpty()) qualities = res.qualities
                    if (res.quality.isNotBlank()) selectedQuality = res.quality
                    durMs = res.durationMs
                    detail?.series?.let { s ->
                        repo.saveHistory(
                            HubHistoryItem(
                                src = "hongguo",
                                id = s.id,
                                ep = ep.index,
                                epId = ep.id,
                                title = s.title,
                                author = s.actors.firstOrNull().orEmpty(),
                                cover = s.coverUrl,
                                durMs = res.durationMs
                            )
                        )
                    }
                }
                .onFailure { error = it.message }
            loading = false

            runCatching { repo.hgDanmaku(seriesId, ep.id, 0L) }
                .onSuccess { danmakuList = it.items }
        }
    }

    DisposableEffect(seriesId) {
        onDispose { releaseCurrentStream() }
    }

    LaunchedEffect(seriesId) {
        loading = true
        error = null
        runCatching { repo.hgSeries(seriesId) }
            .onSuccess { d ->
                detail = d
                val target = d.episodes.firstOrNull { it.index == initialEpisodeIndex }
                    ?: d.episodes.firstOrNull()
                if (target != null) {
                    playEpisode(target)
                } else {
                    loading = false
                    error = "暂无可播放剧集"
                }
            }
            .onFailure {
                error = it.message
                loading = false
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { isPlaying = !isPlaying }
    ) {
        if (proxyUrl != null) {
            ExoVideoPlayer(
                url = proxyUrl,
                isActive = true,
                isPlayingRequested = isPlaying,
                speed = speed,
                repeatMode = Player.REPEAT_MODE_OFF,
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                onPositionUpdate = { p, d ->
                    posMs = p
                    if (d > 0) durMs = d
                },
                onEnded = {
                    val eps = detail?.episodes.orEmpty()
                    val curIdx = eps.indexOfFirst { it.id == currentEp?.id }
                    if (curIdx in 0 until eps.lastIndex) {
                        playEpisode(eps[curIdx + 1])
                    }
                },
                onError = { error = it },
                modifier = Modifier.fillMaxSize()
            )
        }

        DanmakuOverlay(
            items = danmakuList,
            positionMs = posMs,
            enabled = showDanmaku,
            opacity = settings.danmakuOpacity,
            modifier = Modifier.padding(top = 64.dp, bottom = 140.dp)
        )

        if (loading) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        if (!isPlaying && !loading) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "播放",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(64.dp).align(Alignment.Center)
            )
        }

        if (error != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Text(error ?: "", color = Color(0xFFFF8A80))
                Spacer(Modifier.height(8.dp))
                currentEp?.let { ep ->
                    Button(onClick = { playEpisode(ep) }) { Text("重试播放") }
                }
            }
        }

        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail?.series?.title ?: "红果短剧",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                currentEp?.let { ep ->
                    Text(
                        text = "第 ${ep.index} 集 ${ep.title}".trim(),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (qualities.isNotEmpty()) {
                TextButton(onClick = {
                    val idx = qualities.indexOf(selectedQuality)
                    val next = qualities[(idx + 1) % qualities.size]
                    currentEp?.let { playEpisode(it, next) }
                }) {
                    Text(selectedQuality.ifBlank { "画质" }, color = Color.White)
                }
            }
        }

        // Bottom info & controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (durMs > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(formatDuration(posMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    LinearProgressIndicator(
                        progress = { (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.28f),
                        modifier = Modifier.weight(1f).height(3.dp)
                    )
                    Text(formatDuration(durMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = { showEpisodesSheet = true }) {
                    Icon(Icons.Default.List, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("选集 (${detail?.episodes?.size ?: 0})", color = Color.White)
                }
                TextButton(onClick = { showCommentsSheet = true }) {
                    Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("评论", color = Color.White)
                }
                TextButton(onClick = { showDanmaku = !showDanmaku }) {
                    Text(if (showDanmaku) "弹幕开" else "弹幕关", color = Color.White)
                }
                TextButton(onClick = {
                    speed = when (speed) {
                        1.0f -> 1.5f
                        1.5f -> 2.0f
                        2.0f -> 0.75f
                        else -> 1.0f
                    }
                }) {
                    Text("${speed}x", color = Color.White)
                }
            }
        }
    }

    if (showEpisodesSheet) {
        val eps = detail?.episodes.orEmpty()
        ModalBottomSheet(onDismissRequest = { showEpisodesSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    text = "${detail?.series?.title.orEmpty()} · 共 ${eps.size} 集",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 380.dp)
                ) {
                    items(eps, key = { it.id }) { ep ->
                        val selected = ep.id == currentEp?.id
                        OutlinedButton(
                            onClick = {
                                showEpisodesSheet = false
                                playEpisode(ep)
                            },
                            colors = if (selected) ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            ) else ButtonDefaults.outlinedButtonColors(),
                            contentPadding = PaddingValues(4.dp)
                        ) {
                            Text("第${ep.index}集", maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showCommentsSheet) {
        CommentsSheet(
            title = "短剧评论",
            imageSrc = "hg",
            loadInitial = { repo.hgComments(seriesId, currentEp?.id.orEmpty(), "") },
            loadMore = { prev -> repo.hgComments(seriesId, currentEp?.id.orEmpty(), prev.cursor) },
            onDismiss = { showCommentsSheet = false }
        )
    }
}
