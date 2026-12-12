package com.glorygem.educollector.data

import android.content.Context
import android.util.Log
import com.glorygem.educollector.ui.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 텔레그램 알림. 서버 없이 기기에서 봇 API(sendMessage)로 바로 보낸다.
 * 봇 토큰은 기기 보안 저장소(Secrets), 받을 채팅 ID 는 설정에 둔다. 메시지 형식은 서버(notify/messages.mjs)와 같다.
 */
object Telegram {
    private const val TAG = "Telegram"
    private const val MAX = 3900

    data class Config(val token: String, val chatIds: List<String>) {
        val isSet get() = token.isNotBlank() && chatIds.isNotEmpty()
    }

    fun config(context: Context): Config {
        val prefs = Prefs.get(context)
        return Config(Secrets.get(context, Secrets.TELEGRAM_TOKEN), parseChatIds(prefs.telegramChatIds))
    }

    fun parseChatIds(text: String) = text.split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    // ---- API ----

    private fun api(token: String, method: String, body: JSONObject): JSONObject {
        val conn = URL("https://api.telegram.org/bot$token/$method").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val j = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
            // 토큰은 오류 메시지에 넣지 않는다.
            if (!j.optBoolean("ok")) throw IOException("텔레그램 $method 실패(HTTP $code): ${j.optString("description").ifEmpty { "응답 없음" }}")
            return j
        } finally {
            conn.disconnect()
        }
    }

    /** 긴 메시지는 줄 단위로 나눠 보낸다. */
    internal fun chunks(html: String): List<String> {
        if (html.length <= MAX) return listOf(html)
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (line in html.split('\n')) {
            if (sb.isNotEmpty() && sb.length + line.length + 1 > MAX) {
                out += sb.toString()
                sb.clear()
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line.take(MAX))
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    fun sendBlocking(cfg: Config, html: String) {
        for (chat in cfg.chatIds) for (part in chunks(html)) {
            api(cfg.token, "sendMessage", JSONObject()
                .put("chat_id", chat).put("text", part).put("parse_mode", "HTML").put("disable_web_page_preview", true))
        }
    }

    /** 켜져 있고 설정이 있으면 보낸다. 실패해도 수집·알림을 막지 않는다(로그만). 보냈으면 true. */
    suspend fun notify(context: Context, html: String?): Boolean = withContext(Dispatchers.IO) {
        if (html.isNullOrBlank() || !Prefs.get(context).telegramEnabled) return@withContext false
        val cfg = config(context)
        if (!cfg.isSet) return@withContext false
        try {
            sendBlocking(cfg, html)
            true
        } catch (e: Exception) {
            Log.w(TAG, e.message ?: "전송 실패")
            false
        }
    }

    /** 봇에게 말을 건 채팅(최근 업데이트)에서 채팅 ID 찾기. (id, 이름) */
    fun findChats(token: String): List<Pair<String, String>> {
        val res = api(token, "getUpdates", JSONObject().put("timeout", 0).put("limit", 100))
        val arr = res.optJSONArray("result") ?: return emptyList()
        val found = linkedMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val u = arr.optJSONObject(i) ?: continue
            val chat = (u.optJSONObject("message") ?: u.optJSONObject("edited_message") ?: u.optJSONObject("my_chat_member")
                ?: u.optJSONObject("callback_query")?.optJSONObject("message"))?.optJSONObject("chat") ?: continue
            val name = chat.optString("title").ifEmpty { listOf(chat.optString("first_name"), chat.optString("last_name")).filter { it.isNotEmpty() }.joinToString(" ") }
                .ifEmpty { chat.optString("username") }
            found[chat.optLong("id").toString()] = name
        }
        return found.map { it.key to it.value }
    }

    // ---- 메시지(HTML) ----

    fun h(s: String?) = s.orEmpty().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val SOURCE = mapOf("dev-event" to "Dev-Event", "eventus" to "이벤터스", "onoffmix" to "온오프믹스")
    private fun sourceLabel(e: Lecture) = e.sources.map { SOURCE[it] ?: it }.distinct().joinToString("·")

    private fun whenLine(e: Lecture): String {
        val parts = mutableListOf(Fmt.dateTime(e.lectureAt)?.let { "🗓 강의 ${h(it)}" } ?: "🗓 강의 일시는 페이지 참고")
        val due = e.deadline
        if (due != null && due != e.lectureAt) Fmt.dateTime(due)?.let { parts += "⏰ 마감 ${h(it)}" }
        return parts.joinToString("  ")
    }

    private fun eventLine(e: Lecture): String {
        val tags = e.tags.filterNot { it == "무료" || it == "온라인" }.take(3).joinToString(" · ")
        return "• <a href=\"${h(e.url)}\">${h(e.title)}</a>\n   ${h(e.host.ifBlank { sourceLabel(e) })}${if (tags.isNotEmpty()) " · ${h(tags)}" else ""}\n   ${whenLine(e)}"
    }

    private fun registeredLine(e: Lecture): String {
        val time = Fmt.dateTime(e.lectureAt)?.let { "${h(it)} " }.orEmpty()
        val confirm = e.reg?.confirmUrl?.let { " · <a href=\"${h(it)}\">신청 내역</a>" }.orEmpty()
        return "• $time<a href=\"${h(e.url)}\">${h(e.title)}</a>$confirm"
    }

    private fun manualLine(e: Lecture): String {
        val due = Fmt.dateTime(e.deadline)?.let { "⏰ ${h(it)}까지 · " }.orEmpty()
        return "• <a href=\"${h(e.reg?.applyUrl ?: e.url)}\">${h(e.title)}</a>\n   $due${h(e.reg?.reason ?: "직접 신청 필요")}"
    }

    fun newLecturesMessage(list: List<Lecture>) =
        if (list.isEmpty()) null else "🆕 <b>무료 온라인 강의 ${list.size}건</b>\n\n${list.joinToString("\n\n") { eventLine(it) }}"

    fun newReplaysMessage(list: List<Replay>) = if (list.isEmpty()) null else
        "🎥 <b>새 다시보기 ${list.size}건</b>\n\n" + list.take(20).joinToString("\n") { r ->
            "• <a href=\"${h(r.playlists.firstOrNull()?.url ?: r.pageUrl)}\">${h(r.title)}</a> — ${h(r.host)}"
        }

    fun registrationsMessage(done: List<Lecture>, manual: List<Lecture>): String? {
        if (done.isEmpty() && manual.isEmpty()) return null
        val parts = mutableListOf("📋 <b>자동 신청 결과</b>")
        if (done.isNotEmpty()) parts += "<b>✅ 자동 신청 완료 ${done.size}건</b>\n${done.joinToString("\n") { registeredLine(it) }}"
        if (manual.isNotEmpty()) parts += "<b>✋ 직접 신청 필요 ${manual.size}건</b>\n${manual.joinToString("\n") { manualLine(it) }}"
        return parts.joinToString("\n\n")
    }

    /** 아침 정리: 오늘·내일 강의, 오늘 마감, 새 강의, 신청 결과, 새 다시보기. */
    fun digestMessage(day: Queries.Day, fresh: List<Lecture>, done: List<Lecture>, manual: List<Lecture>, replays: List<Replay>): String? {
        fun agenda(e: Lecture): String {
            val mark = when {
                e.reg?.isDone == true -> "✅ "
                e.reg?.needsManual == true -> "✋ "
                else -> ""
            }
            return "• $mark${Fmt.time(e.lectureAt).let { if (it.isEmpty()) "" else "$it " }}<a href=\"${h(e.url)}\">${h(e.title)}</a>"
        }
        val parts = mutableListOf("☀️ <b>${h(Fmt.dateTime(System.currentTimeMillis())?.substringBefore(' ') ?: "")} 무료 강의 정리</b>")
        if (day.today.isNotEmpty()) parts += "<b>📌 오늘 강의</b>\n${day.today.joinToString("\n") { agenda(it) }}"
        if (day.tomorrow.isNotEmpty()) parts += "<b>🗓 내일 강의</b>\n${day.tomorrow.joinToString("\n") { agenda(it) }}"
        if (day.closing.isNotEmpty()) parts += "<b>⏰ 오늘 신청 마감</b>\n${day.closing.joinToString("\n") { "• <a href=\"${h(it.url)}\">${h(it.title)}</a> — ${Fmt.time(it.deadline)}까지" }}"
        if (fresh.isNotEmpty()) parts += "<b>🆕 새 강의 ${fresh.size}건</b>\n\n${fresh.joinToString("\n\n") { eventLine(it) }}"
        if (done.isNotEmpty()) parts += "<b>✅ 자동 신청 완료 ${done.size}건</b>\n${done.joinToString("\n") { registeredLine(it) }}"
        if (manual.isNotEmpty()) parts += "<b>✋ 직접 신청 필요 ${manual.size}건</b>\n${manual.take(20).joinToString("\n") { manualLine(it) }}"
        if (replays.isNotEmpty()) newReplaysMessage(replays)?.let { parts += it }
        return if (parts.size == 1) null else parts.joinToString("\n\n")
    }
}
