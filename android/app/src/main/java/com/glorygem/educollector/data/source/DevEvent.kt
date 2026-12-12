package com.glorygem.educollector.data.source

import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.kst
import com.glorygem.educollector.data.shortHash

/**
 * 다가오는 행사 — brave-people/Dev-Event README.
 *
 *   ## `26년 12월`
 *   - __[제목](URL)__
 *     - 분류: `온라인`, `무료`, `세미나`, `AI`
 *     - 주최: 메가존소프트
 *     - 일시: 12. 05(토) 13:00 ~ 12. 05(토) 15:00     (또는 접수: …)
 *
 * 섹션의 연·월은 마감 월이고 날짜에는 연도가 없다. 섹션 월과 6개월 넘게 차이 나면 연도가 넘어간 것으로 본다.
 */
object DevEvent {
    const val README = "https://raw.githubusercontent.com/brave-people/Dev-Event/master/README.md"

    private val SECTION_RE = Regex("""^##\s+`(\d{2})년\s*(\d{1,2})월`""")
    private val ITEM_RE = Regex("""^-\s+__\[(.+)]\((\S+?)\)__\s*$""")
    private val FIELD_RE = Regex("""^\s+-\s+([^:]+):\s*(.*)$""")
    private val DATE_RE = Regex("""(\d{1,2})\.\s*(\d{1,2})\s*(?:\([^)]*\))?(?:\s*(\d{1,2}):(\d{2}))?""")

    private fun yearFor(sectionYear: Int, sectionMonth: Int, month: Int): Int {
        val diff = month - sectionMonth
        return when {
            diff > 6 -> sectionYear - 1
            diff < -6 -> sectionYear + 1
            else -> sectionYear
        }
    }

    /** '12. 05(토) 13:00 ~ 12. 05(토) 15:00' → start, end (ms). 시각이 없으면 시작 00:00, 끝 23:59. */
    fun parseDateRange(text: String, sectionYear: Int, sectionMonth: Int): Pair<Long?, Long?> {
        val parts = DATE_RE.findAll(text).toList()
        if (parts.isEmpty()) return null to null
        fun toMs(m: MatchResult, isEnd: Boolean): Long? {
            val mo = m.groupValues[1].toInt()
            val d = m.groupValues[2].toInt()
            val hasTime = m.groupValues[3].isNotEmpty()
            val hh = if (hasTime) m.groupValues[3].toInt() else if (isEnd) 23 else 0
            val mm = if (hasTime) m.groupValues[4].toInt() else if (isEnd) 59 else 0
            return kst(yearFor(sectionYear, sectionMonth, mo), mo, d, hh, mm)
        }
        return toMs(parts[0], false) to toMs(parts.getOrElse(1) { parts[0] }, true)
    }

    fun parse(markdown: String): List<Lecture> {
        val out = mutableListOf<Lecture>()
        var section: Pair<Int, Int>? = null
        var current: Lecture? = null
        for (line in markdown.lines()) {
            val sectionMatch = SECTION_RE.find(line)
            if (sectionMatch != null) {
                section = 2000 + sectionMatch.groupValues[1].toInt() to sectionMatch.groupValues[2].toInt()
                current = null
                continue
            }
            if (line.startsWith("## ")) { // '지난 행사 기록' 등
                section = null
                current = null
                continue
            }
            val sec = section ?: continue
            val item = ITEM_RE.find(line)
            if (item != null) {
                val url = item.groupValues[2].trim()
                current = Lecture(id = shortHash(url), source = "dev-event", title = item.groupValues[1].trim(), url = url)
                    .also(out::add)
                continue
            }
            val cur = current ?: continue
            val field = FIELD_RE.find(line) ?: continue
            val key = field.groupValues[1].trim()
            val value = field.groupValues[2]
            when (key) {
                "분류" -> cur.tags = Regex("`([^`]+)`").findAll(value).map { it.groupValues[1].trim() }.toList()
                "주최" -> cur.host = value.trim()
                "일시", "접수" -> {
                    cur.dateKind = key
                    val (s, e) = parseDateRange(value, sec.first, sec.second)
                    cur.start = s
                    cur.end = e
                }
            }
        }
        // '접수' 항목은 기간 끝이 신청 마감, '일시' 항목은 그대로 강의 일시.
        for (e in out) {
            if (e.dateKind == "접수") e.registerDue = e.end
            if (e.dateKind == "일시") {
                e.lectureStart = e.start
                e.lectureEnd = e.end
            }
            e.matched = Rules.matchesDevEvent(e.title, e.tags)
        }
        return out
    }
}
