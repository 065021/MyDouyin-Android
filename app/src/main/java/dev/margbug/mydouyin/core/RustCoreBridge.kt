package dev.margbug.mydouyin.core

object RustCoreBridge {
    init {
        System.loadLibrary("mydouyin_rust")
    }

    external fun nativeStart(
        filesDir: String,
        cacheDir: String,
        hgPort: Int,
        hgToken: String
    ): String

    external fun nativeStop()
}
