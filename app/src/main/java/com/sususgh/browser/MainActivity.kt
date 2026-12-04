package com.sususgh.browser

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.sususgh.browser.download.NativeDownload
import com.sususgh.browser.security.ContentBlocker
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var addressBar: EditText
    private lateinit var engineButton: TextView
    private lateinit var protectionButton: TextView
    private lateinit var progress: ProgressBar
    private lateinit var contentBlocker: ContentBlocker
    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private var searchEngine = "Google"
    private var pendingDownloadUrl: String? = null

    private val createDownloadDocument =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val url = pendingDownloadUrl
            pendingDownloadUrl = null
            if (uri != null && url != null) downloadToUri(url, uri)
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        webView = findViewById(R.id.webView)
        addressBar = findViewById(R.id.addressBar)
        engineButton = findViewById(R.id.engineButton)
        protectionButton = findViewById(R.id.protectionButton)
        progress = findViewById(R.id.pageProgress)
        contentBlocker = ContentBlocker(this)
        contentBlocker.loadCached()
        contentBlocker.enabled = getPreferences(MODE_PRIVATE).getBoolean("protection_enabled", true)
        updateProtectionLabel()

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.setSupportMultipleWindows(false)
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webView.settings.safeBrowsingEnabled = true
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame && contentBlocker.isBlocked(request.url.toString())) {
                    showBlockedPage(request.url.toString())
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (contentBlocker.isBlocked(request.url.toString())) {
                    return WebResourceResponse("text/plain", "utf-8", 204,
                        "Blocked by SuSu Browser protection", emptyMap(), ByteArray(0).inputStream())
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "HTTPS certificate error — connection blocked", Toast.LENGTH_LONG).show()
                }
            }

            override fun onSafeBrowsingHit(
                view: WebView, request: WebResourceRequest, threatType: Int, callback: SafeBrowsingResponse
            ) {
                callback.backToSafety(true)
                runOnUiThread {
                    showBlockedPage(request.url.toString(), "Google Safe Browsing detected a potentially dangerous website.")
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                if (newProgress == 100) addressBar.setText(view.url ?: "")
            }
        }
        webView.setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
            pendingDownloadUrl = url
            createDownloadDocument.launch(URLUtil.guessFileName(url, contentDisposition, mimeType))
        })

        findViewById<TextView>(R.id.goButton).setOnClickListener { navigateFromAddressBar() }
        engineButton.setOnClickListener {
            searchEngine = if (searchEngine == "Google") "Bing" else "Google"
            engineButton.text = searchEngine
            addressBar.hint = "Search $searchEngine or enter address"
        }
        protectionButton.setOnClickListener { showProtectionDialog() }
        addressBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                navigateFromAddressBar(); true
            } else false
        }
        findViewById<TextView>(R.id.backButton).setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        findViewById<TextView>(R.id.forwardButton).setOnClickListener { if (webView.canGoForward()) webView.goForward() }
        findViewById<TextView>(R.id.reloadButton).setOnClickListener { webView.reload() }
        findViewById<TextView>(R.id.homeButton).setOnClickListener { webView.loadUrl(homeUrl()) }

        contentBlocker.updateLists { success, count ->
            runOnUiThread {
                if (success) Toast.makeText(this, "Protection lists updated: $count domains", Toast.LENGTH_SHORT).show()
                updateProtectionLabel()
            }
        }
        if (savedInstanceState == null) webView.loadUrl(homeUrl()) else webView.restoreState(savedInstanceState)
    }

    private fun updateProtectionLabel() {
        protectionButton.text = if (contentBlocker.enabled) "🛡 ON" else "🛡 OFF"
    }

    private fun showProtectionDialog() {
        val enabled = contentBlocker.enabled
        AlertDialog.Builder(this)
            .setTitle("SuSu Protection")
            .setMessage(
                "Ad and tracker blocking: ${if (enabled) "ON" else "OFF"}\n" +
                "Blocked requests this session: ${contentBlocker.blockedRequests()}\n\n" +
                "HTTPS certificate validation and Google Safe Browsing remain enabled. " +
                "Open-source filter rules are processed on this device."
            )
            .setPositiveButton(if (enabled) "Turn off" else "Turn on") { _, _ ->
                contentBlocker.enabled = !enabled
                getPreferences(MODE_PRIVATE).edit().putBoolean("protection_enabled", contentBlocker.enabled).apply()
                updateProtectionLabel()
                webView.reload()
            }
            .setNeutralButton("Update lists") { _, _ ->
                Toast.makeText(this, "Updating protection lists…", Toast.LENGTH_SHORT).show()
                contentBlocker.updateLists { success, count ->
                    runOnUiThread {
                        Toast.makeText(this,
                            if (success) "Updated: $count domains" else "Update failed; previous rules retained",
                            Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Clear browsing data") { _, _ ->
                webView.clearHistory()
                webView.clearCache(true)
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                Toast.makeText(this, "History, cache and cookies cleared", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showBlockedPage(url: String, reason: String = "This address matches a locally stored block rule.") {
        val safeUrl = url.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val safeReason = reason.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val html = """
            <html><meta name="viewport" content="width=device-width,initial-scale=1">
            <body style="background:#101827;color:#eef4ff;font-family:sans-serif;padding:28px">
            <h2>🛡 Website blocked</h2><p>$safeReason</p>
            <p style="word-break:break-all;color:#aab6c8">$safeUrl</p>
            <p>SuSu Browser protection prevented this navigation.</p>
            </body></html>
        """.trimIndent()
        webView.loadDataWithBaseURL("https://susu-browser.invalid/", html, "text/html", "UTF-8", null)
    }

    private fun homeUrl() = if (searchEngine == "Google") "https://www.google.com/" else "https://www.bing.com/"

    private fun navigateFromAddressBar() {
        val raw = addressBar.text.toString().trim()
        if (raw.isEmpty()) return
        val target = if (raw.contains(" ") || (!raw.contains(".") && !raw.startsWith("http"))) {
            val encoded = Uri.encode(raw)
            if (searchEngine == "Google") "https://www.google.com/search?q=$encoded"
            else "https://www.bing.com/search?q=$encoded"
        } else {
            val candidate = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            val scheme = Uri.parse(candidate).scheme
            if (scheme != "https" && scheme != "http") return
            candidate
        }
        if (contentBlocker.isBlocked(target)) showBlockedPage(target) else webView.loadUrl(target)
    }

    private fun downloadToUri(url: String, targetUri: Uri) {
        Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show()
        downloadExecutor.execute {
            val temporary = File(cacheDir, "susu-download-${System.nanoTime()}.part")
            try {
                val result = NativeDownload.downloadHttpNative(url, temporary.absolutePath, 8)
                if (result != "OK") error(result)
                contentResolver.openOutputStream(targetUri)?.use { output ->
                    temporary.inputStream().use { input -> input.copyTo(output) }
                } ?: error("Unable to open destination")
                runOnUiThread { Toast.makeText(this, "Download completed", Toast.LENGTH_LONG).show() }
            } catch (error: Exception) {
                runOnUiThread { Toast.makeText(this, "Download failed: ${error.message}", Toast.LENGTH_LONG).show() }
            } finally { temporary.delete() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        downloadExecutor.shutdown()
        webView.destroy()
        super.onDestroy()
    }
}
