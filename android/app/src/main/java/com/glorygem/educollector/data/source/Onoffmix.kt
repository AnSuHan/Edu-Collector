package com.glorygem.educollector.data.source

import com.glorygem.educollector.data.Http
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.kst
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 온오프믹스(onoffmix.com) — 사이트 검색이 쓰는 목록 API(HTML 조각을 JSON 으로 준다).
 * 신청 마감은 목록에 없어 새로 찾은 행사만 상세 페이지에서 읽는다.
 */
object Onoffmix {
    private const val BASE = "https://onoffmix.com"

    data class Item(
        val no: String,
        val title: String,
        val dateText: String,
        val place: String,
        val free: Boolean,
        val category: String,
        val tags: List<String>,
        val start: Long?,
        val end: Long?,
    )

    fun decode(s: String?) = (s ?: "")
        .replace(Regex("&#0?39;"), "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .trim()

    private val DATE = Regex("""(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*(\d{1,2}):(\d{2})(?:\s*~\s*(?:(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*)?(\d{1,2}):(\d{2}))?""")

    /** '2026.12.16 (수) 14:00 ~ 15:30' / '2026.12.14 (월) 13:00 ~ 2026.12.16 (수) 16:30' */
    fun parseDate(text: String): Pair<Long?, Long?> {
        val m = DATE.find(text) ?: return null to null
        val g = m.groupValues.map { it.toIntOrNull() }
        val start = kst(g[1]!!, g[2]!!, g[3]!!, g[4]!!, g[5]!!)
        val end = if (g[9] != null) kst(g[6] ?: g[1]!!, g[7] ?: g[2]!!, g[8] ?: g[3]!!, g[9]!!, g[10]!!) else null
        return start to end
    }

    fun parseList(html: String): List<Item> = html.split("<li>").drop(1).mapNotNull { li ->
        val no = Regex("href='/event/(\\d+)'").find(li)?.groupValues?.get(1) ?: return@mapNotNull null // 광고 카드
        val dateText = decode(Regex("list_date_place'>[\\s\\S]*?class='date'>([^<]*)").find(li)?.groupValues?.get(1))
        val (start, end) = parseDate(dateText)
        Item(
            no = no,
            title = decode(Regex("<h5 class='title[^']*' title='([^']*)'").find(li)?.groupValues?.get(1)),
            dateText = dateText,
            place = decode(Regex("class='place'>([^<]*)").find(li)?.groupValues?.get(1)),
            free = li.contains("payment_type free"),
            category = decode(Regex("class='category_type'>([^<]*)").find(li)?.groupValues?.get(1)),
            tags = Regex("class=\"tag\"[^>]*>#([^<]+)<").findAll(li).map { decode(it.groupValues[1]) }.toList(),
            start = start,
            end = end,
        )
    }

    private val ONLINE_HINT = Regex("온라인|웨비나|webinar|zoom|줌|라이브|live|유튜브|youtube", RegexOption.IGNORE_CASE)

    /** 무료 온라인 강의이고 관심 분야(기본: IT)인지. */
    fun isWanted(it: Item, interest: Interest = Interest()): Boolean {
        if (!it.free || it.start == null) return false
        val online = it.place == "온라인" || (Regex("장소없음|미정").containsMatchIn(it.place) && ONLINE_HINT.containsMatchIn(it.title))
        if (!online) return false
        if (!Regex("강연|세미나|교육|워크숍|컨퍼런스|포럼|기타").containsMatchIn(it.category)) return false
        if (!interest.matches("${it.title} ${it.tags.joinToString(" ")}")) return false
        if (interest.excludeTitle.containsMatchIn(it.title)) return false
        return Rules.isShortLecture(it.start, it.end)
    }

    data class Detail(val lectureStart: Long? = null, val lectureEnd: Long? = null, val registerDue: Long? = null, val host: String? = null)

    /** 상세 페이지 → 강의 일시(JSON-LD)·주최·신청 마감('… 까지 신청가능'). */
    fun parseDetail(html: String): Detail {
        var d = Detail()
        LectureTime.jsonLdEvents(html).firstOrNull()?.let { ev ->
            d = d.copy(lectureStart = ev.start, lectureEnd = ev.end, host = ev.organizer?.let(::decode))
        }
        Regex("""(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*(\d{1,2}):(\d{2})\s*까지\s*신청가능""").find(html)?.let { m ->
            val v = m.groupValues.drop(1).map { it.toInt() }
            d = d.copy(registerDue = kst(v[0], v[1], v[2], v[3], v[4]))
        }
        return d
    }

    /** 검색어: 일반 강의 형식 + (개발이면) IT 검색어 + 사용자 관심 키워드(최대 10개). */
    fun searchTerms(interest: Interest): List<String> =
        (Rules.onoffmixGeneric + (if (interest.includeIt) Rules.onoffmixKeywords else emptyList()) + interest.keywords.take(10)).distinct()

    fun collect(interest: Interest = Interest(), now: Long = System.currentTimeMillis()): List<Lecture> {
        val found = linkedMapOf<String, Item>()
        val errors = mutableListOf<Exception>()
        val terms = searchTerms(interest)
        for (kw in terms) {
            for (page in 1..Rules.ONOFFMIX_MAX_PAGES) {
                val url = "$BASE/event/main/asd?search_val=${URLEncoder.encode(kw, "UTF-8")}&search_type=evt_title&isFree=Y&order=recent&page=$page"
                val items = try {
                    val res = Http.get(url, mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to "$BASE/event/main"))
                    parseList(JSONObject(res.text).optString("code"))
                } catch (e: Exception) {
                    errors += e
                    break
                }
                for (it in items) {
                    if ((it.end ?: it.start ?: 0) < now) continue
                    if (isWanted(it, interest)) found[it.no] = it
                }
                if (items.size < 20) break
                Thread.sleep(400)
            }
        }
        // 검색어마다 실패했으면 출처 전체 실패로 알린다.
        if (found.isEmpty() && errors.size == terms.size) throw errors.first()
        return found.values.map {
            Lecture(
                source = "onoffmix",
                title = it.title,
                url = "$BASE/event/${it.no}",
                tags = listOf("온라인", "무료", it.category).filter(String::isNotBlank) + it.tags.take(5),
                dateKind = "일시",
                start = it.start,
                end = it.end,
                lectureStart = it.start,
                lectureEnd = it.end,
            )
        }
    }

    /** 새로 저장한 항목만: 상세 페이지에서 신청 마감·주최를 채운다. */
    fun enrich(ev: Lecture) {
        val d = parseDetail(Http.get(ev.url).text)
        if (ev.lectureStart == null) ev.lectureStart = d.lectureStart
        if (ev.lectureEnd == null) ev.lectureEnd = d.lectureEnd
        if (ev.host.isEmpty()) d.host?.let { ev.host = it }
        d.registerDue?.let { ev.registerDue = it }
    }
}
