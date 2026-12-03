package dev.margbug.mydouyin.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.data.CoreRepository
import kotlinx.coroutines.delay

@Composable
fun BiliQrLoginDialog(
    repo: CoreRepository,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var qrKey by remember { mutableStateOf("") }
    var qrBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成登录二维码...") }

    LaunchedEffect(Unit) {
        runCatching { repo.biliAuthQr() }
            .onSuccess { res ->
                qrKey = res.key
                val bytes = Base64.decode(res.qrPngBase64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                qrBitmap = bmp?.asImageBitmap()
                statusText = "请使用哔哩哔哩手机客户端扫码登录"
            }
            .onFailure { statusText = "二维码生成失败：${it.message}" }
    }

    LaunchedEffect(qrKey) {
        if (qrKey.isBlank()) return@LaunchedEffect
        while (true) {
            delay(2000L)
            val res = runCatching { repo.biliAuthPoll(qrKey) }.getOrNull() ?: continue
            when (res.status) {
                "scanned" -> statusText = "已扫码，请在手机上确认登录"
                "expired" -> {
                    statusText = "二维码已过期，请关闭重试"
                    break
                }
                "success" -> {
                    onSuccess()
                    break
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("B站扫码登录") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val bmp = qrBitmap
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = "登录二维码", modifier = Modifier.size(210.dp))
                } else {
                    CircularProgressIndicator()
                }
                Text(statusText, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
