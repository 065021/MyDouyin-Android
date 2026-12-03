package dev.margbug.mydouyin.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object AppLauncher {
    private val BILI_PACKAGES = listOf(
        "tv.danmaku.bili",
        "com.bilibili.app.in",
        "com.bilibili.app.blue"
    )

    private val DOUYIN_PACKAGES = listOf(
        "com.ss.android.ugc.aweme",
        "com.ss.android.ugc.aweme.lite"
    )

    private const val HONGGUO_PACKAGE = "com.phoenix.read"

    fun isInstalled(context: Context, pkg: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    fun findInstalledBiliPackage(context: Context): String? =
        BILI_PACKAGES.firstOrNull { isInstalled(context, it) }

    fun findInstalledDouyinPackage(context: Context): String? =
        DOUYIN_PACKAGES.firstOrNull { isInstalled(context, it) }

    fun findInstalledHongguoPackage(context: Context): String? =
        HONGGUO_PACKAGE.takeIf { isInstalled(context, it) }

    /**
     * Opens the official Bilibili Android app directly to the QR login confirmation page.
     * Returns true if an activity was launched.
     */
    fun launchBiliQrAuth(context: Context, qrUrl: String): Boolean {
        if (qrUrl.isBlank()) return false
        val encoded = URLEncoder.encode(qrUrl, StandardCharsets.UTF_8.name())
        val pkg = findInstalledBiliPackage(context)
        val deepLink = Uri.parse("bilibili://browser/?url=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) setPackage(pkg)
        }
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true

        // Fallback to raw passport URL
        return runCatching {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(qrUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (pkg != null) setPackage(pkg)
            }
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the official Douyin app's QR scanner (or launches the Douyin app if scanner URI is blocked).
     */
    fun launchDouyinScan(context: Context): Boolean {
        val pkg = findInstalledDouyinPackage(context)
        val scanIntent = Intent(Intent.ACTION_VIEW, Uri.parse("snssdk1128://qrcode")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (pkg != null) setPackage(pkg)
        }
        if (runCatching { context.startActivity(scanIntent); true }.getOrDefault(false)) {
            return true
        }
        if (pkg != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching { context.startActivity(launch); true }.getOrDefault(false)
            }
        }
        return false
    }

    fun launchHongguoApp(context: Context): Boolean {
        val pkg = findInstalledHongguoPackage(context) ?: return false
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }

    /**
     * Saves a QR/login bitmap into the device Pictures gallery (scoped MediaStore, no storage permission needed on API 29+).
     */
    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, title: String = "MyDouyin_QR"): Boolean {
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "${title}_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MyDouyin")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        }.getOrDefault(false)
    }
}
