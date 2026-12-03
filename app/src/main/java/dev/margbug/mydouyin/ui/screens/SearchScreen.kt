package dev.margbug.mydouyin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import dev.margbug.mydouyin.ui.cupertino.CupertinoGroupedSection
import dev.margbug.mydouyin.ui.cupertino.LiquidGlassSegmentedControl
import dev.margbug.mydouyin.ui.cupertino.cupertinoPressScale
import dev.margbug.mydouyin.ui.state.SearchSessionState
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    repo: CoreRepository,
    state: SearchSessionState,
    onOpenDouyinVideo: (DyVideo) -> Unit,
    onOpenHongguoSeries: (String, Int) -> Unit,
    onOpenBiliVideo: (String, Long) -> Unit
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val sourceTabs = remember { listOf("all" to "全部", "douyin" to "抖音", "hongguo" to "红果", "bili" to "B站") }

    fun performSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        keyboardController?.hide()
        state.query = trimmed
        val srcKey = sourceTabs[state.selectedIdx].first
        val sources = if (srcKey == "all") "douyin,hongguo,bili" else srcKey
        scope.launch {
            state.loading = true
            runCatching { repo.hubSearch(trimmed, sources) }
                .onSuccess {
                    state.result = it
                    state.listState.scrollToItem(0)
                }
            state.loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (state.hotDy.isEmpty()) {
            runCatching { repo.dyHot() }.onSuccess { list -> state.hotDy = list.take(8).map { it.word } }
        }
        if (state.hotBili.isEmpty()) {
            runCatching { repo.biliHot() }.onSuccess { list -> state.hotBili = list.take(8).map { it.keyword } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text("搜索", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.label)
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            placeholder = { Text("搜索抖音、红果短剧、B站内容...") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { performSearch(state.query) }),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = {
                            state.query = ""
                            state.result = null
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "清除", tint = c.secondaryLabel)
                        }
                    }
                    IconButton(onClick = { performSearch(state.query) }) {
                        Icon(Icons.Default.Search, contentDescription = "搜索", tint = c.accent)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))
        LiquidGlassSegmentedControl(
            items = sourceTabs,
            selectedIndex = state.selectedIdx,
            labelOf = { it.second },
            onSelect = { idx ->
                state.selectedIdx = idx
                if (state.query.isNotBlank()) performSearch(state.query)
            },
            height = 36.dp,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 100.dp
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.accent)
            }
        } else if (state.result == null) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = navBottom),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (state.hotDy.isNotEmpty()) {
                    item {
                        CupertinoGroupedSection(header = "抖音热搜") {
                            state.hotDy.forEachIndexed { i, word ->
                                Text(
                                    text = "${i + 1}.  $word",
                                    color = c.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { performSearch(word) }
                                        .padding(horizontal = 16.dp, vertical = 11.dp)
                                )
                                if (i < state.hotDy.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
                                }
                            }
                        }
                    }
                }
                if (state.hotBili.isNotEmpty()) {
                    item {
                        CupertinoGroupedSection(header = "B站热搜") {
                            state.hotBili.forEachIndexed { i, word ->
                                Text(
                                    text = "${i + 1}.  $word",
                                    color = c.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { performSearch(word) }
                                        .padding(horizontal = 16.dp, vertical = 11.dp)
                                )
                                if (i < state.hotBili.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = c.separator, modifier = Modifier.padding(start = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val r = state.result!!
            if (r.hongguo.isEmpty() && r.bili.isEmpty() && r.douyin.isEmpty() && r.errors.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "未找到与「${state.query}」相关的内容",
                        color = c.secondaryLabel,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    state = state.listState,
                    contentPadding = PaddingValues(bottom = navBottom),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    r.errors.forEach { (src, err) ->
                        item {
                            Text("$src 搜索提示：$err", style = MaterialTheme.typography.bodySmall, color = c.systemRed)
                        }
                    }

                    if (r.hongguo.isNotEmpty()) {
                        item { Text("红果短剧", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.label) }
                        items(r.hongguo, key = { "hg_${it.id}" }) { s ->
                            SearchHgRow(series = s, onClick = { onOpenHongguoSeries(s.id, 1) })
                        }
                    }

                    if (r.bili.isNotEmpty()) {
                        item { Text("哔哩哔哩", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.label) }
                        items(r.bili, key = { "bili_${it.bvid}_${it.aid}" }) { v ->
                            SearchBiliRow(video = v, onClick = { onOpenBiliVideo(v.bvid, v.cid) })
                        }
                    }

                    if (r.douyin.isNotEmpty()) {
                        item { Text("抖音", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.label) }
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
    val c = LocalCupertinoColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cupertinoPressScale()
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("hg", series.coverUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(series.title, fontWeight = FontWeight.SemiBold, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(series.displayStatus.ifBlank { series.category }, style = MaterialTheme.typography.labelSmall, color = c.accent)
            Text(series.abstract, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun SearchBiliRow(video: BiliVideo, onClick: () -> Unit) {
    val c = LocalCupertinoColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cupertinoPressScale()
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("bili", video.cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 112.dp, height = 68.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.title, fontWeight = FontWeight.SemiBold, color = c.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            Text(video.author, style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun SearchDyRow(video: DyVideo, onClick: () -> Unit) {
    val c = LocalCupertinoColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cupertinoPressScale()
            .clip(RoundedCornerShape(14.dp))
            .background(c.cardBackground)
            .border(0.5.dp, c.glassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = CoreManager.imageUrl("dy", video.cover.ifBlank { video.poster }),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(8.dp))
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.desc.ifBlank { video.author }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = c.label)
            Text("@${video.author}", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
        }
    }
}
