package dev.margbug.mydouyin.ui.screens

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
import kotlinx.coroutines.launch

private enum class HgTab(val label: String) {
    DISCOVER("推荐"),
    RANK("排行榜"),
    SEARCH("搜短剧")
}

@Composable
fun HongguoScreen(
    repo: CoreRepository,
    onOpenSeries: (seriesId: String, initialEpisodeIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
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
            val c = if (reset) "" else cursor
            runCatching { repo.hgDiscover(cursor = c) }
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

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            HgTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        when (activeTab) {
            HgTab.DISCOVER -> {
                if (loading && items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (error != null && items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error ?: "加载失败", modifier = Modifier.padding(16.dp))
                            Button(onClick = { loadDiscover(true) }) { Text("重试") }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(items, key = { it.id }) { s ->
                            HgSeriesCard(series = s, onClick = { onOpenSeries(s.id, 1) })
                        }
                        if (hasMore) {
                            item {
                                OutlinedButton(
                                    onClick = { loadDiscover(false) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("加载更多短剧") }
                            }
                        }
                    }
                }
            }
            HgTab.RANK -> {
                if (rankContents.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        items(rankContents, key = { it.id }) { c ->
                            AssistChip(
                                onClick = {
                                    val firstBoard = c.boards.firstOrNull()?.id ?: ""
                                    loadRank(c.id, firstBoard)
                                },
                                label = { Text(c.name) },
                                colors = if (c.id == rankContentId) {
                                    AssistChipDefaults.assistChipColors(
                                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    )
                                } else AssistChipDefaults.assistChipColors()
                            )
                        }
                    }
                }
                val currentBoards = rankContents.firstOrNull { it.id == rankContentId }?.boards.orEmpty()
                if (currentBoards.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        items(currentBoards, key = { it.id }) { b ->
                            FilterChip(
                                selected = b.id == rankBoardId,
                                onClick = { loadRank(rankContentId, b.id) },
                                label = { Text(b.name) }
                            )
                        }
                    }
                }
                if (rankLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(rankItems, key = { "${it.position}_${it.seriesId}" }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenSeries(item.seriesId, 1) }
                                    .padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${item.position}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.position <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(26.dp)
                                )
                                AsyncImage(
                                    model = CoreManager.imageUrl("hg", item.coverUrl),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 68.dp, height = 92.dp).clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (item.intro.isNotBlank()) {
                                        Text(item.intro, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (item.score.isNotBlank()) Text("${item.score}分", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                        if (item.episodeCount > 0) Text("${item.episodeCount}集", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("输入短剧名称或演员...") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { runSearch(searchQuery) }) {
                            Icon(Icons.Default.Search, contentDescription = "搜索")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                )

                if (searchLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (searchResults.isNotEmpty()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(searchResults, key = { it.id }) { s ->
                            HgSeriesCard(series = s, onClick = { onOpenSeries(s.id, 1) })
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        hotSearch?.boards?.forEach { board ->
                            item {
                                Text(board.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            items(board.items.take(10)) { hit ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (hit.seriesId.isNotBlank()) onOpenSeries(hit.seriesId, 1)
                                            else runSearch(hit.word)
                                        }
                                        .padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(hit.word, style = MaterialTheme.typography.bodyMedium)
                                    if (hit.score.isNotBlank()) {
                                        Text(hit.score, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
fun HgSeriesCard(
    series: HgSeries,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(0.72f)) {
                AsyncImage(
                    model = CoreManager.imageUrl("hg", series.coverUrl),
                    contentDescription = series.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (series.score.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    ) {
                        Text(
                            text = "${series.score}分",
                            color = Color(0xFFFFB74D),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
                    style = MaterialTheme.typography.bodyMedium
                )
                val sub = listOf(series.category, series.displayStatus()).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
