package com.glorygem.educollector.data

/** 화면·알림이 같이 쓰는 조회. 서버 queries.mjs 와 같은 규칙. */
object Queries {
    private fun has(hay: String, q: String) = hay.contains(q, ignoreCase = true)

    fun matches(e: Lecture, q: String) = q.isBlank() || has(e.title, q) || has(e.host, q) || e.tags.any { has(it, q) }

    /** 접수 중·예정(마감 빠른 순) */
    fun open(all: List<Lecture>, q: String = "", now: Long = System.currentTimeMillis()) =
        all.filter { it.matched && it.activeUntil >= now && matches(it, q) }.sortedBy { it.deadline ?: Long.MAX_VALUE }

    /** 지난 강의(최근 순) */
    fun past(all: List<Lecture>, q: String = "", now: Long = System.currentTimeMillis()) =
        all.filter { it.matched && it.activeUntil < now && matches(it, q) }.sortedByDescending { it.deadline ?: 0 }

    data class Day(val today: List<Lecture>, val tomorrow: List<Lecture>, val closing: List<Lecture>) {
        val isEmpty get() = today.isEmpty() && tomorrow.isEmpty() && closing.isEmpty()
    }

    /** 오늘 열리는 강의 / 내일 열리는 강의 / 오늘 신청 마감(한국 시간 기준). */
    fun day(all: List<Lecture>, now: Long = System.currentTimeMillis()): Day {
        val today = kstDate(now)
        val tomorrow = today.plusDays(1)
        val open = open(all, now = now)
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
