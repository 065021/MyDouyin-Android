package dev.margbug.mydouyin.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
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
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.HgHotResponse
import dev.margbug.mydouyin.data.model.HgRankContent
import dev.margbug.mydouyin.data.model.HgRankItem
import dev.margbug.mydouyin.data.model.HgSeries
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

private enum class HgTab(val label: String) {
    DISCOVER("推荐"),
    RANK("排行榜"),
    SEARCH("搜短剧")
}

@Composable
fun HongguoScreen(
    repo: CoreRepository,
    showSubTabs: Boolean = true,
    onOpenSeries: (seriesId: String, initialEpisodeIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCupertinoColors.current
    var activeTab by remember { mutableStateOf(HgTab.DISCOVER) }
    var items by remember { mutableStateOf<List<HgSeries>>(emptyList()) }
    var cursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var rankContents by remember { mutableStateOf<List<HgRankContent>>(emptyList()) }
    var rankContentId by remember { mutableStateOf("") }
    var rankBoardId by remember { mutableStateOf("") }
    var rankItems by remember { mutableStateOf<List<HgRankItem>>(emptyList()) }
    var rankLoading by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<HgSeries>>(emptyList()) }
    var hotSearch by remember { mutableStateOf<HgHotResponse?>(null) }
    var searchLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    fun loadDiscover(reset: Boolean) {
        scope.launch {
            loading = true
            error = null
            val cur = if (reset) "" else cursor
            runCatching { repo.hgDiscover(cursor = cur) }
                .onSuccess { res ->
                    items = if (reset) res.items else items + res.items
                    cursor = res.cursor
                    hasMore = res.hasMore
                }
                .onFailure { error = it.message }
            loading = false
        }
    }

    fun loadRank(content: String = rankContentId, board: String = rankBoardId) {
        scope.launch {
            rankLoading = true
            runCatching { repo.hgRank(content = content, board = board) }
                .onSuccess { res ->
                    if (res.contents.isNotEmpty()) rankContents = res.contents
                    rankContentId = res.content
                    rankBoardId = res.board
                    rankItems = res.items
                }
            rankLoading = false
        }
    }

    LaunchedEffect(Unit) {
        if (items.isEmpty()) loadDiscover(reset = true)
    }

    LaunchedEffect(activeTab) {
        if (activeTab == HgTab.RANK && rankItems.isEmpty()) {
            loadRank()
        } else if (activeTab == HgTab.SEARCH && hotSearch == null) {
            runCatching { repo.hgHot() }.onSuccess { hotSearch = it }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val contentTopPad by animateDpAsState(
        targetValue = statusTop + if (showSubTabs) 104.dp else 60.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "hgContentTopPad"
    )
    val floatingBottomPad = navBottom + 100.dp

    Box(modifier = modifier.fillMaxSize().background(c.background)) {
        when (activeTab) {
            HgTab.DISCOVER -> {
                if (loading && items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = c.accent)
                    }
                } else if (error != null && items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error ?: "加载失败", color = c.secondaryLabel, modifier = Modifier.padding(16.dp))
                            Button(
                                onClick = { loadDiscover(true) },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                            ) { Text("重试") }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = contentTopPad,
                            bottom = floatingBottomPad
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(items, key = { it.id }) { s ->
                            HgSeriesCard(series = s, onClick = { onOpenSeries(s.id, 1) })
                        }
                        if (hasMore) {
                            item {
                                Button(
                                    onClick = { loadDiscover(false) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.cardBackground, contentColor = c.systemBlue),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("加载更多短剧") }
                            }
                        }
                    }
                }
            }
            HgTab.RANK -> {
                Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                    if (rankContents.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            items(rankContents, key = { it.id }) { rc ->
                                val sel = rc.id == rankContentId
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (sel) c.accent else c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable {
                                            val firstBoard = rc.boards.firstOrNull()?.id ?: ""
                                            loadRank(rc.id, firstBoard)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(rc.name, color = if (sel) Color.White else c.label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    val currentBoards = rankContents.firstOrNull { it.id == rankContentId }?.boards.orEmpty()
                    if (currentBoards.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            items(currentBoards, key = { it.id }) { b ->
                                val sel = b.id == rankBoardId
                                Text(
                                    text = b.name,
                                    color = if (sel) c.accent else c.secondaryLabel,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { loadRank(rankContentId, b.id) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (rankLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(rankItems, key = { "${it.position}_${it.seriesId}" }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .cupertinoPressScale()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(c.cardBackground)
                                        .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable { onOpenSeries(item.seriesId, 1) }
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.position}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.position <= 3) c.accent else c.secondaryLabel,
                                        modifier = Modifier.width(26.dp)
                                    )
                                    AsyncImage(
                                        model = CoreManager.imageUrl("hg", item.coverUrl),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(width = 66.dp, height = 92.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (item.intro.isNotBlank()) {
                                            Text(item.intro, style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (item.score.isNotBlank()) Text("${item.score}分", color = c.accent, style = MaterialTheme.typography.labelSmall)
                                            if (item.episodeCount > 0) Text("${item.episodeCount}集", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HgTab.SEARCH -> {
                fun runSearch(q: String) {
                    val trimmed = q.trim()
                    if (trimmed.isEmpty()) return
                    searchQuery = trimmed
                    scope.launch {
                        searchLoading = true
                        runCatching { repo.hgSearch(trimmed) }
                            .onSuccess { searchResults = it.items }
                        searchLoading = false
                    }
                }

                Column(modifier = Modifier.fillMaxSize().padding(top = contentTopPad)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索短剧名或演员...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        trailingIcon = {
                            IconButton(onClick = { runSearch(searchQuery) }) {
                                Icon(Icons.Default.Search, contentDescription = "搜索", tint = c.accent)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                    )

                    if (searchLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = c.accent)
                        }
                    } else if (searchResults.isNotEmpty()) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(searchResults, key = { it.id }) { s ->
                                HgSeriesCard(series = s, onClick = { onOpenSeries(s.id, 1) })
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = floatingBottomPad),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            hotSearch?.boards?.forEach { board ->
                                item {
                                    Text(board.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.label)
                                }
                                items(board.items.take(10)) { hit ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (hit.seriesId.isNotBlank()) onOpenSeries(hit.seriesId, 1)
                                                else runSearch(hit.word)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(hit.word, style = MaterialTheme.typography.bodyMedium, color = c.label)
                                        if (hit.score.isNotBlank()) {
                                            Text(hit.score, style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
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
            visible = showSubTabs,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            LiquidGlassSegmentedControl(
                items = HgTab.entries,
                selectedIndex = activeTab.ordinal,
                labelOf = { it.label },
                onSelect = { activeTab = HgTab.entries[it] },
                height = 36.dp,
                modifier = Modifier.width(244.dp)
            )
        }
    }
}

@Composable
fun HgSeriesCard(
    series: HgSeries,
    onClick: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Column(
        modifier = Modifier
            .cupertinoPressScale()
            .shadow(if (c.isDark) 0.dp else 5.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.68f)) {
            AsyncImage(
                model = CoreManager.imageUrl("hg", series.coverUrl),
                contentDescription = series.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (series.score.isNotBlank()) {
                CupertinoGlassSurface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                ) {
                    Text(
                        text = "${series.score}分",
                        color = Color(0xFFFFB74D),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = series.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                color = c.label
            )
            val sub = listOf(series.category, series.displayStatus).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
            }
        }
    }
}
