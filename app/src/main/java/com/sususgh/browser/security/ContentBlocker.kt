package com.sususgh.browser.security

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/** On-device domain filter for WebView requests; supports domain-only AdGuard DNS and hosts rules. */
class ContentBlocker(context: Context) {
    private val cacheFile = File(context.filesDir, "security-domain-rules.txt")
    private val blocked = HashSet<String>()
    private val allowed = HashSet<String>()
    private val blockedCount = AtomicInteger(0)
    @Volatile var enabled: Boolean = true

    @Synchronized fun loadCached() {
        if (cacheFile.isFile) parseInto(cacheFile.readLines())
        if (blocked.isEmpty()) blocked.addAll(listOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "googletagmanager.com", "google-analytics.com", "facebook.net",
            "scorecardresearch.com", "adnxs.com", "taboola.com", "outbrain.com"
        ))
    }

    fun isBlocked(url: String): Boolean {
        if (!enabled) return false
        val host = try { URL(url).host.lowercase().trimEnd('.') } catch (_: Exception) { return false }
        if (host.isBlank()) return false
        synchronized(this) {
            if (allowed.any { host == it || host.endsWith(".$it") }) return false
            val match = blocked.any { host == it || host.endsWith(".$it") }
            if (match) blockedCount.incrementAndGet()
            return match
        }
    }

    fun blockedRequests(): Int = blockedCount.get()

    fun updateLists(onComplete: (Boolean, Int) -> Unit) {
        Thread {
            var success = false
            try {
                val sources = listOf(
                    "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
                    "https://urlhaus.abuse.ch/downloads/hostfile/"
                )
                val allLines = ArrayList<String>()
                for (source in sources) {
                    val connection = URL(source).openConnection() as HttpURLConnection
                    connection.connectTimeout = 12000
                    connection.readTimeout = 20000
                    connection.setRequestProperty("User-Agent", "SuSuBrowser/0.1")
                    try {
                        connection.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                            lines.forEach { allLines.add(it) }
                        }
                    } finally { connection.disconnect() }
                }
                synchronized(this) {
                    blocked.clear()
                    allowed.clear()
                    parseInto(allLines)
                    if (blocked.isNotEmpty()) {
                        cacheFile.writeText(allLines.joinToString("\n"), Charsets.UTF_8)
                        success = true
                    }
                }
            } catch (_: Exception) { /* retain last known-good rules */ }
            val count = synchronized(this) { blocked.size }
            onComplete(success, count)
        }.start()
    }

    @Synchronized private fun parseInto(lines: Iterable<String>) {
        val domainRule = Regex("^\\|\\|([a-zA-Z0-9.-]+)\\^(?:\\$.*)?$")
        val exceptionRule = Regex("^@@\\|\\|([a-zA-Z0-9.-]+)\\^(?:\\$.*)?$")
        val hostsLine = Regex("^(?:0\\.0\\.0\\.0|127\\.0\\.0\\.1)\\s+([a-zA-Z0-9.-]+)(?:\\s+.*)?$")
        for (raw in lines) {
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val exception = exceptionRule.matchEntire(line)
            if (exception != null) { allowed.add(exception.groupValues[1].lowercase().trimEnd('.')); continue }
            val rule = domainRule.matchEntire(line)
            if (rule != null) { blocked.add(rule.groupValues[1].lowercase().trimEnd('.')); continue }
            val host = hostsLine.matchEntire(line)
            if (host != null) blocked.add(host.groupValues[1].lowercase().trimEnd('.'))
        }
    }
}
