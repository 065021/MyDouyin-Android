package dev.margbug.mydouyin.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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

@Composable
fun CommentsSheet(
    title: String,
    imageSrc: String,
    loadInitial: suspend () -> CommentsResponse,
    loadMore: (suspend (CommentsResponse) -> CommentsResponse)? = null,
    loadReplies: (suspend (UnifiedComment) -> CommentsResponse)? = null,
    onDismiss: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<CommentsResponse?>(null) }
    var items by remember { mutableStateOf<List<UnifiedComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val expandedReplies = remember { mutableStateMapOf<String, List<UnifiedComment>>() }

    LaunchedEffect(Unit) {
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

    CupertinoSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 340.dp, max = 560.dp)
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
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = c.accent)
                    }
                }
                error != null && items.isEmpty() -> {
                    Text(
                        text = error ?: "加载评论失败",
                        color = c.systemRed,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
                items.isEmpty() -> {
                    Text(
                        text = "暂无评论",
                        color = c.secondaryLabel,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(items, key = { it.id + "_" + it.createdAt }) { item ->
                            CommentRow(
                                comment = item,
                                imageSrc = imageSrc,
                                replies = expandedReplies[item.id],
                                onLoadReplies = if (loadReplies != null && item.replies > 0) {
                                    {
                                        scope.launch {
                                            runCatching { loadReplies(item) }.onSuccess { r ->
                                                expandedReplies[item.id] = r.items
                                            }
                                        }
                                    }
                                } else null
                            )
                        }
                        val currentPage = page
                        if (loadMore != null && currentPage != null && currentPage.hasMore) {
                            item {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching { loadMore(currentPage) }.onSuccess { next ->
                                                page = next
                                                items = items + next.items
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("加载更多评论", color = c.systemBlue)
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
    replies: List<UnifiedComment>?,
    onLoadReplies: (() -> Unit)?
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
            Text(text = body, style = MaterialTheme.typography.bodyMedium, color = c.label)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                if (onLoadReplies != null && replies == null) {
                    Text(
                        text = "展开 ${comment.replies} 条回复",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.systemBlue,
                        modifier = Modifier.clickable(onClick = onLoadReplies)
                    )
                }
            }
            if (!replies.isNullOrEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 10.dp)
                ) {
                    replies.forEach { rep ->
                        Text(
                            text = "${rep.author}: ${rep.text}",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.secondaryLabel
                        )
                    }
                }
            }
        }
    }
}
