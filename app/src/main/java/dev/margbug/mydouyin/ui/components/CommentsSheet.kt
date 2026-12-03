package dev.margbug.mydouyin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.UnifiedComment
import dev.margbug.mydouyin.ui.cupertino.CupertinoSheet
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.launch

private data class ReplyState(
    val items: List<UnifiedComment> = emptyList(),
    val loading: Boolean = false,
    val expanded: Boolean = false,
    val hasMore: Boolean = false,
    val page: Int = 1,
    val cursor: String = "",
    val error: String? = null,
    val emptyHint: String? = null
)

@Composable
fun CommentsSheet(
    title: String,
    imageSrc: String,
    loadInitial: suspend () -> CommentsResponse,
    loadMore: (suspend (CommentsResponse) -> CommentsResponse)? = null,
    loadReplies: (suspend (comment: UnifiedComment, reset: Boolean, page: Int, cursor: String) -> CommentsResponse)? = null,
    onDismiss: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<CommentsResponse?>(null) }
    var items by remember { mutableStateOf<List<UnifiedComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val replyStates = remember { mutableStateMapOf<String, ReplyState>() }

    fun fetchInitial() {
        scope.launch {
            loading = true
            error = null
            runCatching { loadInitial() }
                .onSuccess { res ->
                    page = res
                    items = res.items
                }
                .onFailure { error = it.message }
            loading = false
        }
    }

    fun fetchReplies(comment: UnifiedComment, reset: Boolean) {
        val loader = loadReplies ?: return
        val key = comment.id.ifBlank { "${comment.rpid}_${comment.createdAt}" }
        val prev = replyStates[key] ?: ReplyState()
        val targetPage = if (reset) 1 else prev.page + 1
        val targetCursor = if (reset) "" else prev.cursor
        replyStates[key] = prev.copy(loading = true, expanded = true, error = null, emptyHint = null)

        scope.launch {
            runCatching { loader(comment, reset, targetPage, targetCursor) }
                .onSuccess { res ->
                    val merged = if (reset) res.items else prev.items + res.items
                    val hint = when {
                        merged.isEmpty() && res.guestLimited -> "未登录状态，暂无法展开更多回复"
                        merged.isEmpty() -> "暂无回复数据"
                        else -> null
                    }
                    replyStates[key] = ReplyState(
                        items = merged,
                        loading = false,
                        expanded = true,
                        hasMore = res.hasMore && res.items.isNotEmpty(),
                        page = targetPage,
                        cursor = res.cursor,
                        error = null,
                        emptyHint = hint
                    )
                }
                .onFailure { err ->
                    replyStates[key] = prev.copy(
                        loading = false,
                        expanded = true,
                        error = err.message ?: "加载回复失败"
                    )
                }
        }
    }

    LaunchedEffect(Unit) { fetchInitial() }

    CupertinoSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.label,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            when {
                loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = c.accent)
                    }
                }
                error != null && items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(text = error ?: "加载评论失败", color = c.systemRed)
                            Button(
                                onClick = { fetchInitial() },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent)
                            ) { Text("重试") }
                        }
                    }
                }
                items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (page?.guestLimited == true) "未登录状态暂无法查看评论，请先登录" else "暂无评论",
                            color = c.secondaryLabel
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(
                            items,
                            key = { idx, item -> "${idx}_${item.id}_${item.rpid}_${item.createdAt}" }
                        ) { _, item ->
                            val key = item.id.ifBlank { "${item.rpid}_${item.createdAt}" }
                            CommentRow(
                                comment = item,
                                imageSrc = imageSrc,
                                replyState = replyStates[key],
                                canExpandReplies = loadReplies != null && item.replies > 0,
                                onToggleExpand = {
                                    val st = replyStates[key]
                                    if (st != null && st.expanded && st.items.isNotEmpty()) {
                                        replyStates[key] = st.copy(expanded = false)
                                    } else if (st != null && st.items.isNotEmpty()) {
                                        replyStates[key] = st.copy(expanded = true)
                                    } else {
                                        fetchReplies(item, reset = true)
                                    }
                                },
                                onLoadMoreReplies = { fetchReplies(item, reset = false) },
                                onRetryReplies = { fetchReplies(item, reset = true) }
                            )
                        }
                        val currentPage = page
                        if (loadMore != null && currentPage != null && currentPage.hasMore) {
                            item {
                                TextButton(
                                    onClick = {
                                        if (loadingMore) return@TextButton
                                        scope.launch {
                                            loadingMore = true
                                            runCatching { loadMore(currentPage) }.onSuccess { next ->
                                                page = next
                                                items = items + next.items
                                            }
                                            loadingMore = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (loadingMore) "正在加载更多..." else "加载更多评论",
                                        color = c.systemBlue
                                    )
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
private fun CommentRow(
    comment: UnifiedComment,
    imageSrc: String,
    replyState: ReplyState?,
    canExpandReplies: Boolean,
    onToggleExpand: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    onRetryReplies: () -> Unit
) {
    val c = LocalCupertinoColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AsyncImage(
            model = CoreManager.imageUrl(imageSrc, comment.avatar),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(36.dp).clip(CircleShape)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = comment.author.ifBlank { "匿名用户" },
                    style = MaterialTheme.typography.labelMedium,
                    color = c.secondaryLabel
                )
                if (comment.place.isNotBlank()) {
                    Text(
                        text = comment.place,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.tertiaryLabel
                    )
                }
                if (comment.score.isNotBlank()) {
                    Text(
                        text = "${comment.score}分",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accent
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            val body = if (comment.replyTo.isNotBlank()) {
                "回复 @${comment.replyTo}: ${comment.text}"
            } else {
                comment.text
            }
            if (body.isNotBlank()) {
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = c.label)
            }
            if (comment.pics.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(comment.pics) { pic ->
                        AsyncImage(
                            model = CoreManager.imageUrl(imageSrc, pic),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatRelativeDate(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.tertiaryLabel
                )
                Text(
                    text = "赞 ${formatCount(comment.likes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.secondaryLabel
                )
                if (canExpandReplies) {
                    val expanded = replyState?.expanded == true && !replyState.loading && replyState.items.isNotEmpty()
                    Text(
                        text = if (expanded) "收起回复" else "展开 ${comment.replies} 条回复",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = c.systemBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleExpand)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            if (replyState != null && replyState.expanded) {
                Spacer(Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.secondaryBackground.copy(alpha = 0.65f))
                        .border(0.5.dp, c.separator, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (replyState.items.isNotEmpty()) {
                        replyState.items.forEach { rep ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AsyncImage(
                                    model = CoreManager.imageUrl(imageSrc, rep.avatar),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(22.dp).clip(CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val repBody = if (rep.replyTo.isNotBlank()) {
                                        "${rep.author} 回复 @${rep.replyTo}：${rep.text}"
                                    } else {
                                        "${rep.author}：${rep.text}"
                                    }
                                    Text(
                                        text = repBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.label
                                    )
                                    val meta = buildString {
                                        append(formatRelativeDate(rep.createdAt))
                                        if (rep.place.isNotBlank()) append(" · ${rep.place}")
                                        if (rep.likes > 0) append(" · 赞 ${formatCount(rep.likes)}")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.tertiaryLabel
                                    )
                                }
                            }
                        }
                    }
                    when {
                        replyState.loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = c.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text("正在加载回复...", style = MaterialTheme.typography.labelSmall, color = c.secondaryLabel)
                            }
                        }
                        replyState.error != null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = replyState.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.systemRed,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "重试",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.systemBlue,
                                    modifier = Modifier.clickable(onClick = onRetryReplies)
                                )
                            }
                        }
                        replyState.emptyHint != null -> {
                            Text(
                                text = replyState.emptyHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.secondaryLabel
                            )
                        }
                        replyState.hasMore -> {
                            Text(
                                text = "展开更多回复",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = c.systemBlue,
                                modifier = Modifier
                                    .clickable(onClick = onLoadMoreReplies)
                                    .padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
