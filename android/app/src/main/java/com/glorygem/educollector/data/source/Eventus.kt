package com.glorygem.educollector.data.source

import com.glorygem.educollector.data.Http
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.parseIso
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * 이벤터스(event-us.kr) — 사이트 검색이 쓰는 검색 엔진 API.
 * 공개·진행 중, 무료, 온라인(online|hybrid), 신청 마감 전인 행사만 묻는다.
 */
object Eventus {
    private const val API = "https://api.event-us.kr/api/v1/engine/search"

    fun searchBody(page: Int, size: Int, now: Instant): String {
        val from = now.truncatedTo(ChronoUnit.SECONDS).toString().replace("Z", "+00:00")
        fun f(k: String, v: Any) = JSONObject().put(k, v)
        val filters = JSONArray()
            .put(f("state", "Start"))
            .put(f("disclosure_status", "open"))
            .put(f("is_ignore", "false"))
            .put(f("payway", "false"))
            .put(f("event_system_type", JSONArray().put("online").put("hybrid")))
            .put(f("register_due_date", JSONObject().put("from", from)))
        return JSONObject()
            .put("query", "")
            .put("page", JSONObject().put("current", page).put("size", size))
            .put("filters", JSONObject().put("all", filters))
            .put("sort", JSONArray())
            .toString()
    }

    private fun raw(r: JSONObject, k: String): Any? = r.optJSONObject(k)?.let { if (it.isNull("raw")) null else it.opt("raw") }
    private fun rawStr(r: JSONObject, k: String): String? = raw(r, k)?.toString()?.takeIf { it.isNotBlank() }

    /** 검색 결과 한 건 → 강의(받지 않을 것이면 null). */
    fun toLecture(r: JSONObject, interest: Interest = Interest()): Lecture? {
        val type = rawStr(r, "event_type")
        val category = rawStr(r, "category")
        val title = rawStr(r, "title")?.trim() ?: return null
        val tagsRaw = raw(r, "tags") as? JSONArray
        val tags = if (tagsRaw == null) emptyList() else (0 until tagsRaw.length()).map { tagsRaw.optString(it) }.filter(String::isNotBlank)
        if (type !in Rules.eventusEventTypes) return null
        // IT 분야는 그대로, 그 밖의 분야는 제목·태그·분야에 관심 키워드가 있을 때만.
        val itCategory = interest.includeIt && category in Rules.eventusCategories
        if (!itCategory && !interest.matches("$title ${tags.joinToString(" ")} ${category.orEmpty()}")) return null
        if (interest.excludeTitle.containsMatchIn(title)) return null
        val start = parseIso(rawStr(r, "start_date"))
        val end = parseIso(rawStr(r, "close_date"))
        if (!Rules.isShortLecture(start, end)) return null
        val id = rawStr(r, "id") ?: return null
        return Lecture(
            source = "eventus",
            title = title,
            url = "https://event-us.kr/${rawStr(r, "subdomain")}/event/$id",
            host = rawStr(r, "app_title").orEmpty(),
            tags = listOfNotNull("온라인", "무료", type, category) + tags.take(5),
            dateKind = "일시",
            start = start,
            end = end,
            lectureStart = start,
            lectureEnd = end,
            registerDue = parseIso(rawStr(r, "register_due_date")),
            externalApply = rawStr(r, "reception_type") == "external",
        )
    }

    fun collect(interest: Interest = Interest(), now: Instant = Instant.now(), maxPages: Int = 6): List<Lecture> {
        val out = mutableListOf<Lecture>()
        for (page in 1..maxPages) {
            val text = Http.postJson(
                API, searchBody(page, 50, now),
                mapOf("Origin" to "https://event-us.kr", "Referer" to "https://event-us.kr/search"),
            )
            val j = JSONObject(text)
            val results = j.optJSONArray("results") ?: JSONArray()
            for (i in 0 until results.length()) results.optJSONObject(i)?.let { toLecture(it, interest) }?.let(out::add)
            val totalPages = j.optJSONObject("meta")?.optJSONObject("page")?.optInt("total_pages") ?: 0
            if (page >= totalPages) break
        }
        return out
    }
}
