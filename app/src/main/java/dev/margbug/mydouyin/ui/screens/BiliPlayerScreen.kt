package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.*
import dev.margbug.mydouyin.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun BiliPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    initialBvid: String,
    initialCid: Long = 0L,
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var bvid by remember(initialBvid) { mutableStateOf(initialBvid) }
    var detail by remember { mutableStateOf<BiliDetailResponse?>(null) }
    var currentCid by remember { mutableLongStateOf(initialCid) }
    var proxyUrl by remember { mutableStateOf<String?>(null) }
    var routeId by remember { mutableStateOf("") }
    var qualities by remember { mutableStateOf<List<BiliQualityOption>>(emptyList()) }
    var currentQn by remember { mutableIntStateOf(settings.biliPreferredQn) }
    var qualityLabel by remember { mutableStateOf("") }
    var danmakuList by remember { mutableStateOf<List<DanmakuItem>>(emptyList()) }
    var showDanmaku by remember { mutableStateOf(settings.danmakuEnabled) }
    var isPlaying by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var seekToMs by remember { mutableStateOf<Long?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var showComments by remember { mutableStateOf(false) }
    var relation by remember { mutableStateOf(BiliRelation()) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun setFullscreenMode(fs: Boolean) {
        fullscreen = fs
        activity?.let { act ->
            act.requestedOrientation = if (fs) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (fs) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun releaseStream() {
        val rid = routeId
        routeId = ""
        if (rid.isNotBlank()) {
            scope.launch { repo.releaseStream(rid) }
        }
    }

    fun loadPart(targetBvid: String, cid: Long, qn: Int) {
        scope.launch {
            loading = true
            error = null
            releaseStream()
            proxyUrl = null
            currentCid = cid
            runCatching { repo.biliPlay(targetBvid, cid, qn) }
                .onSuccess { res ->
                    routeId = res.routeId
                    proxyUrl = res.proxyUrl
                    qualities = res.acceptQualities
                    currentQn = res.quality
                    qualityLabel = res.qualityLabel
                    durMs = res.durationMs
                    detail?.video?.let { v ->
                        repo.saveHistory(
                            HubHistoryItem(
                                src = "bili",
                                id = v.bvid,
                                cid = cid,
                                title = v.title,
                                author = v.author,
                                cover = v.cover,
                                durMs = res.durationMs
                            )
                        )
                    }
                }
                .onFailure { error = it.message }
            loading = false

            runCatching { repo.biliDanmaku(cid, durMs.coerceAtLeast(300_000L)) }
                .onSuccess { danmakuList = it }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseStream()
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, act.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(bvid) {
        loading = true
        error = null
        runCatching { repo.biliDetail(bvid) }
            .onSuccess { d ->
                detail = d
                relation = d.relation
                val cid = if (initialCid > 0 && bvid == initialBvid) initialCid else d.pages.firstOrNull()?.cid ?: d.video.cid
                loadPart(bvid, cid, currentQn)
            }
            .onFailure {
                error = it.message
                loading = false
            }
    }

    val playerModifier = if (fullscreen) {
        Modifier.fillMaxSize()
    } else {
        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
    }

    val containerMod = if (fullscreen) {
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    } else {
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()
    }

    Column(modifier = containerMod) {
        Box(
            modifier = playerModifier
                .background(Color.Black)
                .clickable { showControls = !showControls }
        ) {
            if (proxyUrl != null) {
                ExoVideoPlayer(
                    url = proxyUrl,
                    isActive = true,
                    isPlayingRequested = isPlaying,
                    speed = speed,
                    repeatMode = Player.REPEAT_MODE_OFF,
                    seekToMs = seekToMs,
                    onPositionUpdate = { p, d ->
                        posMs = p
                        if (d > 0) durMs = d
                        seekToMs = null
                    },
                    onError = { error = it },
                    modifier = Modifier.fillMaxSize()
                )
            }
            DanmakuOverlay(
                items = danmakuList,
                positionMs = posMs,
                enabled = showDanmaku,
                opacity = settings.danmakuOpacity
            )

            if (loading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            if (error != null) {
                Text(
                    error ?: "",
                    color = Color(0xFFFF8A80),
                    modifier = Modifier.align(Alignment.Center).padding(16.dp)
                )
            }

            if (showControls) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(onClick = {
                        if (fullscreen) setFullscreenMode(false) else onBack()
                    }) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White)
                    }
                    Text(
                        text = detail?.video?.title.orEmpty(),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (qualities.isNotEmpty()) {
                        TextButton(onClick = {
                            val idx = qualities.indexOfFirst { it.qn == currentQn }
                            val next = qualities[(idx + 1) % qualities.size]
                            loadPart(bvid, currentCid, next.qn)
                        }) {
                            Text(qualityLabel.ifBlank { "画质" }, color = Color.White)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    if (durMs > 0) {
                        Slider(
                            value = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac ->
                                seekToMs = (frac * durMs).toLong()
                            },
                            modifier = Modifier.fillMaxWidth().height(24.dp)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { isPlaying = !isPlaying }) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White
                                )
                            }
                            Text(
                                text = "${formatDuration(posMs)} / ${formatDuration(durMs)}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { showDanmaku = !showDanmaku }) {
                                Text(if (showDanmaku) "弹幕" else "关弹幕", color = Color.White)
                            }
                            TextButton(onClick = {
                                speed = when (speed) {
                                    1.0f -> 1.25f
                                    1.25f -> 1.5f
                                    1.5f -> 2.0f
                                    else -> 1.0f
                                }
                            }) {
                                Text("${speed}x", color = Color.White)
                            }
                            IconButton(onClick = { setFullscreenMode(!fullscreen) }) {
                                Icon(
                                    imageVector = if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = "全屏",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!fullscreen) {
            val d = detail
            if (d != null) {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        Text(d.video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = CoreManager.imageUrl("bili", d.video.avatar),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(34.dp).clip(CircleShape)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.video.author, fontWeight = FontWeight.Medium)
                                Text(
                                    "${formatCount(d.video.view)}播放 · ${formatCount(d.video.danmaku)}弹幕",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (d.video.desc.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = d.video.desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        toastMsg?.let { msg ->
                            Spacer(Modifier.height(4.dp))
                            Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    item {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        runCatching { repo.biliInteract("like", bvid, !relation.liked) }
                                            .onSuccess { relation = it.relation }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                label = { Text(if (relation.liked) "已点赞" else "点赞 ${formatCount(d.video.like)}") }
                            )
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        runCatching { repo.biliInteract("coin", bvid) }
                                            .onSuccess { relation = it.relation }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                label = { Text("投币 ${relation.coins}") }
                            )
                            AssistChip(
                                onClick = {
                                    scope.launch {
                                        runCatching { repo.biliInteract("triple", bvid) }
                                            .onSuccess {
                                                relation = it.relation
                                                toastMsg = "一键三连成功"
                                            }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                label = { Text("三连") }
                            )
                            AssistChip(
                                onClick = { showComments = true },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("评论 ${formatCount(d.video.reply)}") }
                            )
                        }
                    }

                    if (d.pages.size > 1) {
                        item {
                            Text("分P选集 (${d.pages.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(d.pages, key = { it.cid }) { p ->
                                    FilterChip(
                                        selected = p.cid == currentCid,
                                        onClick = { loadPart(bvid, p.cid, currentQn) },
                                        label = { Text("P${p.index} ${p.part}", maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }

                    d.season?.let { season ->
                        if (season.episodes.isNotEmpty()) {
                            item {
                                Text("合集 · ${season.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(season.episodes, key = { it.cid }) { ep ->
                                        FilterChip(
                                            selected = ep.bvid == bvid,
                                            onClick = {
                                                bvid = ep.bvid
                                                onOpenVideo(ep.bvid, ep.cid)
                                            },
                                            label = { Text(ep.title, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (d.related.isNotEmpty()) {
                        item {
                            Text("相关推荐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        items(d.related, key = { "${it.bvid}_${it.aid}" }) { rel ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        bvid = rel.bvid
                                        onOpenVideo(rel.bvid, rel.cid)
                                    }
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = CoreManager.imageUrl("bili", rel.cover),
                                    contentDescription = rel.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 128.dp, height = 78.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(rel.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text("${rel.author} · ${formatCount(rel.view)}播放", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showComments && detail != null) {
        val aid = detail!!.video.aid
        CommentsSheet(
            title = "评论 (${formatCount(detail!!.video.reply)})",
            imageSrc = "bili",
            loadInitial = { repo.biliComments(aid, "", 0) },
            loadMore = { prev -> repo.biliComments(aid, prev.nextOffset, 0) },
            loadReplies = { c -> repo.biliReplies(aid, c.rpid, 1) },
            onDismiss = { showComments = false }
        )
    }
}
