package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.mydouyin.core.AppLauncher
import dev.margbug.mydouyin.data.CoreRepository
import dev.margbug.mydouyin.ui.cupertino.CupertinoGlassSurface
import dev.margbug.mydouyin.ui.theme.LocalCupertinoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DouyinLoginScreen(
    repo: CoreRepository,
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit
) {
    val c = LocalCupertinoColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("支持唤起手机抖音扫一扫，或直接在下方登录并自动同步 Cookie") }
    var synced by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val dyInstalled = remember { AppLauncher.findInstalledDouyinPackage(context) != null }

    fun trySyncCookies(manual: Boolean) {
        CookieManager.getInstance().flush()
        val raw = CookieManager.getInstance().getCookie("https://www.douyin.com").orEmpty()
        if (raw.contains("sessionid=") || manual) {
            if (raw.isBlank()) {
                statusText = "暂未检测到 Cookie，请先完成登录"
                return
            }
            scope.launch {
                runCatching { repo.dySaveCookies(raw) }
                    .onSuccess { res ->
                        if (res.loggedIn) {
                            synced = true
                            statusText = "登录成功：${res.user?.name ?: "已同步"}"
                            onLoginSuccess()
                        } else if (manual) {
                            statusText = "已同步 Cookie（若未登录请先扫码/短信登录）"
                        }
                    }
                    .onFailure {
                        if (manual) statusText = "同步失败：${it.message}"
                    }
            }
        }
    }

    fun captureAndOpenDouyin() {
        val wv = webViewRef
        if (wv != null && wv.width > 0 && wv.height > 0) {
            val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            wv.draw(canvas)
            val saved = AppLauncher.saveBitmapToGallery(context, bmp, "Douyin_Login_QR")
            bmp.recycle()
            val opened = AppLauncher.launchDouyinScan(context)
            statusText = when {
                saved && opened -> "已保存登录页截图到相册并唤起抖音，请在抖音扫一扫右上角「相册」选择"
                saved -> "已保存截图到相册，请打开抖音扫一扫识别"
                opened -> "已唤起抖音扫一扫"
                else -> "未检测到已安装的抖音客户端"
            }
        } else {
            AppLauncher.launchDouyinScan(context)
        }
    }

    LaunchedEffect(Unit) {
        while (!synced) {
            delay(2000L)
            trySyncCookies(manual = false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .systemBarsPadding()
    ) {
        CupertinoGlassSurface(
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回", tint = c.systemBlue)
                }
                Text(
                    text = "登录抖音",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = c.label,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { trySyncCookies(manual = true) }) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = c.systemBlue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("同步登录态", color = c.systemBlue)
                }
            }
        }

        if (dyInstalled) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Button(
                    onClick = { captureAndOpenDouyin() },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("截屏二维码并打开抖音")
                }
                OutlinedButton(
                    onClick = { AppLauncher.launchDouyinScan(context) },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("扫一扫")
                }
            }
        }

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = c.secondaryLabel,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    @SuppressLint("SetJavaScriptEnabled")
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString =
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = false
                    }
                    loadUrl("https://www.douyin.com/")
                    webViewRef = this
                }
            },
            onRelease = { wv ->
                wv.stopLoading()
                wv.destroy()
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
