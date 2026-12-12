package com.glorygem.educollector.data

/**
 * 기기에 저장하는 레코드. 시각은 모두 epoch 밀리초(UTC).
 * 서버(server/src/events.mjs)의 강의 레코드와 같은 규칙을 쓴다.
 */
data class Lecture(
    var id: String = "",
    var source: String,
    var title: String,
    var url: String,
    var host: String = "",
    var tags: List<String> = emptyList(),
    var sources: List<String> = listOf(source),
    /** Dev-Event 의 날짜 종류: '일시'(강의 일시) 또는 '접수'(신청 기간). */
    var dateKind: String? = null,
    var start: Long? = null,
    var end: Long? = null,
    var lectureStart: Long? = null,
    var lectureEnd: Long? = null,
    var registerDue: Long? = null,
    var matched: Boolean = true,
    var externalApply: Boolean = false,
    var canonicalKey: String = "",
    var firstSeen: Long = 0,
    var updatedAt: Long = 0,
    /** 알림을 보냈거나(또는 첫 수집이라 조용히 넘긴) 강의. */
    var notified: Boolean = false,
    var lectureLookupAt: Long? = null,
    /** 신청 상태(없으면 미신청). */
    var reg: Registration? = null,
) {
    /** 강의 시작(모르면 null). */
    val lectureAt: Long? get() = lectureStart ?: start.takeIf { dateKind == "일시" }

    val lectureEndAt: Long? get() = lectureEnd ?: end.takeIf { dateKind == "일시" }

    /** 신청 마감. 모르면 강의 시작, 그것도 모르면 원래 기간. */
    val deadline: Long? get() = registerDue ?: end.takeIf { dateKind == "접수" } ?: lectureStart ?: start ?: end

    /** 이 시각까지는 '진행 중'. */
    val activeUntil: Long get() = listOfNotNull(lectureEndAt, deadline, end).maxOrNull() ?: Long.MAX_VALUE
}

/**
 * 신청 상태.
 * status: registered(자동 신청 완료) | done(직접 신청함으로 표시) | manual(직접 신청 필요) |
 *         failed(일시 오류 — 최대 3번 다시 시도) | skipped(건너뜀)
 */
data class Registration(
    val status: String,
    val reason: String? = null,
    val method: String? = null,
    val applyUrl: String? = null,
    val confirmUrl: String? = null,
    val attempts: Int = 0,
    val updatedAt: Long = 0,
    val notified: Boolean = false,
) {
    val isDone get() = status == "registered" || status == "done"
    /** 직접 신청해야 하는 것: manual, 또는 다시 시도를 다 쓴 failed. */
    val needsManual get() = status == "manual" || (status == "failed" && attempts >= MAX_ATTEMPTS)
    val willRetry get() = status == "failed" && attempts < MAX_ATTEMPTS

    companion object {
        const val MAX_ATTEMPTS = 3
    }
}

data class Link(val label: String, val url: String)

data class Session(
    val title: String,
    val url: String?,
    val speakers: String = "",
    val track: String = "",
    val duration: String = "",
)

data class Replay(
    var slug: String,
    var year: Int,
    var title: String,
    var pageUrl: String? = null,
    var playlists: List<Link> = emptyList(),
    var sessionCount: Int = 0,
    var hasSessionFile: Boolean = false,
    var tags: List<String> = emptyList(),
    var host: String = "",
    var date: String = "",
    var sessions: List<Session> = emptyList(),
    var sessionsFetchedAt: Long? = null,
    var firstSeen: Long = 0,
    var notified: Boolean = false,
)

/** 한 번의 수집 결과(설정 화면·상단 상태줄에 보여 줌). */
data class RunResult(
    val reason: String,
    val startedAt: Long,
    val finishedAt: Long,
    val newLectures: Int,
    val newReplays: Int,
    val errors: List<String>,
    val registered: Int = 0,
    val manual: Int = 0,
)

class Meta {
    val etags = mutableMapOf<String, String>()
    var bootstrapped = false
    /** 첫 수집을 마친 시각. 그 전에 본 강의는 NEW 로 표시하지 않는다. */
    var bootstrappedAt = 0L
    var lastRun: RunResult? = null
}

/** 저장소 전체(파일 하나). Repo 의 잠금 안에서만 바꾼다. */
class StoreData {
    val events = linkedMapOf<String, Lecture>()
    val replays = linkedMapOf<String, Replay>()
    val meta = Meta()
}
