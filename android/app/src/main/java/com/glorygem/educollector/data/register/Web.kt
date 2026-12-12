package com.glorygem.educollector.data.register

import com.glorygem.educollector.data.Http
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/** 신청용 HTTP: 쿠키를 들고 다니는 세션(리다이렉트도 직접 따라가며 쿠키를 받는다). */
object Web {
    class Res(val code: Int, val text: String, val url: String) {
        val ok get() = code in 200..299
    }

    class Session(private val defaults: Map<String, String> = emptyMap()) {
        /** 도메인 → (이름 → 값) */
        private val jar = linkedMapOf<String, LinkedHashMap<String, String>>()

        /** WebView 로그인 쿠키("a=b; c=d")를 넣는다. */
        fun seed(host: String, cookieHeader: String) {
            cookieHeader.split(';').forEach { p ->
                val i = p.indexOf('=')
                if (i > 0) jar.getOrPut(host) { linkedMapOf() }[p.substring(0, i).trim()] = p.substring(i + 1).trim()
            }
        }

        private fun cookieFor(host: String) = jar.filterKeys { host == it || host.endsWith(".$it") }
            .values.flatMap { it.entries }.joinToString("; ") { "${it.key}=${it.value}" }

        private fun store(host: String, conn: HttpURLConnection) {
            val lines = conn.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value }
            for (line in lines) {
                val parts = line.split(';')
                val pair = parts.first()
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val domain = parts.drop(1).map { it.trim() }.firstOrNull { it.startsWith("domain=", true) }
                    ?.substringAfter('=')?.trimStart('.')?.lowercase() ?: host
                jar.getOrPut(domain) { linkedMapOf() }[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
            }
        }

        fun request(
            url: String,
            method: String = "GET",
            headers: Map<String, String> = emptyMap(),
            body: ByteArray? = null,
            timeoutMs: Int = 20_000,
        ): Res {
            var cur = URL(url)
            var m = method
            var b = body
            repeat(8) {
                val conn = cur.openConnection() as HttpURLConnection
                try {
                    conn.instanceFollowRedirects = false
                    conn.requestMethod = m
                    conn.connectTimeout = timeoutMs
                    conn.readTimeout = timeoutMs
                    conn.setRequestProperty("User-Agent", Http.uaFor(cur.toString()))
                    conn.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
                    (defaults + headers).forEach { (k, v) -> if (b != null || !k.equals("Content-Type", true)) conn.setRequestProperty(k, v) }
                    cookieFor(cur.host.lowercase()).takeIf { it.isNotEmpty() }?.let { conn.setRequestProperty("Cookie", it) }
                    if (b != null) {
                        conn.doOutput = true
                        conn.outputStream.use { it.write(b) }
                    }
                    val code = conn.responseCode
                    store(cur.host.lowercase(), conn)
                    val loc = conn.getHeaderField("Location")
                    if (code in 300..399 && loc != null) {
                        cur = URL(cur, loc)
                        if (code != 307 && code != 308) {
                            m = "GET"
                            b = null
                        }
                        return@repeat
                    }
                    val stream = if (code >= 400) conn.errorStream else conn.inputStream
                    return Res(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty(), cur.toString())
                } finally {
                    conn.disconnect()
                }
            }
            throw IOException("리다이렉트가 너무 많음: ${url.take(80)}")
        }

        fun text(url: String): String {
            val r = request(url)
            if (!r.ok) throw IOException("GET ${url.substringBefore('?').take(80)} → HTTP ${r.code}")
            return r.text
        }
    }

    fun formUrlEncoded(params: List<Pair<String, String>>): ByteArray =
        params.joinToString("&") { (k, v) -> "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray()

    /** multipart/form-data 본문 → (Content-Type, 바이트) */
    fun multipart(fields: List<Pair<String, String>>): Pair<String, ByteArray> {
        val boundary = "----EduCollector${UUID.randomUUID().toString().replace("-", "")}"
        val sb = StringBuilder()
        for ((k, v) in fields) {
            sb.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n")
                .append(v).append("\r\n")
        }
        sb.append("--").append(boundary).append("--\r\n")
        return "multipart/form-data; boundary=$boundary" to sb.toString().toByteArray()
    }
}
