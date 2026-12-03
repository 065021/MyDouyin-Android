package dev.margbug.mydouyin.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.margbug.mydouyin.data.model.CommentsResponse
import dev.margbug.mydouyin.data.model.UnifiedComment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object DouyinWebBridge {
    private const val DOUYIN_HOME = "https://www.douyin.com/user/self"
    private const val DOUYIN_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    private const val IDLE_DESTROY_MS = 90_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val readyMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private var webView: WebView? = null
    private var signOnly = true
    private var lastUseMs = 0L

    private val destroyRunnable = Runnable {
        if (System.currentTimeMillis() - lastUseMs >= IDLE_DESTROY_MS - 500L) {
            destroyInternal()
        }
    }

    private class JsBridge {
        @JavascriptInterface
        fun onResult(reqId: String, payload: String) {
            pending.remove(reqId)?.complete(payload)
        }

        @JavascriptInterface
        fun onError(reqId: String, message: String) {
            pending.remove(reqId)?.completeExceptionally(IllegalStateException(message))
        }
    }

    private fun touch() {
        lastUseMs = System.currentTimeMillis()
        mainHandler.removeCallbacks(destroyRunnable)
        mainHandler.postDelayed(destroyRunnable, IDLE_DESTROY_MS)
    }

    private fun destroyInternal() {
        mainHandler.removeCallbacks(destroyRunnable)
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface("mdBridge")
                wv.destroy()
            }
        }
        webView = null
        signOnly = true
    }

    fun warm(context: Context) {
        val appCtx = context.applicationContext
        scope.launch {
            runCatching { ensureReady(appCtx) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureReady(context: Context, forceFullPage: Boolean = false): WebView = readyMutex.withLock {
        val appCtx = context.applicationContext
        return@withLock withContext(Dispatchers.Main) {
            touch()
            var wv = webView
            var startedSignOnly = false
            var wantFullPage = forceFullPage

            if (wv == null) {
                wv = WebView(appCtx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString = DOUYIN_UA
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = false
                    }
                    addJavascriptInterface(JsBridge(), "mdBridge")
                    if (forceFullPage) {
                        signOnly = false
                        loadUrl(DOUYIN_HOME)
                    } else {
                        signOnly = true
                        startedSignOnly = true
                        loadDataWithBaseURL(DOUYIN_HOME, SIGN_PAGE_HTML, "text/html", "utf-8", null)
                    }
                }
                webView = wv
            } else if (forceFullPage && signOnly) {
                signOnly = false
                wantFullPage = true
                wv.loadUrl(DOUYIN_HOME)
            } else {
                wantFullPage = !signOnly
            }

            val start = System.currentTimeMillis()
            val signFallbackAt = start + 5_500L
            val hardTimeoutAt = start + 15_000L

            while (System.currentTimeMillis() < hardTimeoutAt) {
                val jsCheck = if (wantFullPage) FULL_PAGE_CHECK_JS else SIGN_PAGE_CHECK_JS
                val status = evalString(wv, jsCheck).trim('"')
                when (status) {
                    "ready" -> {
                        touch()
                        return@withContext wv
                    }
                    "fallback" -> {
                        if (!wantFullPage) {
                            wantFullPage = true
                            signOnly = false
                            wv.loadUrl(DOUYIN_HOME)
                        }
                    }
                }
                if (startedSignOnly && !wantFullPage && System.currentTimeMillis() >= signFallbackAt) {
                    wantFullPage = true
                    signOnly = false
                    wv.loadUrl(DOUYIN_HOME)
                }
                delay(140L)
            }
            touch()
            wv
        }
    }

    private suspend fun evalString(wv: WebView, script: String): String {
        val deferred = CompletableDeferred<String>()
        withContext(Dispatchers.Main) {
            wv.evaluateJavascript(script) { value ->
                deferred.complete(value ?: "")
            }
        }
        return deferred.await()
    }

    suspend fun fetchReplies(
        context: Context,
        videoId: String,
        commentId: String,
        cursor: Int = 0
    ): CommentsResponse {
        val encVid = URLEncoder.encode(videoId, StandardCharsets.UTF_8.name())
        val encCid = URLEncoder.encode(commentId, StandardCharsets.UTF_8.name())
        val apiPath =
            "/aweme/v1/web/comment/list/reply/?device_platform=webapp&aid=6383&channel=channel_pc_web&pc_client_type=1&version_code=190500&version_name=19.5.0&cookie_enabled=true&item_id=$encVid&comment_id=$encCid&cut_version=1&cursor=$cursor&count=20&item_type=0&whale_cut_token=&rcFT="

        val firstWv = ensureReady(context, forceFullPage = false)
        val wasSignOnly = signOnly
        val firstAttempt = runCatching { executeReplyFetch(firstWv, apiPath, cursor) }
        val firstVal = firstAttempt.getOrNull()
        if (firstVal != null && (firstVal.items.isNotEmpty() || !wasSignOnly || cursor > 0)) {
            return firstVal
        }
        if (wasSignOnly) {
            val fullWv = ensureReady(context, forceFullPage = true)
            return executeReplyFetch(fullWv, apiPath, cursor)
        }
        return firstAttempt.getOrThrow()
    }

    private suspend fun executeReplyFetch(
        wv: WebView,
        apiPath: String,
        cursor: Int
    ): CommentsResponse {
        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String>()
        pending[reqId] = deferred

        val jsFetch = """
            (async () => {
              try {
                const resp = await fetch(${JSONObject.quote(apiPath)}, { credentials: "include" });
                const txt = await resp.text();
                if (!resp.ok) {
                  window.mdBridge.onError(${JSONObject.quote(reqId)}, "HTTP " + resp.status);
                  return;
                }
                window.mdBridge.onResult(${JSONObject.quote(reqId)}, txt);
              } catch (e) {
                window.mdBridge.onError(${JSONObject.quote(reqId)}, String(e));
              }
            })();
        """.trimIndent()

        withContext(Dispatchers.Main) {
            touch()
            wv.evaluateJavascript(jsFetch, null)
        }

        val rawJson = try {
            withTimeout(12_000L) { deferred.await() }
        } finally {
            pending.remove(reqId)
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("抖音未返回回复数据")
        }

        return withContext(Dispatchers.Default) {
            parseRepliesJson(rawJson, cursor)
        }
    }

    private fun JSONObject.optCleanString(key: String): String =
        if (isNull(key)) "" else optString(key, "").takeUnless { it == "null" }.orEmpty()

    private fun parseRepliesJson(raw: String, prevCursor: Int): CommentsResponse {
        val root = JSONObject(raw)
        val statusCode = root.optInt("status_code", 0)
        if (statusCode != 0) {
            throw IllegalStateException("抖音回复接口返回状态 $statusCode")
        }
        val arr = root.optJSONArray("comments") ?: root.optJSONArray("reply_comments")
        val items = mutableListOf<UnifiedComment>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val user = c.optJSONObject("user")
                val avatar = user?.optJSONObject("avatar_thumb")?.optJSONArray("url_list")?.optString(0).orEmpty()
                val pics = mutableListOf<String>()
                val imgArr = c.optJSONArray("image_list")
                if (imgArr != null) {
                    for (k in 0 until imgArr.length()) {
                        val im = imgArr.optJSONObject(k) ?: continue
                        val u = im.optJSONObject("origin_url")?.optJSONArray("url_list")?.optString(0)
                            ?.takeIf { it.isNotBlank() && it != "null" }
                            ?: im.optJSONObject("medium_url")?.optJSONArray("url_list")?.optString(0)
                                ?.takeIf { it != "null" }.orEmpty()
                        if (u.isNotBlank()) pics.add(u)
                    }
                }
                val cid = c.optCleanString("cid")
                items.add(
                    UnifiedComment(
                        id = cid,
                        author = user?.optCleanString("nickname").orEmpty(),
                        authorId = user?.optCleanString("sec_uid").orEmpty(),
                        avatar = if (avatar == "null") "" else avatar,
                        text = c.optCleanString("text"),
                        place = c.optCleanString("ip_label"),
                        replyTo = c.optCleanString("reply_to_username"),
                        likes = c.optLong("digg_count", 0L),
                        replies = c.optLong("reply_comment_total", 0L),
                        createdAt = c.optLong("create_time", 0L) * 1000L,
                        pics = pics
                    )
                )
            }
        }
        val nextCursor = root.optInt("cursor", prevCursor)
        val hasMore = root.optInt("has_more", 0) != 0 && items.isNotEmpty() && nextCursor > prevCursor
        return CommentsResponse(
            items = items,
            cursor = nextCursor.toString(),
            hasMore = hasMore,
            guestLimited = false
        )
    }

    private val SIGN_PAGE_CHECK_JS = """
        (() => {
          if (!location.hostname.endsWith("douyin.com") || document.readyState !== "complete") return "wait";
          if (!window.__mdSignPage) return typeof window.bdms === "object" ? "ready" : "wait";
          if (typeof window.bdms !== "object" || window.__mdSignReady !== true) return "wait";
          if (typeof window.ucSecureConsumerSDK !== "object") return "fallback";
          const st = window.ucSecureConsumerSDK.getStatus && window.ucSecureConsumerSDK.getStatus();
          if (!st) return "fallback";
          if (st.state === "ready") return "ready";
          if (st.state === "starting") return "wait";
          return "fallback";
        })();
    """.trimIndent()

    private val FULL_PAGE_CHECK_JS = """
        (() => {
          if (!location.hostname.endsWith("douyin.com") || document.readyState !== "complete") return "wait";
          if (window.__mdSignPage) return "wait";
          return typeof window.bdms === "object" ? "ready" : "wait";
        })();
    """.trimIndent()

    private const val SIGN_PAGE_HTML = """<!DOCTYPE html><html><head><meta charset="utf-8">
<script>window.__mdSignPage = true;</script>
<script src="https://lf-security.bytegoofy.com/obj/security-secsdk/runtime_bundler_34.js" project-id="34" crossorigin="anonymous"></script>
<script src="https://lf-c-flwb.bytetos.com/obj/rc-client-security/c-webmssdk/1.0.0.20/webmssdk.es5.js" crossorigin="anonymous"></script>
<script src="https://lf-c-flwb.bytetos.com/obj/rc-client-security/web/glue/1.0.0.64-fix.01/sdk-glue.js" data-sdk-glue-default="load" crossorigin="anonymous"></script>
<script>
(function() {
  if (!window._SdkGlueInit) return;
  let ddrt = 8.5, ic = 8.5;
  if (navigator && navigator.hardwareConcurrency <= 4 && navigator.deviceMemory <= 2) {
    ddrt = 10;
    ic = 10;
  }
  window._SdkGlueInit({
    self: { aid: 6383, pageId: 6241 },
    bdms: {
      aid: 6383,
      pageId: 6241,
      paths: ["^/webcast/", "^/aweme/v1/", "^/aweme/v2/", "/douplus/", "^/api/ad/v1/inspire", "/v1/message/send", "^/live/", "^/captcha/", "^/ecom/", "^/luna/pc"],
      boe: false,
      ddrt: ddrt,
      ic: ic
    },
    verifyCenter: {
      interceptPathList: {
        include: ["^/webcast/", "^/aweme/v1/", "^/aweme/v2/", "/douplus/", "/v1/message/send", "^/live/", "^/captcha/", "^/ecom/", "^/api/ad/v1/inspire"],
        exclude: ["^/aweme/v1/play/", "douyinvod\\.com"]
      },
      commonOptions: { aid: 6383, pageId: 6241 },
      nocaptchaOptions: { enabled: true },
      captchaOptions: { ele: "captcha_container", showMode: "mask" }
    }
  }, {
    verifyCenter: { srcList: ["https://lf-rc1.yhgfb-cn-static.com/obj/rc-verifycenter/sec_sdk_build/4.0.28/captcha/index.js", "https://lf-rc2.yhgfb-cn-static.com/obj/rc-verifycenter/sec_sdk_build/4.0.28/captcha/index.js"] },
    bdms: { srcList: ["https://p-pc-weboff.byteimg.com/tos-cn-i-9r5gewecjs/bdms_1.0.1.19_fix.js", "https://lf-c-flwb.bytetos.com/obj/rc-client-security/web/stable/1.0.1.19-fix.01/bdms.js", "https://lf-headquarters-speed.yhgfb-cn-static.com/obj/rc-client-security/web/stable/1.0.1.19-fix.01/bdms.js"] }
  });
})();
</script>
<script src="https://lf-douyin-pc-web.douyinstatic.com/obj/passport-fe/ucenter_fe/byted/secure-consumer-sdk/douyin/1.0.0.13/bootstrap.umd.production.js" crossorigin="anonymous"></script>
<script>
(function() {
  if (window.ucSecureConsumerSDK && window.ucSecureConsumerSDK.start) {
    window.ucSecureConsumerSDK.start({
      aid: 6383,
      scene: "web_protect",
      consumerPathList: [
        "/aweme/v1/web/comment/list/reply",
        "/aweme/v1/web/comment/list",
        "/aweme/v2/web/comment/list/reply",
        "/aweme/v1/web/danmaku/post_v2"
      ],
      timeoutMs: 5000,
      enableEcdh: true,
      enableTrustedTimestamp: true
    });
  }
  window.__mdSignReady = true;
})();
</script>
</head><body><div id="captcha_container"></div></body></html>"""
}
