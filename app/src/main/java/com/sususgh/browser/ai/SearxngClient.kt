package com.sususgh.browser.ai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val engine: String
)

object SearxngClient {
    fun search(instance: String, query: String): List<WebSearchResult> {
        val base = instance.trim().trimEnd('/')
        require(base.startsWith("https://")) { "SearXNG 地址必须使用 HTTPS" }
        require(query.isNotBlank()) { "搜索内容不能为空" }

        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name())
        val endpoint = URL("$base/search?q=$encoded&format=json&language=auto&safesearch=0")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SuSuBrowser/0.2 (Android; AI web search)")
        }

        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("搜索服务返回 HTTP $status: ${body.take(240)}")
            }

            val json = JSONObject(body)
            val array = json.optJSONArray("results") ?: return emptyList()
            return buildList {
                for (index in 0 until minOf(array.length(), 30)) {
                    val item = array.optJSONObject(index) ?: continue
                    val link = item.optString("url")
                    if (!link.startsWith("https://") && !link.startsWith("http://")) continue
                    add(
                        WebSearchResult(
                            title = item.optString("title").ifBlank { link },
                            url = link,
                            snippet = item.optString("content").take(500),
                            engine = item.optString("engine")
                        )
                    )
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
