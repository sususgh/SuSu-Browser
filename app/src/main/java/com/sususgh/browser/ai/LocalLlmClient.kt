package com.sususgh.browser.ai

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object LocalLlmClient {
    fun chat(
        baseUrl: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        require(model.isNotBlank()) { "请填写模型名称" }
        val base = baseUrl.trim().trimEnd('/')
        require(base.startsWith("https://") || isPrivateLanHttp(base)) {
            "模型地址必须使用 HTTPS；HTTP 仅允许填写 10.x、172.16-31.x、192.168.x 或 127.x 的局域网 IPv4 地址"
        }

        val endpoint = URL("$base/chat/completions")
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("stream", false)
            .put("max_tokens", 1600)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
                .put(JSONObject().put("role", "user").put("content", userPrompt)))

        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "SuSuBrowser/0.3 Android")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val output = StringBuilder()
                val buffer = CharArray(8192)
                while (output.length < 1_500_000) {
                    val count = reader.read(buffer, 0, minOf(buffer.size, 1_500_000 - output.length))
                    if (count < 0) break
                    output.append(buffer, 0, count)
                }
                output.toString()
            }.orEmpty()

            if (status !in 200..299) {
                throw IllegalStateException("模型服务返回 HTTP $status: ${body.take(500)}")
            }
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
                ?: throw IllegalStateException("模型响应缺少 choices 字段")
            val message = choices.optJSONObject(0)?.optJSONObject("message")
            val content = message?.opt("content")
            val answer = when (content) {
                is String -> content
                is JSONArray -> buildString {
                    for (i in 0 until content.length()) {
                        val part = content.optJSONObject(i)
                        append(part?.optString("text").orEmpty())
                    }
                }
                else -> ""
            }.trim()
            if (answer.isBlank()) throw IllegalStateException("模型返回了空内容")
            answer
        } finally {
            connection.disconnect()
        }
    }

    fun chatWithTools(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: JSONArray,
        tools: JSONArray
    ): JSONObject {
        require(model.isNotBlank()) { "请填写模型名称" }
        val base = baseUrl.trim().trimEnd('/')
        require(base.startsWith("https://") || isPrivateLanHttp(base)) {
            "模型地址必须使用 HTTPS；HTTP 仅允许私有局域网 IPv4"
        }
        val endpoint = URL("$base/chat/completions")
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("stream", false)
            .put("max_tokens", 1800)
            .put("messages", messages)
            .put("tools", tools)
            .put("tool_choice", "auto")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("User-Agent", "SuSuBrowser/0.4 Android")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val output = StringBuilder()
                val buffer = CharArray(8192)
                while (output.length < 1_500_000) {
                    val count = reader.read(buffer, 0, minOf(buffer.size, 1_500_000 - output.length))
                    if (count < 0) break
                    output.append(buffer, 0, count)
                }
                output.toString()
            }.orEmpty()
            if (status !in 200..299) {
                val detail = if (body.contains("tool", ignoreCase = true))
                    "；该模型服务可能不支持工具调用" else ""
                throw IllegalStateException("模型服务返回 HTTP $status$detail：${body.take(400)}")
            }
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
                ?: throw IllegalStateException("模型响应缺少 choices 字段")
            return choices.optJSONObject(0)?.optJSONObject("message")
                ?: throw IllegalStateException("模型响应缺少 assistant message")
        } finally {
            connection.disconnect()
        }
    }

    private fun isPrivateLanHttp(value: String): Boolean {
        return try {
            val url = URL(value)
            if (url.protocol != "http" || url.userInfo != null || url.query != null || url.ref != null) return false
            val parts = url.host.split(".").map { it.toIntOrNull() ?: return false }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            val a = parts[0]
            val b = parts[1]
            a == 10 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                a == 127 ||
                (a == 169 && b == 254) ||
                (a == 10 && b == 0 && parts[2] == 2 && parts[3] == 2)
        } catch (_: Exception) {
            false
        }
    }
}
