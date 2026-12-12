package com.glorygem.educollector.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 외부 요청(블로킹 — IO 디스패처에서 부른다). 타임아웃·User-Agent·ETag 조건부 요청. */
object Http {
    private const val UA = "Mozilla/5.0 (Linux; Android) EduCollector/1.0"

    // 식별 문구가 붙은 User-Agent 에 500 을 주는 사이트(온오프믹스 실측)는 기본값만 보낸다.
    internal fun uaFor(url: String) = if (Regex("""^https?://([^/]+\.)?onoffmix\.com""").containsMatchIn(url)) "Mozilla/5.0" else UA

    class Response(val notModified: Boolean, val text: String, val etag: String?)

    fun get(url: String, headers: Map<String, String> = emptyMap(), etag: String? = null, timeoutMs: Int = 20_000): Response {
        val conn = open(url, "GET", headers, timeoutMs)
        if (etag != null) conn.setRequestProperty("If-None-Match", etag)
        return conn.use {
            val code = it.responseCode
            if (code == 304) return Response(true, "", etag)
            if (code !in 200..299) throw IOException("GET ${short(url)} → HTTP $code")
            Response(false, it.inputStream.bufferedReader().use { r -> r.readText() }, it.getHeaderField("ETag"))
        }
    }

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 20_000): String {
        val conn = open(url, "POST", headers + ("Content-Type" to "application/json"), timeoutMs)
        return conn.use {
            it.doOutput = true
            it.outputStream.use { o -> o.write(body.toByteArray()) }
            val code = it.responseCode
            if (code !in 200..299) throw IOException("POST ${short(url)} → HTTP $code")
            it.inputStream.bufferedReader().use { r -> r.readText() }
        }
    }

    private fun open(url: String, method: String, headers: Map<String, String>, timeoutMs: Int): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", uaFor(url))
        conn.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        return conn
    }

    private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T = try { block(this) } finally { disconnect() }

    private fun short(url: String) = url.substringBefore('?').take(80)
}
