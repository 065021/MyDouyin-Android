package dev.margbug.mydouyin.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.mydouyin.data.CoreRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DouyinLoginScreen(
    repo: CoreRepository,
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf("请在下方完成抖音登录，系统将自动同步 Cookie") }
    var synced by remember { mutableStateOf(false) }

    fun trySyncCookies(manual: Boolean) {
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

    LaunchedEffect(Unit) {
        while (!synced) {
            delay(2000L)
            trySyncCookies(manual = false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("登录抖音账号") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBackIosNew, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = { trySyncCookies(manual = true) }) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("同步登录态")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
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
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
