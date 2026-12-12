package com.glorygem.educollector.data

import java.net.URI

/**
 * 어떤 강의를 받을지 정하는 규칙과 같은 행사 합치기. 서버의 config.mjs 기본값·events.mjs 와 같다.
 */
object Rules {
    val itKeywords = ("AI,인공지능,LLM,GPT,생성형,에이전트,Agent,머신러닝,딥러닝,개발,개발자,프로그래밍,코딩,바이브코딩,클라우드," +
        "AWS,Azure,GCP,쿠버네티스,Kubernetes,DevOps,데이터,DB,데이터베이스,보안,해킹,백엔드,프론트엔드,API,오픈소스,파이썬,Python," +
        "자바,Java,SW,소프트웨어,IT,AX,DX,디지털전환,자동화,SaaS,MCP,Claude,Copilot").split(',')

    /** Dev-Event: 모두 있어야 하는 분류 / 하나라도 있으면 제외 / 이 중 하나는 있어야 하는 유형. */
    val requireTags = listOf("무료", "온라인")
    val excludeTags = listOf("대회", "유료")
    val typeTags = listOf("세미나", "모임", "교육")

    /** 제목이 맞으면 강의가 아닌 모집 공고·재테크 등으로 보고 제외. */
    private val excludeWords = ("모집|오디션|선발|펠로우?십|fellowship|부트캠프|bootcamp|batch|기수|해커톤|공모전|찾습니다|스터디원|" +
        "자동매매|주식|코인|재테크|투자|부동산|속기|유튜버|수익화|부업|창업").split('|')
    val excludeTitle = Regex(excludeWords.joinToString("|"), RegexOption.IGNORE_CASE)

    /** 사용자가 관심 키워드로 넣은 분야(예: 재테크·창업)는 제외 단어에서 뺀다. */
    fun excludeTitleFor(keywords: List<String>): Regex {
        if (keywords.isEmpty()) return excludeTitle
        val plain = { w: String -> w.replace("?", "") }
        val kept = excludeWords.filterNot { w -> keywords.any { k -> k.contains(plain(w), true) || plain(w).contains(k, true) } }
        return if (kept.isEmpty()) Regex("(?!)") else Regex(kept.joinToString("|"), RegexOption.IGNORE_CASE)
    }

    val eventusCategories = listOf("IT/프로그래밍", "과학기술")
    val eventusEventTypes = listOf("강연/세미나", "모임/커뮤니티", "워크샵/클리닉")
    val onoffmixGeneric = listOf("웨비나", "온라인", "세미나", "특강")
    val onoffmixKeywords = listOf("AI", "개발", "클라우드", "데이터")
    const val ONOFFMIX_MAX_PAGES = 2

    /** 강의가 이 길이를 넘으면 웨비나가 아니라 장기 과정으로 본다. */
    private const val MAX_LECTURE_MS = 12 * HOUR_MS

    /** 짧은 영문 약어(IT·AI 등)는 단어 경계로 감싸 'Digital' 같은 오탐을 막는다. */
    val itRegex: Regex = keywordRegex(itKeywords)

    fun keywordRegex(list: List<String>): Regex = Regex(
        list.joinToString("|") { k ->
            val esc = Regex.escape(k)
            if (Regex("^[A-Za-z0-9]{1,4}$").matches(k)) "(?<![A-Za-z])$esc(?![A-Za-z])" else esc
        },
        RegexOption.IGNORE_CASE,
    )

    fun isShortLecture(start: Long?, end: Long?) = start == null || end == null || end - start <= MAX_LECTURE_MS

    private fun hasTag(tags: List<String>, wanted: String) = tags.any { it == wanted || it.startsWith("$wanted(") }

    fun matchesDevEvent(title: String, tags: List<String>): Boolean =
        requireTags.all { hasTag(tags, it) } &&
            excludeTags.none { hasTag(tags, it) } &&
            typeTags.any { hasTag(tags, it) } &&
            !excludeTitle.containsMatchIn(title)

    // ---- 같은 행사 판별 ----

    /** 출처가 달라도 같은 행사를 가리키는 키. 이벤터스·온오프믹스는 번호, 그 밖은 정규화한 URL. */
    fun canonicalKey(url: String): String = try {
        val u = URI(url)
        val host = (u.host ?: "").lowercase().removePrefix("www.")
        val path = u.rawPath ?: ""
        val eu = Regex("/event/(\\d+)").find(path)
        when {
            host.endsWith("event-us.kr") && eu != null -> "eventus:${eu.groupValues[1]}"
            host == "onoffmix.com" && eu != null -> "onoffmix:${eu.groupValues[1]}"
            else -> "url:$host${path.trimEnd('/')}"
        }
    } catch (e: Exception) {
        "url:$url"
    }

    private val PUNCT = Regex("[\\s\\p{P}\\p{S}\\u00A0]+")

    fun normTitle(title: String) = title.lowercase().replace(Regex("&#0?39;|&amp;"), "").replace(PUNCT, "")

    /** 앞머리 [주최]·(무료) 같은 괄호 구간을 떼고 정규화. */
    fun coreTitle(title: String) = normTitle(title.replace(Regex("^(\\s*[\\[(【<][^\\])】>]{0,30}[\\])】>]\\s*)+"), ""))

    fun similarTitle(a: String, b: String): Boolean {
        val x = coreTitle(a)
        val y = coreTitle(b)
        if (x.length < 8 || y.length < 8) return false
        val n = minOf(14, x.length, y.length)
        return x.take(n) == y.take(n) || x.contains(y) || y.contains(x)
    }

    private fun day(e: Lecture) = (e.lectureAt ?: e.deadline)?.let { it / DAY_MS }

    fun findDuplicate(events: Collection<Lecture>, ev: Lecture): Lecture? {
        val key = canonicalKey(ev.url)
        val title = normTitle(ev.title)
        val lec = ev.lectureAt
        for (e in events) {
            if (e.id == ev.id) continue
            if (e.canonicalKey.ifEmpty { canonicalKey(e.url) } == key) return e
            val d1 = day(ev)
            val d2 = day(e)
            if (title.length >= 8 && normTitle(e.title) == title && (d1 == null || d2 == null || d1 == d2)) return e
            val elec = e.lectureAt
            if (lec != null && elec != null && lec == elec && similarTitle(e.title, ev.title)) return e
        }
        return null
    }

    /**
     * 수집한 강의를 저장한다. 같은 행사가 있으면 빈 정보만 채우고 출처를 더한다.
     * 새로 저장했으면 그 레코드를, 아니면 null.
     */
    fun upsert(data: StoreData, ev: Lecture, now: Long): Lecture? {
        val id = ev.id.ifEmpty { "${ev.source}-${shortHash(canonicalKey(ev.url))}" }
        ev.id = id
        val existing = data.events[id] ?: findDuplicate(data.events.values, ev)
        if (existing != null) {
            if (existing.lectureStart == null) existing.lectureStart = ev.lectureStart
            if (existing.lectureEnd == null) existing.lectureEnd = ev.lectureEnd
            if (existing.registerDue == null) existing.registerDue = ev.registerDue
            if (existing.host.isEmpty()) existing.host = ev.host
            existing.sources = (existing.sources + ev.source).distinct()
            if (existing.source == ev.source) {
                // 같은 출처의 갱신: 빈 값으로 페이지에서 읽어 둔 강의 일시 등을 지우지 않는다.
                if (ev.title.isNotEmpty()) existing.title = ev.title
                if (ev.url.isNotEmpty()) existing.url = ev.url
                if (ev.host.isNotEmpty()) existing.host = ev.host
                if (ev.tags.isNotEmpty()) existing.tags = ev.tags
                ev.dateKind?.let { existing.dateKind = it }
                ev.start?.let { existing.start = it }
                ev.end?.let { existing.end = it }
                ev.lectureStart?.let { existing.lectureStart = it }
                ev.lectureEnd?.let { existing.lectureEnd = it }
                ev.registerDue?.let { existing.registerDue = it }
                existing.externalApply = ev.externalApply
                existing.matched = ev.matched
                existing.updatedAt = now
            }
            return null
        }
        ev.canonicalKey = canonicalKey(ev.url)
        ev.sources = listOf(ev.source)
        ev.firstSeen = now
        ev.updatedAt = now
        ev.notified = false
        data.events[id] = ev
        return ev
    }

    /** 저장된 강의 중 같은 행사를 하나로 합친다(먼저 본 것을 남김). 합친 개수. */
    fun mergeDuplicates(data: StoreData): Int {
        val kept = linkedMapOf<String, Lecture>()
        var merged = 0
        for (e in data.events.values.sortedBy { it.firstSeen }) {
            val dup = findDuplicate(kept.values, e)
            if (dup == null) {
                kept[e.id] = e
                continue
            }
            if (dup.lectureStart == null) dup.lectureStart = e.lectureStart
            if (dup.lectureEnd == null) dup.lectureEnd = e.lectureEnd
            if (dup.registerDue == null) dup.registerDue = e.registerDue
            if (dup.host.isEmpty()) dup.host = e.host
            dup.sources = (dup.sources + e.sources).distinct()
            dup.matched = dup.matched || e.matched
            dup.notified = dup.notified || e.notified
            if (dup.reg == null || (dup.reg?.isDone != true && e.reg?.isDone == true)) dup.reg = e.reg ?: dup.reg
            merged++
        }
        if (merged > 0) {
            data.events.clear()
            data.events.putAll(kept)
        }
        return merged
    }
}
