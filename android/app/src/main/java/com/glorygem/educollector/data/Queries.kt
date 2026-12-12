package com.glorygem.educollector.data

/** 화면·알림이 같이 쓰는 조회. 서버 queries.mjs 와 같은 규칙. */
object Queries {
    private fun has(hay: String, q: String) = hay.contains(q, ignoreCase = true)

    fun matches(e: Lecture, q: String) = q.isBlank() || has(e.title, q) || has(e.host, q) || e.tags.any { has(it, q) }

    /** 접수 중·예정(마감 빠른 순) */
    fun open(all: List<Lecture>, q: String = "", interest: Interest = Interest(), now: Long = System.currentTimeMillis()) =
        all.filter { interest.accepts(it) && it.activeUntil >= now && matches(it, q) }.sortedBy { it.deadline ?: Long.MAX_VALUE }

    /** 지난 강의(최근 순) */
    fun past(all: List<Lecture>, q: String = "", interest: Interest = Interest(), now: Long = System.currentTimeMillis()) =
        all.filter { interest.accepts(it) && it.activeUntil < now && matches(it, q) }.sortedByDescending { it.deadline ?: 0 }

    // ---- 신청 현황 ----

    /** 신청함(자동 신청 + 직접 신청함으로 표시). 다가오는 강의 먼저, 지난 강의는 뒤에 최근 순. */
    fun registered(all: List<Lecture>, now: Long = System.currentTimeMillis()): List<Lecture> {
        val done = all.filter { it.reg?.isDone == true }
        val key = { e: Lecture -> e.lectureAt ?: e.deadline ?: 0 }
        return done.filter { it.activeUntil >= now }.sortedBy(key) + done.filter { it.activeUntil < now }.sortedByDescending(key)
    }

    /** 직접 신청 필요(아직 끝나지 않은 강의, 마감 빠른 순). */
    fun manual(all: List<Lecture>, now: Long = System.currentTimeMillis()) =
        all.filter { it.reg?.needsManual == true && it.activeUntil >= now }.sortedBy { it.deadline ?: Long.MAX_VALUE }

    /** 미신청: 관심 분야의 신청 마감 전 강의 중 아직 신청하지 않은 것(다시 시도할 실패 포함, '신청 안 함' 제외). */
    fun unregistered(all: List<Lecture>, interest: Interest, now: Long = System.currentTimeMillis()) =
        all.filter { e ->
            interest.accepts(e) && e.activeUntil >= now && (e.deadline ?: Long.MAX_VALUE) >= now &&
                (e.reg == null || e.reg?.willRetry == true)
        }.sortedBy { it.deadline ?: Long.MAX_VALUE }

    data class Day(val today: List<Lecture>, val tomorrow: List<Lecture>, val closing: List<Lecture>) {
        val isEmpty get() = today.isEmpty() && tomorrow.isEmpty() && closing.isEmpty()
    }

    /** 오늘 열리는 강의 / 내일 열리는 강의 / 오늘 신청 마감(한국 시간 기준). */
    fun day(all: List<Lecture>, interest: Interest = Interest(), now: Long = System.currentTimeMillis()): Day {
        val today = kstDate(now)
        val tomorrow = today.plusDays(1)
        val open = open(all, interest = interest, now = now)
        val byLecture = compareBy<Lecture> { it.lectureAt ?: Long.MAX_VALUE }
        return Day(
            today = open.filter { it.lectureAt?.let(::kstDate) == today }.sortedWith(byLecture),
            tomorrow = open.filter { it.lectureAt?.let(::kstDate) == tomorrow }.sortedWith(byLecture),
            closing = open.filter { d -> d.deadline?.let { kstDate(it) == today && it >= now } == true }.sortedBy { it.deadline },
        )
    }

    fun replays(all: List<Replay>, q: String = "") =
        all.filter { q.isBlank() || has(it.title, q) || has(it.host, q) || it.tags.any { t -> has(t, q) } }
            .sortedWith(compareByDescending<Replay> { it.year }.thenByDescending { it.firstSeen })
}
