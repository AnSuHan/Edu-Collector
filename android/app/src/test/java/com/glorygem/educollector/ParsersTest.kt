package com.glorygem.educollector

import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.StoreData
import com.glorygem.educollector.data.parseIso
import com.glorygem.educollector.data.source.DevEvent
import com.glorygem.educollector.data.source.Eventus
import com.glorygem.educollector.data.source.LectureTime
import com.glorygem.educollector.data.source.Onoffmix
import com.glorygem.educollector.data.source.Replays
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 서버 server/test 의 같은 입력으로 앱 포팅이 같은 결과를 내는지 확인한다. */
class ParsersTest {
    private fun ms(iso: String) = parseIso(iso)!!

    private val devEvent = """
## 다시보기 🎥
- __[무시](https://x.test/ignore)__

## `26년 12월`
- __[Google Cloud Fundamentals: Vertex AI](https://www.megazonesoft.com/gcp)__
  - 분류: `온라인`, `무료`, `세미나`, `AI`
  - 주최: 메가존소프트
  - 일시: 12. 05(토) 13:00 ~ 12. 05(토) 15:00
- __[AI와 함께 [스위프 앱 8기]](https://event-us.kr/swypim/event/140684)__
  - 분류: `오프라인`, `온라인`, `유료`, `모임`
  - 주최: 스위프
  - 접수: 11. 20(금) ~ 12. 06(일) 23:30

## `27년 01월`
- __[월간 해커톤](https://daker.ai/h)__
  - 분류: `온라인`, `무료`, `대회`
  - 주최: 데이콘
  - 접수: 12. 02(수) 10:00 ~ 01. 04(월) 10:00

## 지난 행사 기록
- __[옛날](https://x.test/old)__
"""

    @Test
    fun devEventReadme() {
        val (a, b, c) = DevEvent.parse(devEvent).also { assertEquals(3, it.size) }
        assertEquals("Google Cloud Fundamentals: Vertex AI", a.title)
        assertEquals(listOf("온라인", "무료", "세미나", "AI"), a.tags)
        assertEquals("메가존소프트", a.host)
        assertEquals(ms("2026-12-05T13:00:00+09:00"), a.lectureStart)
        assertTrue(a.matched)
        assertEquals("AI와 함께 [스위프 앱 8기]", b.title)
        assertEquals(ms("2026-12-06T23:30:00+09:00"), b.registerDue)
        assertFalse("유료", b.matched)
        assertEquals("연도 넘어감", ms("2026-12-02T10:00:00+09:00"), c.start)
        assertEquals(ms("2027-01-04T10:00:00+09:00"), c.end)
        assertFalse("대회", c.matched)
    }

    @Test
    fun keywordRegexUsesWordBoundaryForShortAbbrev() {
        val re = Rules.keywordRegex(listOf("IT", "AI"))
        assertTrue(re.containsMatchIn("IT 트렌드"))
        assertFalse(re.containsMatchIn("Digital Marketing summit"))
        assertTrue(re.containsMatchIn("생성형AI 활용"))
    }

    @Test
    fun onoffmix() {
        val (s, e) = Onoffmix.parseDate("2026.12.16 (수) 14:00 ~ 15:30")
        assertEquals(ms("2026-12-16T05:00:00Z"), s)
        assertEquals(ms("2026-12-16T06:30:00Z"), e)
        assertEquals(ms("2026-12-16T07:30:00Z"), Onoffmix.parseDate("2026.12.14 (월) 13:00 ~ 2026.12.16 (수) 16:30").second)
        val li = """<li><a href='/event/354515'><h5 class='title' title='AI 에이전트 개발 웨비나'></h5>
    <span class='category_type'>강연/세미나</span><div class='list_date_place'><span class='date'>2026.12.16 (수) 14:00 ~ 15:30</span>
    <span class='place'>온라인</span></div><span class='payment_type free'>무료</span></a></li>"""
        val items = Onoffmix.parseList("<ul>$li<li><a href='https://ad'>광고</a></li></ul>")
        assertEquals(1, items.size)
        val it = items[0]
        assertEquals("354515", it.no)
        assertTrue(Onoffmix.isWanted(it))
        assertFalse(Onoffmix.isWanted(it.copy(place = "서울 강남구")))
        assertFalse(Onoffmix.isWanted(it.copy(title = "부동산 투자 웨비나")))
        val d = Onoffmix.parseDetail("""<script type="application/ld+json">{"@type":"Event","startDate":"2026-12-16T14:00:00+09:00","endDate":"2026-12-16T15:30:00+09:00","organizer":{"name":"잇츠맨"}}</script><span class="etc_group date">2026.12.15 (화) 00:00 까지 신청가능</span>""")
        assertEquals(ms("2026-12-16T05:00:00Z"), d.lectureStart)
        assertEquals("잇츠맨", d.host)
        assertEquals(ms("2026-12-14T15:00:00Z"), d.registerDue)
    }

    @Test
    fun eventusResult() {
        fun r(vararg kv: Pair<String, Any>) = JSONObject().apply { kv.forEach { (k, v) -> put(k, JSONObject().put("raw", v)) } }
        val base = arrayOf(
            "id" to "141669", "subdomain" to "theori", "title" to "해킹 비용이 0에 수렴할 때", "event_type" to "강연/세미나",
            "category" to "IT/프로그래밍", "start_date" to "2026-12-09T10:00:00Z", "close_date" to "2026-12-09T11:30:00Z",
            "register_due_date" to "2026-12-09T07:00:00Z", "reception_type" to "eventus", "app_title" to "Theori",
            "tags" to JSONArray().put("보안"),
        )
        val ev = Eventus.toLecture(r(*base))!!
        assertEquals("https://event-us.kr/theori/event/141669", ev.url)
        assertEquals(ms("2026-12-09T10:00:00Z"), ev.lectureStart)
        assertEquals(ms("2026-12-09T07:00:00Z"), ev.registerDue)
        fun with(k: String, v: Any) = r(*base.map { if (it.first == k) k to v else it }.toTypedArray())
        // IT 분야가 아니면 제목·태그에 IT 키워드가 있어야 한다('보안' 태그도 키워드라 비운다).
        assertNull(Eventus.toLecture(with("category", "마케팅").apply {
            put("title", JSONObject().put("raw", "브랜드 전략")); put("tags", JSONObject().put("raw", JSONArray()))
        }))
        assertNotNull(Eventus.toLecture(with("category", "마케팅").apply { put("title", JSONObject().put("raw", "AI 마케팅 자동화")) }))
        assertNull("장기 과정 제외", Eventus.toLecture(with("close_date", "2027-01-30T00:00:00Z")))
    }

    @Test
    fun lectureTimeFromText() {
        val f = LectureTime.fromText("<p>일시: 2026.12.08(화) 오후 2:00 ~ 4:00</p>", null, 2026)!!
        assertEquals(ms("2026-12-08T14:00:00+09:00"), f.start)
        assertEquals(ms("2026-12-08T16:00:00+09:00"), f.end)
        assertNull("마감 전 날짜는 무시", LectureTime.fromText("일정: 11.01", ms("2026-12-01T00:00:00Z"), 2026))
        val ld = LectureTime.jsonLdEvents("""<script type="application/ld+json">{"@graph":[{"@type":"WebPage"},{"@type":["Thing","BusinessEvent"],"startDate":"2026-12-20T19:00:00+09:00"}]}</script>""")
        assertEquals(ms("2026-12-20T10:00:00Z"), ld.single().start)
    }

    @Test
    fun replays() {
        assertEquals(listOf("a", "b|c", "d"), Replays.splitRow("| a | b\\|c | d |"))
        val readme = """
## 2025년
| 행사 | 다시보기 | 세션 | 분류 | 주최 | 일시 |
| --- | --- | --- | --- | --- | --- |
| [DroidKnights 2025](https://droidknights.dev) | [유튜브](https://youtube.com/playlist?list=1) | [24개](events/2025-droidknights.md) | `안드로이드` | 드로이드나이츠 | 06. 10 |
"""
        val r = Replays.parseReadme(readme).single()
        assertEquals("2025-droidknights", r.slug)
        assertEquals(24, r.sessionCount)
        assertEquals("유튜브", r.playlists.single().label)
        val sessions = Replays.parseEvent("| 세션 | 발표자 | 길이 |\n|---|---|---|\n| [Compose 적용기](https://youtu.be/abcdefghijk) | 홍길동 | 30분 |\n")
        assertEquals("Compose 적용기", sessions.single().title)
        assertEquals("홍길동", sessions.single().speakers)
    }

    @Test
    fun mergesSameEventFromDifferentSources() {
        val data = StoreData()
        val now = 1_000L
        val a = Lecture(id = "x1", source = "dev-event", title = "[무료] 쿠버네티스 운영 자동화 웨비나", url = "https://event-us.kr/k8s/event/141000",
            dateKind = "접수", end = ms("2026-12-20T00:00:00Z"))
        assertNotNull(Rules.upsert(data, a, now))
        val b = Lecture(source = "eventus", title = "쿠버네티스 운영 자동화 웨비나", url = "https://event-us.kr/k8s/event/141000",
            lectureStart = ms("2026-12-21T05:00:00Z"))
        assertNull("같은 이벤터스 번호 → 합침", Rules.upsert(data, b, now))
        val kept = data.events.values.single()
        assertEquals(listOf("dev-event", "eventus"), kept.sources)
        assertEquals(ms("2026-12-21T05:00:00Z"), kept.lectureStart)
    }
}
