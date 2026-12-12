package com.glorygem.educollector.data.register

import com.glorygem.educollector.data.Profile

/**
 * 신청서 질문에 대한 자동 답변 규칙(서버 register/answer.mjs 포팅).
 *
 * 확실히 답할 수 있는 것만 답한다: 이름·이메일·연락처·소속, 필수 개인정보 동의, 온라인 참여 선택,
 * 알게 된 경로, 사전 질문(필수면 '없습니다.'). 경력·직업·생년월일·자격 같은 질문은 사실과 다르게
 * 답할 수 없으므로 Cannot(=직접 신청 필요). 선택 질문은 건너뛴다(Skip).
 */
object Answer {
    data class Question(
        val title: String,
        val desc: String = "",
        /** text | paragraph | radio | checkbox | dropdown | other */
        val kind: String,
        val options: List<String> = emptyList(),
        val required: Boolean,
    )

    data class Ctx(val profile: Profile, val sourceLabel: String = "이벤터스")

    sealed interface Reply {
        data class Value(val text: String) : Reply
        data object Skip : Reply
        data object Cannot : Reply
    }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private fun has(s: String?, re: Regex) = re.containsMatchIn(s.orEmpty())

    private val DISAGREE = r("않|미동의|비동의|거부|아니")
    private val MARKETING = r("마케팅|광고|프로모션|뉴스레터|혜택|홍보성|이벤트\\s*정보|정보\\s*수신|수신\\s*동의")
    private val SOURCE_Q = r("알게|경로|보셨|접하|유입")

    private fun agreeOption(opts: List<String>) = opts.firstOrNull { has(it, r("동의|agree|예|네")) && !has(it, DISAGREE) }
    private fun disagreeOption(opts: List<String>) = opts.firstOrNull { has(it, DISAGREE) }

    fun answer(q: Question, ctx: Ctx): Reply {
        val t = q.title.replace(Regex("\\s+"), " ")
        val text = "$t ${q.desc}"
        val opts = q.options
        val choice = q.kind in setOf("radio", "checkbox", "dropdown")
        val digitsOnly = has(text, r("-\\s*(제외|없이)|숫자만"))
        val p = ctx.profile
        val skipOrCannot = if (q.required) Reply.Cannot else Reply.Skip
        fun v(s: String?): Reply = if (s.isNullOrBlank()) Reply.Cannot else Reply.Value(s)
        fun pick(s: String?): Reply? = s?.let { Reply.Value(it) }

        if (!choice) {
            if (has(t, r("이메일|e-?mail|메일\\s*주소"))) return v(p.email)
            if (has(t, r("연락처|전화|휴대폰|핸드폰|휴대전화|phone|mobile"))) {
                if (p.phone.isBlank()) return Reply.Cannot
                return Reply.Value(if (digitsOnly) p.phone.filter(Char::isDigit) else p.phone)
            }
            if (has(t, r("동반|추천인|닉네임"))) return skipOrCannot
            if (has(t, r("성명|성함|이름|name")) && !has(t, r("회사|기관|소속|팀"))) return v(p.name)
            if (has(t, r("소속|회사|기관명|직장|단체"))) return Reply.Value(p.company.ifBlank { "개인" })
            if (has(t, r("부서"))) return Reply.Value(p.department.ifBlank { "없음" })
            if (has(t, r("직책|직급|직위|직무"))) return when {
                p.job.isNotBlank() -> Reply.Value(p.job)
                q.required -> Reply.Value("없음")
                else -> Reply.Skip
            }
            if (has(t, SOURCE_Q)) return Reply.Value(ctx.sourceLabel)
            if (has(t, r("질문|궁금|고민|기대|바라|하고\\s*싶은|의견|문의|남기실|요청"))) return if (q.required) Reply.Value("없습니다.") else Reply.Skip
            return skipOrCannot
        }

        // 선택형
        val consentish = has(text, r("동의|개인정보|제3자|약관")) || opts.any { has(it, r("동의")) }
        if (consentish) {
            val marketing = has(t, MARKETING) && !has(t, r("필수"))
            if (marketing) {
                if (!q.required) return Reply.Skip
                return pick(disagreeOption(opts)) ?: Reply.Cannot // 필수로 답해야 하는 마케팅 문항: 거부 선택
            }
            return pick(agreeOption(opts)) ?: (if (opts.size == 1) Reply.Value(opts[0]) else Reply.Cannot)
        }
        if (has(t, r("참여\\s*방[법식]|참석\\s*방[법식]|참가\\s*방[법식]|수강\\s*방[법식]|온라인.*오프라인"))) {
            return pick(opts.firstOrNull { has(it, r("온라인|online|zoom|줌|웨비나")) }) ?: Reply.Cannot
        }
        if (has(t, SOURCE_Q)) {
            return pick(opts.firstOrNull { it.isNotEmpty() && it.contains(ctx.sourceLabel) })
                ?: pick(opts.firstOrNull { has(it, r("이벤터스|온오프믹스|웹\\s*페이지|웹사이트|홈페이지|인터넷|검색|플랫폼")) })
                ?: skipOrCannot
        }
        return skipOrCannot
    }
}
