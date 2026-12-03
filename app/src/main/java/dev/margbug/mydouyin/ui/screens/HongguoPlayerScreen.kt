package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.*
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.CupertinoSheet
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

@Composable
fun HongguoPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    seriesId: String,
    initialEpisodeIndex: Int = 1,
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    val clock = remember(seriesId) { PlaybackClock() }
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
    var seekToMs by remember { mutableStateOf<Long?>(null) }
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

    val playerHaze = remember { HazeState() }
    val eps = detail?.episodes.orEmpty()
    val currentEpIdx = eps.indexOfFirst { it.id == currentEp?.id }

    CompositionLocalProvider(
        LocalHazeState provides playerHaze,
        LocalOnDarkMedia provides true
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { isPlaying = !isPlaying }
    ) {
        Box(modifier = Modifier.fillMaxSize().hazeSource(playerHaze)) {
            if (proxyUrl != null) {
                val trackMeta = remember(seriesId, currentEp?.id, detail?.series?.title) {
                    val s = detail?.series
                    val ep = currentEp
                    MediaTrackMeta(
                        id = ep?.id ?: seriesId,
                        title = "${s?.title ?: "红果短剧"}${if (ep != null) " · 第${ep.index}集" else ""}",
                        artist = s?.actors?.firstOrNull().orEmpty().ifBlank { "红果短剧" },
                        sourceLabel = "红果短剧",
                        artworkUrl = if (!s?.coverUrl.isNullOrBlank()) CoreManager.imageUrl("hg", s!!.coverUrl) else ""
                    )
                }
                ExoVideoPlayer(
                    url = proxyUrl,
                    isActive = true,
                    isPlayingRequested = isPlaying,
                    speed = speed,
                    repeatMode = Player.REPEAT_MODE_OFF,
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    seekToMs = seekToMs,
                    playbackClock = clock,
                    mediaMeta = trackMeta,
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (d > 0) durMs = d
                        seekToMs = null
                    },
                    onIsPlayingChanged = { playing -> isPlaying = playing },
                    onSkipNext = if (currentEpIdx in 0 until eps.lastIndex) {
                        { playEpisode(eps[currentEpIdx + 1]) }
                    } else null,
                    onSkipPrevious = if (currentEpIdx > 0) {
                        { playEpisode(eps[currentEpIdx - 1]) }
                    } else null,
                    onEnded = {
                        if (currentEpIdx in 0 until eps.lastIndex) {
                            playEpisode(eps[currentEpIdx + 1])
                        }
                    },
                    onError = { error = it },
                    modifier = Modifier.fillMaxSize()
                )
            }

            DanmakuOverlay(
                items = danmakuList,
                clock = clock,
                enabled = showDanmaku,
                opacity = settings.danmakuOpacity,
                speedFactor = settings.danmakuSpeed,
                fontScale = settings.danmakuFontScale,
                areaRatio = settings.danmakuAreaRatio,
                modifier = Modifier.padding(top = 74.dp, bottom = 148.dp)
            )
        }

        if (loading) {
            CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center))
        }

        if (!isPlaying && !loading) {
            CupertinoGlassSurface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.size(66.dp).align(Alignment.Center)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "播放",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp).align(Alignment.Center)
                )
            }
        }

        if (error != null) {
            CupertinoGlassSurface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Text(error ?: "", color = Color(0xFFFF6961))
                    Spacer(Modifier.height(10.dp))
                    currentEp?.let { ep ->
                        Button(
                            onClick = { playEpisode(ep) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                        ) { Text("重试播放") }
                    }
                }
            }
        }

        // iOS frosted top capsule bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            CupertinoGlassSurface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.42f),
                modifier = Modifier.size(40.dp).clickable(onClick = onBack)
            ) {
                Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp).align(Alignment.Center))
            }
            Spacer(Modifier.width(10.dp))
            CupertinoGlassSurface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.42f),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detail?.series?.title ?: "红果短剧",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        currentEp?.let { ep ->
                            Text(
                                text = "第 ${ep.index} 集 ${ep.title}".trim(),
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (qualities.isNotEmpty()) {
                        Text(
                            text = selectedQuality.ifBlank { "画质" },
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .clickable {
                                    val idx = qualities.indexOf(selectedQuality)
                                    val next = qualities[(idx + 1) % qualities.size]
                                    currentEp?.let { playEpisode(it, next) }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // iOS frosted bottom control dock
        CupertinoGlassSurface(
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = 0.56f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (durMs > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(formatDuration(posMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac -> seekToMs = (frac * durMs).toLong() },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = c.accent),
                            modifier = Modifier.weight(1f).height(24.dp)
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
                        Icon(Icons.Default.List, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("选集 (${detail?.episodes?.size ?: 0})", color = Color.White)
                    }
                    TextButton(onClick = { showCommentsSheet = true }) {
                        Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("评论", color = Color.White)
                    }
                    TextButton(onClick = { showDanmaku = !showDanmaku }) {
                        Text(if (showDanmaku) "弹幕开" else "弹幕关", color = if (showDanmaku) c.accent else Color.White)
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
    }
    }

    if (showEpisodesSheet) {
        val eps = detail?.episodes.orEmpty()
        CupertinoSheet(onDismissRequest = { showEpisodesSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    text = "${detail?.series?.title.orEmpty()} · 共 ${eps.size} 集",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.label,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.heightIn(max = 380.dp)
                ) {
                    items(eps, key = { it.id }) { ep ->
                        val selected = ep.id == currentEp?.id
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) c.accent else c.secondaryBackground)
                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    showEpisodesSheet = false
                                    playEpisode(ep)
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(
                                "第${ep.index}集",
                                color = if (selected) Color.White else c.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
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
