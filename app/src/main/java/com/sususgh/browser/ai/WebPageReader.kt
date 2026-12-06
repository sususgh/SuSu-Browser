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
        val text = document.body()?.text().orEmpty().take(3_000)
        require(text.isNotBlank()) { "网页没有可提取的正文" }
        val finalUrl = response.url().toExternalForm()
        return ReadWebPage(document.title().ifBlank { finalUrl }, finalUrl, text)
    }

    private fun isPublicHost(host: String): Boolean {
        return try {
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.all { address ->
                if (address.isAnyLocalAddress || address.isLoopbackAddress ||
                    address.isLinkLocalAddress || address.isSiteLocalAddress ||
                    address.isMulticastAddress) {
                    false
                } else {
                    val bytes = address.address.map { it.toInt() and 0xff }
                    if (bytes.size == 4) {
                        val a = bytes[0]
                        val b = bytes[1]
                        val c = bytes[2]
                        !(a == 0 || a == 10 || a == 127 || a >= 224 ||
                            (a == 100 && b in 64..127) ||
                            (a == 169 && b == 254) ||
                            (a == 172 && b in 16..31) ||
                            (a == 192 && b == 168) ||
                            (a == 192 && b == 0 && c == 0) ||
                            (a == 192 && b == 0 && c == 2) ||
                            (a == 198 && b in 18..19) ||
                            (a == 198 && b == 51 && c == 100) ||
                            (a == 203 && b == 0 && c == 113))
                    } else if (bytes.size == 16) {
                        val first = bytes[0]
                        val second = bytes[1]
                        !((first and 0xfe) == 0xfc ||
                            (first == 0xfe && (second and 0xc0) == 0x80) ||
                            first == 0xff)
                    } else {
                        false
                    }
                }
            }
        } catch (_: Exception) {
            false
        }
    }
}
}