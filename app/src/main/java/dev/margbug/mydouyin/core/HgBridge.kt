package dev.margbug.mydouyin.core

object HgBridge {
    init {
        System.loadLibrary("hg_bridge")
    }

    external fun nativeStart(filesDir: String, cacheDir: String): String
    external fun nativeStop()
}
