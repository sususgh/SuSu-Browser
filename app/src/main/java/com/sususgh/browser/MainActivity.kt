package com.sususgh.browser

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.sususgh.browser.download.NativeDownload
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var addressBar: EditText
    private lateinit var engineButton: TextView
    private lateinit var progress: ProgressBar
    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private var searchEngine = "Google"
    private var pendingDownloadUrl: String? = null

    private val createDownloadDocument =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val url = pendingDownloadUrl
            pendingDownloadUrl = null
            if (uri != null && url != null) downloadToUri(url, uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        webView = findViewById(R.id.webView)
        addressBar = findViewById(R.id.addressBar)
        engineButton = findViewById(R.id.engineButton)
        progress = findViewById(R.id.pageProgress)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.setSupportMultipleWindows(false)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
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
        addressBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                navigateFromAddressBar()
                true
            } else false
        }
        findViewById<TextView>(R.id.backButton).setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        findViewById<TextView>(R.id.forwardButton).setOnClickListener { if (webView.canGoForward()) webView.goForward() }
        findViewById<TextView>(R.id.reloadButton).setOnClickListener { webView.reload() }
        findViewById<TextView>(R.id.homeButton).setOnClickListener { webView.loadUrl(homeUrl()) }
        if (savedInstanceState == null) webView.loadUrl(homeUrl()) else webView.restoreState(savedInstanceState)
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
        webView.loadUrl(target)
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
            } finally {
                temporary.delete()
            }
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
