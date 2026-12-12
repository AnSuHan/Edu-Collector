package com.glorygem.educollector.data.source

import com.glorygem.educollector.data.DAY_MS
import com.glorygem.educollector.data.Http
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.kst
import com.glorygem.educollector.data.parseIso
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.Instant

/**
 * 행사 페이지에서 실제 강의 일시를 읽는다(Dev-Event 는 대개 '접수' 기간만 알려 준다).
 * 1) JSON-LD Event 의 startDate/endDate  2) 본문의 '일시: 2026.12.08(화) 14:00 ~ 16:00' 같은 표기.
 */
object LectureTime {
    data class LdEvent(val start: Long, val end: Long?, val organizer: String?)

    private val LD_RE = Regex("""<script[^>]*application/ld\+json[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)

    /** 페이지의 JSON-LD 중 startDate 가 있는 Event 들. */
    fun jsonLdEvents(html: String): List<LdEvent> {
        val out = mutableListOf<LdEvent>()
        for (m in LD_RE.findAll(html)) {
            val parsed = runCatching { JSONTokener(m.groupValues[1].trim()).nextValue() }.getOrNull() ?: continue
            val items = mutableListOf<JSONObject>()
            fun add(v: Any?) {
                when (v) {
                    is JSONObject -> {
                        items += v
                        v.optJSONArray("@graph")?.let { g -> for (i in 0 until g.length()) add(g.opt(i)) }
                    }
                    is JSONArray -> for (i in 0 until v.length()) add(v.opt(i))
                }
            }
            add(parsed)
            for (o in items) {
                val type = when (val t = o.opt("@type")) {
                    is JSONArray -> (0 until t.length()).joinToString(" ") { t.optString(it) }
                    null -> ""
                    else -> t.toString()
                }
                if (!type.endsWith("Event")) continue
                val start = parseIso(o.optString("startDate").takeIf { it.isNotEmpty() }) ?: continue
                val org = when (val g = o.opt("organizer")) {
                    is JSONObject -> g.optString("name")
                    is JSONArray -> g.optJSONObject(0)?.optString("name")
                    else -> null
                }?.takeIf { it.isNotBlank() }
                out += LdEvent(start, parseIso(o.optString("endDate").takeIf { it.isNotEmpty() }), org)
            }
        }
        return out
    }

    data class Found(val start: Long, val end: Long?)

    private val TEXT_RE = Regex(
        """(?:일시|일정|행사일|웨비나\s*일시|교육\s*일시|날짜|DATE)\s*[:：|]?\s*(?:(\d{4})\s*[.\-년/]\s*)?(\d{1,2})\s*[.\-월/]\s*(\d{1,2})\s*일?\s*(?:\([^)]{1,3}\))?\s*(?:(오전|오후|AM|PM)\s*)?(\d{1,2})?(?::(\d{2})|시)?(?:\s*[~\-–]\s*(?:(오전|오후)\s*)?(\d{1,2})(?::(\d{2})|시))?""",
        RegexOption.IGNORE_CASE,
    )

    /** 본문 텍스트에서 강의 일시를 찾는다. notBefore(신청 마감) 전날보다 이른 날짜는 버린다. */
    fun fromText(html: String, notBefore: Long?, year: Int): Found? {
        val text = html
            .replace(Regex("<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
        for (m in TEXT_RE.findAll(text)) {
            val g = m.groupValues
            val y = g[1].toIntOrNull() ?: year
            val mo = g[2].toInt()
            val d = g[3].toInt()
            if (mo !in 1..12 || d !in 1..31) continue
            var hh = g[5].toIntOrNull()
            if (hh != null && Regex("오후|PM", RegexOption.IGNORE_CASE).matches(g[4]) && hh < 12) hh += 12
            val mm = g[6].toIntOrNull() ?: 0
            val start = kst(y, mo, d, hh ?: 0, if (hh == null) 0 else mm) ?: continue
            if (notBefore != null && start < notBefore - DAY_MS) continue
            var end: Long? = null
            if (hh != null && g[8].isNotEmpty()) {
                var eh = g[8].toInt()
                if ((g[7].ifEmpty { g[4] }).contains("오후") && eh < 12) eh += 12
                end = kst(y, mo, d, eh, g[9].toIntOrNull() ?: 0)
            }
            return Found(start, end)
        }
        return null
    }

    fun lookup(ev: Lecture): Found? {
        val html = Http.get(ev.url, timeoutMs = 15_000).text
        jsonLdEvents(html).firstOrNull()?.let { return Found(it.start, it.end) }
        val ref = ev.registerDue ?: ev.end ?: System.currentTimeMillis()
        val year = Instant.ofEpochMilli(ref).atZone(com.glorygem.educollector.data.KST).year
        return fromText(html, ev.registerDue ?: ev.end.takeIf { ev.dateKind == "접수" }, year)
    }
}
