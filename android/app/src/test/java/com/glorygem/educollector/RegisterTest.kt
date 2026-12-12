package com.glorygem.educollector

import com.glorygem.educollector.data.EnvImport
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Telegram
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Profile
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Registration
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.register.Answer
import com.glorygem.educollector.data.register.Answer.Reply
import com.glorygem.educollector.data.register.EventusApply
import com.glorygem.educollector.data.register.GoogleForm
import com.glorygem.educollector.data.register.Registrar
import com.glorygem.educollector.data.source.Eventus
import com.glorygem.educollector.data.source.Onoffmix
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 신청(서버 server/test/sources.test.mjs 와 같은 입력)과 관심 분야. */
class RegisterTest {
    private val profile = Profile(name = "홍길동", phone = "010-1234-5678", email = "a@b.c")
    private val ctx = Answer.Ctx(profile, "이벤터스")

    private fun q(title: String, kind: String = "text", options: List<String> = emptyList(), required: Boolean = true) =
        Answer.answer(Answer.Question(title, kind = kind, options = options, required = required), ctx)

    @Test
    fun answers() {
        assertEquals(Reply.Value("홍길동"), q("성함을 입력해 주세요."))
        assertEquals(Reply.Value("01012345678"), q("휴대폰 번호 (-제외, 숫자만 입력)"))
        assertEquals(Reply.Value("a@b.c"), q("이메일 주소"))
        assertEquals(Reply.Value("개인"), q("소속"))
        assertEquals(Reply.Value("동의합니다."), q("[필수] 개인정보 수집 및 이용 동의", "radio", listOf("동의합니다.", "동의하지 않습니다.")))
        assertEquals(Reply.Value("동의하지 않습니다."), q("마케팅 정보 수신 동의", "radio", listOf("동의합니다.", "동의하지 않습니다.")))
        assertEquals(Reply.Skip, q("마케팅 정보 수신 동의", "checkbox", listOf("동의"), required = false))
        assertEquals(Reply.Value("온라인"), q("참여방법", "radio", listOf("오프라인(30명)", "온라인")))
        assertEquals(Reply.Value("없습니다."), q("연사님께 궁금한 점", "paragraph"))
        assertEquals(Reply.Cannot, q("생년월일"))
        assertEquals(Reply.Cannot, q("경력 단절 기간은 어떻게 되십니까?", "radio", listOf("1년 미만", "7년 이상")))
        assertEquals(Reply.Skip, q("(선택) 동반인 성함", required = false))
    }

    @Test
    fun googleForm() {
        val data = JSONArray("""[null, [null, [
            [1, "성명", null, 0, [[111, null, 1]]],
            [2, "연락처", null, 0, [[222, null, 1]]],
            [3, "개인정보 수집 동의", null, 2, [[333, [["동의"], ["비동의"]], 1]]],
            [4, "현재 직업", null, 2, [[444, [["대학생"], ["직장인"]], 0]]]
        ], null, null, null, null, null, null, "폼"]]""")
        val html = "<script>var FB_PUBLIC_LOAD_DATA_ = $data;</script><input name=\"fbzx\" value=\"z\">"
        val form = GoogleForm.parse(html, "https://docs.google.com/forms/d/e/ID/viewform")!!
        assertEquals("https://docs.google.com/forms/d/e/ID", form.formUrl)
        assertEquals("z", form.fbzx)
        assertEquals(4, form.questions.size)
        val plan = GoogleForm.plan(form, ctx)
        assertTrue(plan.ok)
        val params = plan.params.toMap()
        assertEquals("홍길동", params["entry.111"])
        assertEquals("010-1234-5678", params["entry.222"])
        assertEquals("동의", params["entry.333"])
        assertFalse("선택 질문은 건너뜀", "entry.444" in params)

        data.getJSONArray(1).getJSONArray(1).getJSONArray(3).getJSONArray(4).getJSONArray(0).put(2, 1) // 직업을 필수로
        val plan2 = GoogleForm.plan(GoogleForm.parse("<script>var FB_PUBLIC_LOAD_DATA_ = $data;</script>", "https://docs.google.com/forms/d/e/ID/viewform")!!, ctx)
        assertFalse(plan2.ok)
        assertTrue(plan2.reason!!.contains("현재 직업"))
    }

    @Test
    fun eventusExternalAndSurvey() {
        val html = "<a href=\"https://event-us.kr/x\">x</a><ev-button data-mp=\"add_to_cart\" href=\"https://chontv.com/apply/1?a=1&amp;b=2\" target=\"_blank\"><span>신청하기(외부)</span>"
        assertEquals("https://chontv.com/apply/1?a=1&b=2", EventusApply.externalApplyUrl(html))
        assertNull(EventusApply.externalApplyUrl("<span>신청하기</span>"))
        assertEquals(EventusApply.Ids("theori", "141669"), EventusApply.ids("https://event-us.kr/theori/event/141669"))

        val radio = JSONObject("""{"title":"참여 방법","isEssential":true,"btnType":"Radio","surveyItems":[{"title":"오프라인"},{"title":"온라인"}]}""")
        val filled = EventusApply.fillSurvey(radio, ctx)!!.getJSONArray("surveyItems")
        assertFalse(filled.getJSONObject(0).getBoolean("isChoice"))
        assertTrue(filled.getJSONObject(1).getBoolean("isChoice"))
        val marketing = JSONObject("""{"title":"광고 수신","ansType":"Marketing","isEssential":true,"surveyItems":[{"title":"동의"},{"title":"동의하지 않음"}]}""")
        assertTrue(EventusApply.fillSurvey(marketing, ctx)!!.getJSONArray("surveyItems").getJSONObject(1).getBoolean("isChoice"))
        val short = JSONObject("""{"title":"연락처","ansType":"Short","isEssential":true,"surveyItems":[]}""")
        assertEquals("010-1234-5678", EventusApply.fillSurvey(short, ctx)!!.getString("shortAns"))
        assertNull(EventusApply.fillSurvey(JSONObject("""{"title":"생년월일","ansType":"Short","isEssential":true}"""), ctx))
    }

    @Test
    fun profileValidation() {
        assertTrue(profile.isComplete)
        assertFalse(profile.copy(email = "abc").isComplete)
        assertFalse(profile.copy(phone = "010").isComplete)
        assertFalse(profile.copy(name = " ").isComplete)
    }

    private fun lecture(title: String, tags: List<String> = emptyList(), source: String = "eventus", deadline: Long = 2_000_000_000_000) =
        Lecture(id = title, source = source, title = title, url = "https://x.test/$title", tags = tags, registerDue = deadline, lectureStart = deadline)

    @Test
    fun interestKeywords() {
        val design = lecture("UX 디자인 입문 웨비나", listOf("디자인"))
        val ai = lecture("생성형 AI 실무")
        val dev = lecture("모임 공지", source = "dev-event")
        val itOnly = Interest()
        assertFalse(itOnly.accepts(design))
        assertTrue(itOnly.accepts(ai))
        assertTrue(itOnly.accepts(dev))

        val both = Interest(includeIt = true, keywords = listOf("디자인"))
        assertTrue(both.accepts(design))
        assertEquals("디자인", both.matchedKeyword(design.title))

        val designOnly = Interest(includeIt = false, keywords = listOf("디자인"))
        assertTrue(designOnly.accepts(design))
        assertFalse(designOnly.accepts(ai))
        assertFalse("개발을 끄면 Dev-Event 도 키워드가 있어야", designOnly.accepts(dev))

        // 제외 단어(재테크)를 관심 키워드로 넣으면 그 분야는 받는다
        assertTrue(Rules.excludeTitle.containsMatchIn("재테크 기초 특강"))
        assertFalse(Rules.excludeTitleFor(listOf("재테크")).containsMatchIn("재테크 기초 특강"))
        assertTrue(Rules.excludeTitleFor(listOf("재테크")).containsMatchIn("개발자 모집"))
    }

    @Test
    fun sourcesUseInterest() {
        fun raw(v: Any?) = JSONObject().put("raw", v ?: JSONObject.NULL)
        val r = JSONObject()
            .put("id", raw("1")).put("title", raw("브랜드 마케팅 전략 세미나")).put("subdomain", raw("m"))
            .put("event_type", raw("강연/세미나")).put("category", raw("경영/마케팅")).put("tags", raw(JSONArray()))
            .put("start_date", raw("2026-12-20T10:00:00Z")).put("close_date", raw("2026-12-20T11:00:00Z"))
        assertNull("기본(IT)만이면 마케팅 행사는 받지 않음", Eventus.toLecture(r))
        assertEquals("브랜드 마케팅 전략 세미나", Eventus.toLecture(r, Interest(true, listOf("마케팅")))?.title)

        val item = Onoffmix.Item("9", "회계 실무 온라인 특강", "", "온라인", true, "강연", emptyList(), 1L, 2L)
        assertFalse(Onoffmix.isWanted(item))
        assertTrue(Onoffmix.isWanted(item, Interest(false, listOf("회계"))))
        assertEquals(listOf("웨비나", "온라인", "세미나", "특강", "회계"), Onoffmix.searchTerms(Interest(false, listOf("회계"))))
    }

    @Test
    fun registrationLists() {
        val now = 1_900_000_000_000
        val interest = Interest()
        val open = lecture("AI 웨비나 A")
        val done = lecture("AI 웨비나 B").apply { reg = Registration("registered") }
        val manual = lecture("AI 웨비나 C").apply { reg = Registration("manual", reason = "로그인 필요") }
        val retry = lecture("AI 웨비나 D").apply { reg = Registration("failed", attempts = 1) }
        val gaveUp = lecture("AI 웨비나 E").apply { reg = Registration("failed", attempts = 3) }
        val skipped = lecture("AI 웨비나 F").apply { reg = Registration("skipped") }
        val all = listOf(open, done, manual, retry, gaveUp, skipped)
        assertEquals(listOf("AI 웨비나 A", "AI 웨비나 D"), Queries.unregistered(all, interest, now).map { it.title })
        assertEquals(listOf("AI 웨비나 C", "AI 웨비나 E"), Queries.manual(all, now).map { it.title }.sorted())
        assertEquals(listOf("AI 웨비나 B"), Queries.registered(all, now).map { it.title })
        assertEquals(listOf("AI 웨비나 A", "AI 웨비나 D"), Registrar.targets(all, interest, now).map { it.title })
    }

    @Test
    fun envImportAndTelegram() {
        val env = EnvImport.parse("""
            # 주석
            PROFILE_NAME="홍길동"
            PROFILE_PHONE=010-1234-5678 # 전화
            export TELEGRAM_CHAT_IDS=111, 222
            ADMIN_TOKEN=secret
            빈줄없음
        """.trimIndent())
        assertEquals("홍길동", env["PROFILE_NAME"])
        assertEquals("010-1234-5678", env["PROFILE_PHONE"])
        assertEquals(listOf("111", "222"), Telegram.parseChatIds(env["TELEGRAM_CHAT_IDS"]!!))
        assertEquals("a &lt;b&gt; &amp; &quot;c&quot;", Telegram.h("a <b> & \"c\""))
        val long = (1..400).joinToString("\n") { "• 줄 $it 입니다 ---------------" }
        val parts = Telegram.chunks(long)
        assertTrue(parts.size > 1 && parts.all { it.length <= 3900 })
        assertEquals(long, parts.joinToString("\n"))
        val msg = Telegram.registrationsMessage(listOf(lecture("AI <특강>").apply { reg = Registration("registered", confirmUrl = "https://x.test/ok") }), emptyList())!!
        assertTrue(msg.contains("AI &lt;특강&gt;") && msg.contains("신청 내역"))
    }
}
