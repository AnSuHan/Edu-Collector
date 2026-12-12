package com.glorygem.educollector.data.register

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID

/**
 * 이벤터스 자체 신청(서버 register/eventus.mjs 포팅).
 *
 * 신청 페이지(apply.event-us.kr)가 쓰는 API 를 그대로 따른다.
 *   GET  /{sub}/event/{id}/applicant                 쿠키 받기
 *   GET  …/applicant/info · bundles · surveys        신청서 구성
 *   POST …/applicant/applicantsavedatajson (form)    입력값 검증·임시 저장
 *   POST …/applicant/applicantsavedata (json)        신청 확정
 * 먼저 비회원으로 신청하고, 회원 전용이면 마이페이지에서 로그인해 둔 이벤터스 세션(WebView 쿠키)으로 한 번 더 시도한다.
 * 결제·파일 첨부·이메일 인증·답할 수 없는 필수 질문이 있으면 신청하지 않고 이유를 돌려준다.
 */
object EventusApply {
    private const val APPLY = "https://apply.event-us.kr"
    const val APPLY_HOST = "apply.event-us.kr"

    data class Ids(val sub: String, val id: String)

    fun ids(url: String): Ids? =
        Regex("event-us\\.kr/([^/]+)/event/(\\d+)").find(url)?.let { Ids(it.groupValues[1], it.groupValues[2]) }

    /** 이벤터스 행사 페이지에서 외부 신청 링크(신청하기(외부) 버튼). */
    fun externalApplyUrl(html: String): String? {
        val i = html.indexOf("신청하기(외부)")
        if (i < 0) return null
        val before = html.substring(maxOf(0, i - 1500), i)
        return Regex("href=\"(https?://[^\"]+)\"").findAll(before).lastOrNull()?.groupValues?.get(1)?.replace("&amp;", "&")
    }

    private fun JSONObject.s(k: String) = if (isNull(k)) "" else optString(k)
    private fun JSONObject.truthy(k: String): Boolean = when (val v = opt(k)) {
        is Boolean -> v
        is Number -> v.toDouble() != 0.0
        is String -> v.isNotEmpty() && v != "false" && v != "0"
        else -> false
    }
    private fun JSONObject.orNull(k: String): Any = opt(k) ?: JSONObject.NULL

    /** 회원 전용이라 비회원으로는 못 하는 경우(로그인 세션으로 다시 시도할 거리). */
    private class MemberOnly : Exception()

    fun register(ids: Ids, ctx: Answer.Ctx, memberCookie: String?): Outcome {
        try {
            return attempt(ids, ctx, null)
        } catch (_: MemberOnly) {
            // 비회원 불가 → 로그인 세션
        }
        if (memberCookie.isNullOrBlank()) {
            return Outcome.manual("이벤터스 회원 전용 — 마이페이지에서 이벤터스에 로그인하면 자동 신청을 다시 시도합니다")
        }
        return try {
            attempt(ids, ctx, memberCookie).let { if (it.status == "registered") it.copy(method = "eventus-member") else it }
        } catch (_: MemberOnly) {
            Outcome.manual("이벤터스 회원 전용 — 로그인이 풀렸을 수 있습니다. 마이페이지에서 다시 로그인하거나 신청 페이지에서 직접 신청")
        }
    }

    /** 설문 하나 → 답을 채운 설문(못 하면 null, 건너뛰면 원본 그대로). */
    internal fun fillSurvey(s: JSONObject, ctx: Answer.Ctx): JSONObject? {
        val items = s.optJSONArray("surveyItems") ?: JSONArray()
        val n = items.length()
        val kind = when {
            n == 0 -> if (s.s("ansType") == "Short") "text" else "paragraph"
            s.s("btnType") == "Checkbox" -> "checkbox"
            s.s("displayType") == "Select" -> "dropdown"
            else -> "radio"
        }
        val titles = (0 until n).map { items.optJSONObject(it)?.s("title").orEmpty() }
        val q = Answer.Question(s.s("title"), s.s("description"), kind, titles, s.truthy("isEssential"))
        // 이벤터스의 '마케팅 수신 동의' 설문은 필수 응답이어도 '동의하지 않음'을 고를 수 있다.
        val a = if (s.s("ansType") == "Marketing") {
            titles.firstOrNull { Regex("않|아니|거부").containsMatchIn(it) }?.let { Answer.Reply.Value(it) } ?: Answer.Reply.Cannot
        } else {
            Answer.answer(q, ctx)
        }
        val copy = JSONObject(s.toString())
        return when (a) {
            Answer.Reply.Skip -> copy
            Answer.Reply.Cannot -> null
            is Answer.Reply.Value -> {
                if (n == 0) {
                    copy.put("shortAns", a.text)
                } else {
                    val arr = JSONArray()
                    for (i in 0 until n) arr.put(JSONObject(items.getJSONObject(i).toString()).put("isChoice", titles[i] == a.text))
                    copy.put("surveyItems", arr)
                }
                copy
            }
        }
    }

    private fun attempt(ids: Ids, ctx: Answer.Ctx, memberCookie: String?): Outcome {
        val base = "$APPLY/${ids.sub}/event/${ids.id}/applicant"
        val s = Web.Session(
            mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json, text/plain, */*",
                "Origin" to APPLY,
                "Referer" to base,
            ),
        )
        memberCookie?.let { s.seed(APPLY_HOST, it) }
        fun json(url: String): Any {
            val r = s.request(url)
            if (!r.ok) throw IOException("${url.removePrefix(APPLY)} → HTTP ${r.code}")
            return r.text.trim().let { if (it.startsWith("[")) JSONArray(it) else JSONObject(it) }
        }

        s.request(base, headers = mapOf("Accept" to "text/html"))
        val infoResp = s.request("$base/info")
        if (infoResp.code == 401 || infoResp.code == 403) throw MemberOnly()
        if (!infoResp.ok) throw IOException("이벤터스 신청서 정보 → HTTP ${infoResp.code}")
        val infoRes = runCatching { JSONObject(infoResp.text) }.getOrElse { throw MemberOnly() } // 로그인 페이지(HTML)로 보내진 경우
        val info = infoRes.optJSONObject("applicantInfo") ?: JSONObject()
        val opt = infoRes.optJSONObject("applicantOption") ?: JSONObject()
        if (info.s("receptionType").let { it.isNotEmpty() && it != "eventus" }) return Outcome.manual("외부 사이트에서 신청")
        if (info.s("state").let { it.isNotEmpty() && it != "Start" }) return Outcome.manual("신청 기간이 아님(${info.s("state")})")
        if (info.truthy("isPayment") || info.optDouble("eventMoneyMax", 0.0) > 0) return Outcome.manual("유료(결제 필요)")
        if (info.truthy("isFile") && info.truthy("isFileRequired")) return Outcome.manual("파일 첨부 필요")
        if (opt.optJSONObject("email")?.truthy("isUseCertification") == true) return Outcome.manual("이메일 인증 필요")
        if (opt.truthy("isGender") || opt.truthy("isAge") || opt.truthy("isWorkExpYear")) return Outcome.manual("성별·나이·경력 입력 필요")

        val p = ctx.profile
        if (!p.isComplete) return Outcome.manual("마이페이지에 이름·휴대폰·이메일이 없음")
        val user = JSONObject()
            .put("name", p.name)
            .put("email", p.email)
            .put("phone", p.phone.filter(Char::isDigit))
            .put("countryCode", "대한민국 (Republic of Korea) +82")
        if (opt.truthy("isAffiliation")) user.put("affiliation", p.company.ifBlank { "개인" })
        if (opt.truthy("isDepartment")) user.put("department", p.department.ifBlank { "없음" })
        if (opt.truthy("isStafflevel")) user.put("stafflevel", p.job.ifBlank { "없음" })
        for (k in listOf("applicantEtc1", "applicantEtc2", "applicantEtc3", "applicantEtc4")) {
            val etc = opt.optJSONObject(k) ?: continue
            if (!etc.truthy("isUse")) continue
            val a = Answer.answer(Answer.Question(etc.s("title"), kind = "text", required = true), ctx)
            if (a !is Answer.Reply.Value) return Outcome.manual("답할 수 없는 필수 항목: \"${etc.s("title")}\"")
            user.put(k, a.text)
        }

        // 티켓: 무료이고 남아 있는 것. 여러 개면 온라인·웨비나 이름을 우선.
        val bundles = json("$base/bundles") as? JSONArray ?: JSONArray()
        val groups = mutableListOf<Pair<JSONObject, String>>()
        for (i in 0 until bundles.length()) {
            val b = bundles.optJSONObject(i) ?: continue
            val gs = b.optJSONArray("group") ?: continue
            for (j in 0 until gs.length()) {
                val g = gs.optJSONObject(j) ?: continue
                val free = g.isNull("groupMoney") || g.optDouble("groupMoney", 0.0) == 0.0
                val left = g.isNull("groupLimit") || g.optInt("groupCount") < g.optInt("groupLimit")
                if (free && left) groups += g to b.s("bundleName")
            }
        }
        if (groups.isEmpty()) return Outcome.manual("신청 가능한 무료 티켓이 없음(마감)")
        val (g, bundleName) = groups.firstOrNull { Regex("온라인|웨비나|online|zoom", RegexOption.IGNORE_CASE).containsMatchIn(it.first.s("groupName")) } ?: groups[0]
        val required = g.truthy("isRequired")
        val selected = JSONArray().put(
            JSONObject()
                .put("id", g.orNull("id"))
                .put("bundleId", g.orNull("bundleId"))
                .put("max", g.opt("groupMaxCount")?.takeIf { it != JSONObject.NULL } ?: 0)
                .put("title", g.s("groupName"))
                .put("amount", 0)
                .put("left", if (g.isNull("groupLimit")) JSONObject.NULL else g.optInt("groupLimit") - g.optInt("groupCount"))
                .put("isWaitingApplicant", false)
                .put("isCoupon", g.orNull("isCoupon"))
                .put("isUsedCoupon", g.orNull("isUsedCoupon"))
                .put("couponAmount", g.opt("couponAmount")?.takeIf { it != JSONObject.NULL } ?: 0)
                .put("isAlmostDone", g.orNull("isAlmostDone"))
                .put("bundleName", bundleName)
                .put("count", if (required) 1 else maxOf(1, if (g.isNull("groupMinCount")) 1 else g.optInt("groupMinCount", 1)))
                .put("minCount", if (required || g.isNull("groupMinCount")) JSONObject.NULL else g.opt("groupMinCount") ?: JSONObject.NULL)
                .put("isRequired", g.orNull("isRequired")),
        )

        val surveys = json("$base/surveys") as? JSONArray ?: JSONArray()
        val filled = JSONArray()
        for (i in 0 until surveys.length()) {
            val sv = surveys.optJSONObject(i) ?: continue
            val f = fillSurvey(sv, ctx) ?: return Outcome.manual("답할 수 없는 필수 질문: \"${sv.s("title").take(40)}\"")
            filled.put(f)
        }

        val key = UUID.randomUUID().toString()
        val fields = mutableListOf(
            "IdempotencyKey" to key,
            "UserSelectedGroupsJson" to selected.toString(),
            "UserDatumJson" to user.toString(),
            "ApplicantSurveysJson" to filled.toString(),
        )
        if (infoRes.truthy("showMarketingAgree")) fields += "MarketingAgree" to "false"
        val (ct, body) = Web.multipart(fields)
        val step1 = s.request("$base/applicantsavedatajson", "POST", mapOf("Content-Type" to ct), body)
        if (!step1.ok) throw IOException("이벤터스 신청 저장 → HTTP ${step1.code}")
        val r1 = JSONObject(step1.text)
        if (!r1.truthy("success")) return rejected(r1.s("message"))

        val step2 = s.request(
            "$base/applicantsavedata", "POST", mapOf("Content-Type" to "application/json"),
            JSONObject().put("idempotencyKey", key).toString().toByteArray(),
        )
        if (!step2.ok) throw IOException("이벤터스 신청 확정 → HTTP ${step2.code}")
        val r2 = JSONObject(step2.text)
        if (!r2.truthy("success")) return rejected(r2.s("message"))
        val t = r2.s("attendResultToken").takeIf { it.isNotEmpty() }?.let { "&t=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        return Outcome(
            "registered",
            method = "eventus-guest",
            confirmUrl = "https://event-us.kr/${ids.sub}/User/AttendResult/${ids.id}?id=$key$t",
            reason = "티켓: ${g.s("groupName")}".takeIf { g.s("groupName").isNotEmpty() },
        )
    }

    private fun rejected(message: String): Outcome {
        if (message == "memberonly") throw MemberOnly()
        return Outcome("failed", reason = "이벤터스 거절: $message")
    }
}
