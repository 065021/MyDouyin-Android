package dev.margbug.mydouyin.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.AppSettings
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.*
import dev.margbug.mydouyin.player.MediaTrackMeta
import dev.margbug.mydouyin.ui.components.*
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LocalHazeState
import dev.margbug.mydouyin.ui.cupertino.LocalOnDarkMedia
import dev.margbug.mydouyin.ui.cupertino.SoftLightOptionOverlay
import dev.margbug.mydouyin.ui.cupertino.SoftLightSurface
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

private val BILI_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)

@Composable
fun BiliPlayerScreen(
    repo: CoreRepository,
    settings: AppSettings,
    initialBvid: String,
    initialCid: Long = 0L,
    onOpenVideo: (bvid: String, cid: Long) -> Unit,
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val clock = remember(initialBvid) { PlaybackClock() }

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
    var longPressBoosting by remember { mutableStateOf(false) }
    var posMs by remember { mutableLongStateOf(0L) }
    var durMs by remember { mutableLongStateOf(0L) }
    var seekToMs by remember { mutableStateOf<Long?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var showComments by remember { mutableStateOf(false) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showSpeedPicker by remember { mutableStateOf(false) }
    var relation by remember { mutableStateOf(BiliRelation()) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val boostSpeed = if (speed >= 2.0f) 3.0f else 2.0f
    val effectiveSpeed = if (longPressBoosting) boostSpeed else speed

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

    BackHandler(enabled = fullscreen) {
        setFullscreenMode(false)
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

    val containerMod = if (fullscreen) {
        Modifier.fillMaxSize().background(Color.Black)
    } else {
        Modifier.fillMaxSize().background(c.background).systemBarsPadding()
    }

    val playerModifier = if (fullscreen) {
        Modifier.fillMaxSize()
    } else {
        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
    }

    val playerHaze = remember { HazeState() }
    val pages = detail?.pages.orEmpty()
    val currentPageIdx = pages.indexOfFirst { it.cid == currentCid }

    Column(modifier = containerMod) {
        CompositionLocalProvider(
            LocalHazeState provides playerHaze,
            LocalOnDarkMedia provides true
        ) {
            Box(
                modifier = playerModifier
                    .background(Color.Black)
                    .pointerInput(bvid, currentCid) {
                        detectTapGestures(
                            onPress = {
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    longPressBoosting = false
                                }
                            },
                            onTap = { showControls = !showControls },
                            onDoubleTap = { isPlaying = !isPlaying },
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                longPressBoosting = true
                            }
                        )
                    }
            ) {
                Box(modifier = Modifier.fillMaxSize().hazeSource(playerHaze)) {
                    if (proxyUrl != null) {
                        val trackMeta = remember(bvid, currentCid, detail?.video?.title) {
                            val v = detail?.video
                            MediaTrackMeta(
                                id = "${bvid}_${currentCid}",
                                title = v?.title ?: bvid,
                                artist = v?.author ?: "哔哩哔哩",
                                sourceLabel = "B站",
                                artworkUrl = CoreManager.imageUrl("bili", v?.cover).orEmpty()
                            )
                        }
                        ExoVideoPlayer(
                            url = proxyUrl,
                            isActive = true,
                            isPlayingRequested = isPlaying,
                            speed = effectiveSpeed,
                            repeatMode = Player.REPEAT_MODE_OFF,
                            seekToMs = seekToMs,
                            playbackClock = clock,
                            mediaMeta = trackMeta,
                            onPositionUpdate = { p, d ->
                                posMs = p
                                if (d > 0) durMs = d
                            },
                            onSeekConsumed = { seekToMs = null },
                            onIsPlayingChanged = { playing -> isPlaying = playing },
                            onSkipNext = if (currentPageIdx in 0 until pages.lastIndex) {
                                { loadPart(bvid, pages[currentPageIdx + 1].cid, currentQn) }
                            } else null,
                            onSkipPrevious = if (currentPageIdx > 0) {
                                { loadPart(bvid, pages[currentPageIdx - 1].cid, currentQn) }
                            } else null,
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
                        areaRatio = settings.danmakuAreaRatio
                    )
                }

                AnimatedVisibility(
                    visible = longPressBoosting,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 46.dp)
                ) {
                    SoftLightSurface(shape = CircleShape, onDarkMedia = true, blurRadius = 24.dp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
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

                if (loading) {
                    CircularProgressIndicator(color = c.accent, modifier = Modifier.align(Alignment.Center))
                }
                if (error != null) {
                    Text(
                        error ?: "",
                        color = Color(0xFFFF6961),
                        modifier = Modifier.align(Alignment.Center).padding(16.dp)
                    )
                }

                if (showControls) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.42f))
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        IconButton(onClick = {
                            if (fullscreen) setFullscreenMode(false) else onBack()
                        }) {
                            Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = detail?.video?.title.orEmpty(),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (qualities.isNotEmpty()) {
                            CupertinoGlassSurface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .clickable { showQualityPicker = true }
                            ) {
                                Text(
                                    text = qualityLabel.ifBlank { "清晰度" },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    CupertinoGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.56f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            if (durMs > 0) {
                                SlimProgressBar(
                                    posMs = posMs,
                                    durMs = durMs,
                                    accentColor = c.accent,
                                    onSeek = { seekToMs = it }
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { isPlaying = !isPlaying }, modifier = Modifier.size(30.dp)) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                    }
                                    IconButton(
                                        onClick = { seekToMs = (posMs - 10_000L).coerceAtLeast(0L) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Replay10, contentDescription = "快退10秒", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        onClick = { seekToMs = (posMs + 10_000L).coerceAtMost(durMs.coerceAtLeast(0L)) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Forward10, contentDescription = "快进10秒", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${formatDuration(posMs)} / ${formatDuration(durMs)}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { showDanmaku = !showDanmaku },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(if (showDanmaku) "弹幕" else "关弹幕", color = if (showDanmaku) c.accent else Color.White)
                                    }
                                    TextButton(
                                        onClick = { showSpeedPicker = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("${speed}x", color = Color.White)
                                    }
                                    IconButton(onClick = { setFullscreenMode(!fullscreen) }, modifier = Modifier.size(30.dp)) {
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

                if (showQualityPicker && qualities.isNotEmpty()) {
                    SoftLightOptionOverlay(
                        title = "选择视频清晰度",
                        options = qualities.map { opt ->
                            val tag = when {
                                opt.needVip -> " (大会员)"
                                opt.needLogin -> " (需登录)"
                                else -> ""
                            }
                            "${opt.label}$tag" to (opt.qn == currentQn)
                        },
                        onSelect = { idx ->
                            val next = qualities[idx]
                            showQualityPicker = false
                            loadPart(bvid, currentCid, next.qn)
                        },
                        onDismiss = { showQualityPicker = false }
                    )
                }

                if (showSpeedPicker) {
                    SoftLightOptionOverlay(
                        title = "选择播放倍速",
                        options = BILI_SPEED_OPTIONS.map { sp -> "${sp}x" to (sp == speed) },
                        onSelect = { idx ->
                            speed = BILI_SPEED_OPTIONS[idx]
                            showSpeedPicker = false
                        },
                        onDismiss = { showSpeedPicker = false }
                    )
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
                        Text(d.video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.label)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = CoreManager.imageUrl("bili", d.video.avatar),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(36.dp).clip(CircleShape)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.video.author, fontWeight = FontWeight.SemiBold, color = c.label)
                                Text(
                                    "${formatCount(d.video.view)}播放 · ${formatCount(d.video.danmaku)}弹幕",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.secondaryLabel
                                )
                            }
                        }
                        if (d.video.desc.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = d.video.desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.secondaryLabel,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        toastMsg?.let { msg ->
                            Spacer(Modifier.height(4.dp))
                            Text(msg, color = c.accent, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CupertinoInteractPill(
                                label = if (relation.liked) "已赞" else "赞 ${formatCount(d.video.like)}",
                                active = relation.liked,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        runCatching { repo.biliInteract("like", bvid, !relation.liked) }
                                            .onSuccess { relation = it.relation }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CupertinoInteractPill(
                                label = "投币 ${relation.coins}",
                                active = relation.coins > 0,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        runCatching { repo.biliInteract("coin", bvid) }
                                            .onSuccess { relation = it.relation }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CupertinoInteractPill(
                                label = "三连",
                                active = relation.liked && relation.coins > 0 && relation.favorited,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        runCatching { repo.biliInteract("triple", bvid) }
                                            .onSuccess {
                                                relation = it.relation
                                                toastMsg = "一键三连成功"
                                            }
                                            .onFailure { toastMsg = it.message }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            CupertinoInteractPill(
                                label = "评论 ${formatCount(d.video.reply)}",
                                active = false,
                                onClick = { showComments = true },
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                    }

                    if (d.pages.size > 1) {
                        item {
                            Text("分P选集 (${d.pages.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(d.pages, key = { it.cid }) { p ->
                                    val sel = p.cid == currentCid
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (sel) c.accent else c.cardBackground)
                                            .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                            .clickable { loadPart(bvid, p.cid, currentQn) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text("P${p.index} ${p.part}", color = if (sel) Color.White else c.label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }

                    d.season?.let { season ->
                        if (season.episodes.isNotEmpty()) {
                            item {
                                Text("合集 · ${season.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(season.episodes, key = { it.cid }) { ep ->
                                        val sel = ep.bvid == bvid
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (sel) c.accent else c.cardBackground)
                                                .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                                .clickable {
                                                    bvid = ep.bvid
                                                    onOpenVideo(ep.bvid, ep.cid)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(ep.title, color = if (sel) Color.White else c.label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (d.related.isNotEmpty()) {
                        item {
                            Text("相关推荐", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.label)
                        }
                        items(d.related, key = { "${it.bvid}_${it.aid}" }) { rel ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .cupertinoPressScale()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.cardBackground)
                                    .border(0.5.dp, c.glassBorder, RoundedCornerShape(12.dp))
                                    .clickable {
                                        bvid = rel.bvid
                                        onOpenVideo(rel.bvid, rel.cid)
                                    }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = CoreManager.imageUrl("bili", rel.cover),
                                    contentDescription = rel.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 126.dp, height = 76.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(rel.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = c.label)
                                    Text("${rel.author} · ${formatCount(rel.view)}播放", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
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
            loadReplies = { cm, reset, page -> repo.biliReplies(aid, cm.rpid, if (reset) 1 else page) },
            onDismiss = { showComments = false }
        )
    }
}

@Composable
private fun CupertinoInteractPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .cupertinoPressScale()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) c.accent.copy(alpha = 0.16f) else c.cardBackground)
            .border(0.5.dp, if (active) c.accent else c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (active) c.accent else c.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
