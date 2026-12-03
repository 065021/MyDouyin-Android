package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.data.model.BiliVideo
import dev.margbug.mydouyin.data.model.DyVideo
import dev.margbug.mydouyin.data.model.HgSeries
import dev.margbug.mydouyin.data.model.HubSearchResponse
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repo: CoreRepository,
    onOpenDouyinVideo: (DyVideo) -> Unit,
    onOpenHongguoSeries: (String, Int) -> Unit,
    onOpenBiliVideo: (String, Long) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var selectedSource by remember { mutableStateOf("all") } // all, douyin, hongguo, bili
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HubSearchResponse?>(null) }
    var hotDy by remember { mutableStateOf<List<String>>(emptyList()) }
    var hotBili by remember { mutableStateOf<List<String>>(emptyList()) }

    fun performSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        val sources = if (selectedSource == "all") "douyin,hongguo,bili" else selectedSource
        scope.launch {
            loading = true
            runCatching { repo.hubSearch(trimmed, sources) }
                .onSuccess { result = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        runCatching { repo.dyHot() }.onSuccess { list -> hotDy = list.take(10).map { it.word } }
        runCatching { repo.biliHot() }.onSuccess { list -> hotBili = list.take(10).map { it.keyword } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("跨端搜索抖音 / 红果 / B站...") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { performSearch(query) }),
                        trailingIcon = {
                            IconButton(onClick = { performSearch(query) }) {
                                Icon(Icons.Default.Search, contentDescription = "搜索")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                listOf("all" to "全部", "douyin" to "抖音", "hongguo" to "红果", "bili" to "B站").forEach { (k, label) ->
                    FilterChip(
                        selected = selectedSource == k,
                        onClick = {
                            selectedSource = k
                            if (query.isNotBlank()) performSearch(query)
                        },
                        label = { Text(label) }
                    )
                }
            }

            if (loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (result == null) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (hotDy.isNotEmpty()) {
                        item { Text("抖音热搜", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        items(hotDy) { word ->
                            Text(
                                text = word,
                                modifier = Modifier.fillMaxWidth().clickable { performSearch(word) }.padding(vertical = 6.dp)
                            )
                        }
                    }
                    if (hotBili.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(8.dp))
                            Text("B站热搜", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        items(hotBili) { word ->
                            Text(
                                text = word,
                                modifier = Modifier.fillMaxWidth().clickable { performSearch(word) }.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            } else {
                val r = result!!
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    r.errors.forEach { (src, err) ->
                        item {
                            Text(
                                text = "$src 搜索提示：$err",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    if (r.hongguo.isNotEmpty()) {
                        item { Text("红果短剧", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        items(r.hongguo, key = { "hg_${it.id}" }) { s ->
                            SearchHgRow(series = s, onClick = { onOpenHongguoSeries(s.id, 1) })
                        }
                    }

                    if (r.bili.isNotEmpty()) {
                        item { Text("哔哩哔哩", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        items(r.bili, key = { "bili_${it.bvid}_${it.aid}" }) { v ->
                            SearchBiliRow(video = v, onClick = { onOpenBiliVideo(v.bvid, v.cid) })
                        }
                    }

                    if (r.douyin.isNotEmpty()) {
                        item { Text("抖音", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        items(r.douyin, key = { "dy_${it.id}" }) { v ->
                            SearchDyRow(video = v, onClick = { onOpenDouyinVideo(v) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHgRow(series: HgSeries, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("hg", series.coverUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 64.dp, height = 86.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(series.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(series.displayStatus().ifBlank { series.category }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(series.abstract, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchBiliRow(video: BiliVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("bili", video.cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 112.dp, height = 68.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            Text(video.author, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchDyRow(video: DyVideo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 64.dp, height = 86.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.desc.ifBlank { video.author }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text("@${video.author}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
