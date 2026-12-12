package com.glorygem.educollector.data.register

import org.json.JSONArray

/**
 * 구글폼 자동 제출(서버 register/google-form.mjs 포팅).
 * viewform 페이지의 FB_PUBLIC_LOAD_DATA_ 에서 질문을 읽고, 모든 필수 질문에 답할 수 있을 때만 제출한다.
 */
object GoogleForm {
    private val KIND = mapOf(0 to "text", 1 to "paragraph", 2 to "radio", 3 to "dropdown", 4 to "checkbox")

    data class Q(
        val entry: Long,
        val title: String,
        val desc: String,
        val type: Int,
        val kind: String,
        val options: List<String>,
        val hasOther: Boolean,
        val required: Boolean,
    )

    data class Form(val formUrl: String, val title: String, val questions: List<Q>, val sections: Int, val fbzx: String, val requiresLogin: Boolean)

    data class Plan(val ok: Boolean, val params: List<Pair<String, String>> = emptyList(), val reason: String? = null)

    fun isGoogleForm(url: String) = Regex("^https?://(forms\\.gle|docs\\.google\\.com/forms)/").containsMatchIn(url)

    private fun JSONArray.str(i: Int) = if (i >= length() || isNull(i)) "" else optString(i)

    fun parse(html: String, finalUrl: String): Form? {
        val m = Regex("FB_PUBLIC_LOAD_DATA_ = (\\[[\\s\\S]*?\\]);</script>").find(html) ?: return null
        val d = runCatching { JSONArray(m.groupValues[1]) }.getOrNull() ?: return null
        val questions = mutableListOf<Q>()
        var sections = 0
        val items = d.optJSONArray(1)?.optJSONArray(1) ?: JSONArray()
        for (i in 0 until items.length()) {
            val it = items.optJSONArray(i) ?: continue
            val type = it.optInt(3, -1)
            if (type == 8) {
                sections++
                continue
            }
            val fields = it.optJSONArray(4) ?: continue // 안내문·이미지
            for (j in 0 until fields.length()) {
                val f = fields.optJSONArray(j) ?: continue
                val opts = f.optJSONArray(1) ?: JSONArray()
                val optList = (0 until opts.length()).mapNotNull { opts.optJSONArray(it) }
                questions += Q(
                    entry = f.optLong(0),
                    title = it.str(1),
                    desc = it.str(2),
                    type = type,
                    kind = KIND[type] ?: "other",
                    options = optList.map { o -> o.str(0) }.filter { o -> o.isNotEmpty() },
                    hasOther = optList.any { o -> o.str(0).isEmpty() || o.optInt(4) == 1 },
                    required = f.optInt(2) == 1,
                )
            }
        }
        val base = finalUrl.replace(Regex("/(viewform|formResponse).*$"), "").replace(Regex("\\?.*$"), "")
        return Form(
            formUrl = base,
            title = d.optJSONArray(1)?.str(8)?.takeIf { it.isNotEmpty() } ?: d.str(3),
            questions = questions,
            sections = sections,
            fbzx = Regex("name=\"fbzx\" value=\"([^\"]+)\"").find(html)?.groupValues?.get(1).orEmpty(),
            requiresLogin = finalUrl.contains("accounts.google.com"),
        )
    }

    fun plan(form: Form, ctx: Answer.Ctx): Plan {
        val params = mutableListOf<Pair<String, String>>()
        for (q in form.questions) {
            val cannot = Plan(false, reason = "답할 수 없는 필수 질문: \"${q.title.take(40)}\"")
            if (q.kind == "other") {
                if (q.required) return cannot
                continue
            }
            when (val a = Answer.answer(Answer.Question(q.title, q.desc, q.kind, q.options, q.required), ctx)) {
                Answer.Reply.Skip -> continue
                Answer.Reply.Cannot -> return cannot
                is Answer.Reply.Value -> params += "entry.${q.entry}" to a.text
            }
        }
        return Plan(true, params)
    }

    fun submit(url: String, ctx: Answer.Ctx): Outcome {
        val viewUrl = if (url.contains("forms.gle")) url else url.replace(Regex("/(formResponse|edit).*$"), "/viewform")
        val s = Web.Session()
        val res = s.request(viewUrl)
        if (res.url.contains("accounts.google.com")) return Outcome.manual("구글 로그인이 필요한 폼")
        val form = parse(res.text, res.url) ?: return Outcome.manual("구글폼을 읽지 못함(마감되었거나 비공개)")
        val plan = plan(form, ctx)
        if (!plan.ok) return Outcome.manual(plan.reason)

        val params = plan.params.toMutableList()
        params += "fvv" to "1"
        params += "pageHistory" to (0..form.sections).joinToString(",")
        if (form.fbzx.isNotEmpty()) params += "fbzx" to form.fbzx
        if (ctx.profile.email.isNotBlank()) params += "emailAddress" to ctx.profile.email
        val post = s.request(
            "${form.formUrl}/formResponse", "POST",
            mapOf("Content-Type" to "application/x-www-form-urlencoded", "Referer" to res.url),
            Web.formUrlEncoded(params),
        )
        val ok = post.ok && Regex(
            "ResponseConfirmation|응답이 기록|response has been recorded|freebirdFormviewerViewResponseConfirmationMessage",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(post.text)
        if (!ok) return Outcome("failed", reason = "구글폼 제출 실패(HTTP ${post.code})")
        return Outcome("registered", method = "google-form", confirmUrl = form.formUrl)
    }
}
