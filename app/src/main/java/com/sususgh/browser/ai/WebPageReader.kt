package com.sususgh.browser.ai

import org.jsoup.Jsoup
import java.net.InetAddress
import java.net.URI

data class ReadWebPage(
    val title: String,
    val url: String,
    val text: String
)

object WebPageReader {
    fun read(url: String): ReadWebPage {
        val uri = URI(url)
        require(uri.scheme.equals("https", ignoreCase = true)) { "自动读取只允许 HTTPS 页面" }
        require(uri.userInfo == null && !uri.host.isNullOrBlank()) { "网页地址格式无效" }
        require(isPublicHost(uri.host)) { "出于安全考虑，不能读取指向本机或局域网的网页地址" }

        val response = Jsoup.connect(uri.toASCIIString())
            .userAgent("SuSuBrowser/0.3 (Android; page reader)")
            .timeout(15_000)
            .maxBodySize(1_000_000)
            .followRedirects(false)
            .ignoreHttpErrors(true)
            .execute()

        require(response.statusCode() in 200..299) {
            if (response.statusCode() in 300..399) "网页重定向已停止，避免跳转到未验证地址"
            else "网页返回 HTTP ${response.statusCode()}"
        }
        require(response.contentType()?.contains("text/html", ignoreCase = true) == true) {
            "该来源不是 HTML 网页，无法提取正文"
        }

        val document = response.parse()
        val text = document.body()?.text().orEmpty().take(12_000)
        require(text.isNotBlank()) { "网页没有可提取的正文" }
        val finalUrl = response.url().toExternalForm()
        return ReadWebPage(document.title().ifBlank { finalUrl }, finalUrl, text)
    }

    private fun isPublicHost(host: String): Boolean {
        return try {
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.all { address ->
                    !address.isAnyLocalAddress &&
                        !address.isLoopbackAddress &&
                        !address.isLinkLocalAddress &&
                        !address.isSiteLocalAddress &&
                        !address.isMulticastAddress
                }
        } catch (_: Exception) {
            false
        }
    }
}
