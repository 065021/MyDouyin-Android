package dev.margbug.mydouyin.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.margbug.mydouyin.core.AppLauncher
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.ui.cupertino.CupertinoSheet
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.delay

@Composable
fun BiliQrLoginDialog(
    repo: CoreRepository,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var qrKey by remember { mutableStateOf("") }
    var qrUrl by remember { mutableStateOf("") }
    var qrBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var statusText by remember { mutableStateOf("正在向哔哩哔哩申请授权二维码...") }
    val biliInstalled = remember { AppLauncher.findInstalledBiliPackage(context) != null }

    LaunchedEffect(Unit) {
        runCatching { repo.biliAuthQr() }
            .onSuccess { res ->
                qrKey = res.key
                qrUrl = res.url
                val bytes = Base64.decode(res.qrPngBase64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                qrBitmap = bmp?.asImageBitmap()
                statusText = if (biliInstalled) {
                    "检测到本机已安装哔哩哔哩 App，点击下方蓝色按钮即可直接拉起确认登录"
                } else {
                    "请使用另一台设备的哔哩哔哩客户端扫描上方二维码"
                }
            }
            .onFailure { statusText = "二维码生成失败：${it.message}" }
    }

    LaunchedEffect(qrKey) {
        if (qrKey.isBlank()) return@LaunchedEffect
        while (true) {
            delay(2000L)
            val res = runCatching { repo.biliAuthPoll(qrKey) }.getOrNull() ?: continue
            when (res.status) {
                "scanned" -> statusText = "已识别授权请求，请在哔哩哔哩 App 内点击确认"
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

    CupertinoSheet(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = "登录哔哩哔哩",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = c.label
            )

            val bmp = qrBitmap
            if (bmp != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 2.dp
                ) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "登录二维码",
                        modifier = Modifier.size(190.dp).padding(12.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
            } else {
                Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent)
                }
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = c.secondaryLabel
            )

            if (qrUrl.isNotBlank()) {
                Button(
                    onClick = {
                        val ok = AppLauncher.launchBiliQrAuth(context, qrUrl)
                        if (!ok) {
                            statusText = "无法拉起客户端，已复制授权链接，请粘贴到 B 站私信或浏览器打开"
                            clipboard.setText(AnnotatedString(qrUrl))
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.systemBlue),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (biliInstalled) "打开哔哩哔哩 App 一键授权" else "在浏览器中打开授权页",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(qrUrl))
                        statusText = "已复制授权链接，可在 B 站客户端内打开确认"
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("复制授权链接", color = c.label)
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
