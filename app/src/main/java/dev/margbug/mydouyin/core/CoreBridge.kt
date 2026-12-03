package dev.margbug.mydouyin.core

object CoreBridge {
    init {
        System.loadLibrary("mydouyin_core")
    }

    external fun nativeStart(filesDir: String, cacheDir: String): String
    external fun nativeStop()
}
