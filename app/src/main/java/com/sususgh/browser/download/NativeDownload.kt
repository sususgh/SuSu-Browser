package com.sususgh.browser.download

/** JNI facade for the shared Rust HTTP engine. Invoke only from a worker thread. */
object NativeDownload {
    init { System.loadLibrary("susu_browser_native") }
    external fun downloadHttpNative(url: String, destinationPath: String, connections: Int): String
}
