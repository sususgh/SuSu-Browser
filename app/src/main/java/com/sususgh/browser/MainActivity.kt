package com.sususgh.browser

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import android.content.Intent
import org.json.JSONObject
import org.json.JSONTokener
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.sususgh.browser.ai.SearxngClient
import com.sususgh.browser.download.NativeDownload
import com.sususgh.browser.security.ContentBlocker
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var addressBar: EditText
    private lateinit var engineButton: TextView
    private lateinit var protectionButton: TextView
    private lateinit var aiButton: TextView
    private lateinit var progress: ProgressBar
    private lateinit var contentBlocker: ContentBlocker
    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private val aiSearchExecutor = Executors.newSingleThreadExecutor()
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
        aiButton = findViewById(R.id.aiButton)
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
        aiButton.setOnClickListener { showAiMenu() }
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


    private fun showAiMenu() {
        val actions = arrayOf("AI 网页搜索", "提取当前网页供 AI 阅读", "配置搜索服务")
        AlertDialog.Builder(this)
            .setTitle("SuSu AI Search")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> promptAiSearch()
                    1 -> extractCurrentPageForAi()
                    2 -> configureSearchService()
                }
            }
            .show()
    }

    private fun configureSearchService() {
        val input = EditText(this).apply {
            hint = "https://your-searxng-instance.example"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setText(getPreferences(MODE_PRIVATE).getString("searxng_instance", ""))
        }
        AlertDialog.Builder(this)
            .setTitle("配置免费 SearXNG 搜索实例")
            .setMessage("填写你自己部署或信任的 SearXNG HTTPS 地址。浏览器不会默认连接未知的第三方服务。")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val value = input.text.toString().trim().trimEnd('/')
                if (value.startsWith("https://")) {
                    getPreferences(MODE_PRIVATE).edit().putString("searxng_instance", value).apply()
                    Toast.makeText(this, "搜索服务已保存", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "请填写有效的 HTTPS 地址", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun promptAiSearch() {
        val instance = getPreferences(MODE_PRIVATE).getString("searxng_instance", "").orEmpty()
        if (instance.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("尚未配置搜索服务")
                .setMessage("先配置一个支持 JSON 输出的 SearXNG 实例，之后即可进行 AI 友好的网页搜索。")
                .setNegativeButton("稍后", null)
                .setPositiveButton("现在配置") { _, _ -> configureSearchService() }
                .show()
            return
        }
        val queryInput = EditText(this).apply {
            hint = "输入要研究的问题"
            minLines = 1
        }
        AlertDialog.Builder(this)
            .setTitle("AI 网页搜索")
            .setView(queryInput)
            .setNegativeButton("取消", null)
            .setPositiveButton("搜索") { _, _ ->
                val query = queryInput.text.toString().trim()
                if (query.isNotBlank()) runAiWebSearch(instance, query)
            }
            .show()
    }

    private fun runAiWebSearch(instance: String, query: String) {
        aiButton.isEnabled = false
        Toast.makeText(this, "正在搜索网页…", Toast.LENGTH_SHORT).show()
        aiSearchExecutor.execute {
            try {
                val results = SearxngClient.search(instance, query)
                runOnUiThread {
                    aiButton.isEnabled = true
                    if (results.isEmpty()) {
                        AlertDialog.Builder(this).setTitle("没有搜索结果")
                            .setMessage("搜索服务没有返回可用结果，请检查实例配置或更换搜索源。")
                            .setPositiveButton("确定", null).show()
                        return@runOnUiThread
                    }
                    val labels = results.mapIndexed { index, item ->
                        "${index + 1}. ${item.title}\n${item.snippet}\n${item.url}"
                    }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("搜索结果 · ${results.size} 条")
                        .setItems(labels) { _, index -> webView.loadUrl(results[index].url) }
                        .setPositiveButton("完成", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    aiButton.isEnabled = true
                    AlertDialog.Builder(this).setTitle("AI 搜索失败")
                        .setMessage(error.message ?: "未知错误")
                        .setPositiveButton("确定", null).show()
                }
            }
        }
    }

    @SuppressLint("JavascriptInterface")
    private fun extractCurrentPageForAi() {
        val script = """
            (function() {
              var text = document.body ? (document.body.innerText || '') : '';
              return JSON.stringify({
                title: document.title || '',
                url: location.href,
                text: text.slice(0, 24000)
              });
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { encoded ->
            try {
                val decoded = JSONTokener(encoded).nextValue() as? String
                    ?: throw IllegalStateException("无法读取网页内容")
                val page = JSONObject(decoded)
                val title = page.optString("title")
                val url = page.optString("url")
                val body = page.optString("text")
                val context = "# ${title}\n\n来源：${url}\n\n${body}\n\n---\n由 SuSu Browser 提取；请 AI 对正文进行分析并保留来源链接。"
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("SuSu AI Web Context", context))
                AlertDialog.Builder(this)
                    .setTitle("网页内容已提取")
                    .setMessage("已提取当前页面正文（最多 24,000 字符），并复制为 Markdown 格式。可粘贴到 DeepSeek 或其他 AI。\n\n来源：${url}")
                    .setPositiveButton("分享给 AI") { _, _ ->
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, title)
                            putExtra(Intent.EXTRA_TEXT, context)
                        }
                        startActivity(Intent.createChooser(send, "发送网页上下文"))
                    }
                    .setNegativeButton("关闭", null)
                    .show()
            } catch (error: Exception) {
                Toast.makeText(this, "网页提取失败：${error.message}", Toast.LENGTH_LONG).show()
            }
        }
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
        aiSearchExecutor.shutdown()
        webView.destroy()
        super.onDestroy()
    }
}
