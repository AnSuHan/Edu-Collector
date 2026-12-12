package com.glorygem.educollector.data

import android.content.Context
import android.util.Log
import com.glorygem.educollector.data.register.Registrar
import com.glorygem.educollector.data.source.DevEvent
import com.glorygem.educollector.data.source.Eventus
import com.glorygem.educollector.data.source.LectureTime
import com.glorygem.educollector.data.source.Onoffmix
import com.glorygem.educollector.data.source.Replays
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 수집 한 번: Dev-Event·이벤터스·온오프믹스 → 강의 일시 보완 → 중복 합치기 → 다시보기 목록.
 * → (켜 두었으면) 자동 신청. 서버(server/src/jobs.mjs)의 runAll 과 같은 순서. 발표자료 저장은 하지 않는다.
 */
object Collector {
    private const val TAG = "Collector"
    private const val LECTURE_LOOKUP_BUDGET = 20
    private const val KEEP_PAST_MS = 90 * DAY_MS

    /** 알릴 거리: 아직 알리지 않은 새 강의·다시보기(첫 수집에서는 비어 있음)와 신청 결과. */
    data class Outcome(
        val result: RunResult,
        val newLectures: List<Lecture>,
        val newReplays: List<Replay>,
        val registered: List<Lecture> = emptyList(),
        val manual: List<Lecture> = emptyList(),
    )

    /** 이미 돌고 있으면 null(기다리지 않음). */
    suspend fun run(context: Context, reason: String): Outcome? = withContext(Dispatchers.IO) {
        Repo.init(context)
        synchronized(this@Collector) {
            if (Repo.running) return@withContext null
            Repo.markRunning(true)
        }
        try {
            runInternal(context, Prefs.get(context), reason)
        } finally {
            Repo.markRunning(false)
        }
    }

    private suspend fun runInternal(context: Context, prefs: Prefs, reason: String): Outcome {
        val started = System.currentTimeMillis()
        val interest = prefs.interest
        val errors = mutableListOf<String>()
        suspend fun step(name: String, block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "$name 실패", e)
                errors += "$name: ${e.message ?: e.javaClass.simpleName}"
            }
        }

        if (prefs.devEvent) step("Dev-Event") {
            val etag = Repo.read { meta.etags[DevEvent.README] }
            val res = Http.get(DevEvent.README, etag = etag)
            if (res.notModified) return@step
            val parsed = DevEvent.parse(res.text)
            Repo.edit {
                val now = System.currentTimeMillis()
                parsed.forEach { Rules.upsert(this, it, now) }
                res.etag?.let { meta.etags[DevEvent.README] = it }
            }
        }

        if (prefs.eventus) step("이벤터스") {
            val found = Eventus.collect(interest)
            Repo.edit {
                val now = System.currentTimeMillis()
                found.forEach { Rules.upsert(this, it, now) }
            }
        }

        if (prefs.onoffmix) step("온오프믹스") {
            val found = Onoffmix.collect(interest)
            val fresh = Repo.edit {
                val now = System.currentTimeMillis()
                found.mapNotNull { Rules.upsert(this, it, now)?.copy() }
            }
            // 새로 저장한 것만 상세 페이지에서 신청 마감·주최를 채운다.
            for (ev in fresh) {
                runCatching { Onoffmix.enrich(ev) }.onFailure { Log.w(TAG, "온오프믹스 상세 ${ev.url}", it) }
                Repo.edit {
                    events[ev.id]?.let {
                        it.lectureStart = it.lectureStart ?: ev.lectureStart
                        it.lectureEnd = it.lectureEnd ?: ev.lectureEnd
                        it.registerDue = ev.registerDue ?: it.registerDue
                        if (it.host.isEmpty()) it.host = ev.host
                    }
                }
            }
        }

        step("강의 일시") {
            val now = System.currentTimeMillis()
            val targets = Repo.read {
                events.values.filter {
                    it.matched && it.lectureAt == null && it.lectureLookupAt == null && (it.end == null || it.end!! >= now - DAY_MS)
                }.take(LECTURE_LOOKUP_BUDGET).map { it.copy() }
            }
            for (ev in targets) {
                val found = runCatching { LectureTime.lookup(ev) }.getOrNull()
                Repo.edit {
                    events[ev.id]?.let {
                        if (found != null) {
                            it.lectureStart = found.start
                            if (found.end != null) it.lectureEnd = found.end
                        }
                        it.lectureLookupAt = System.currentTimeMillis()
                    }
                }
                Thread.sleep(300)
            }
        }

        Repo.edit {
            Rules.mergeDuplicates(this)
            // 오래 지난 강의는 지운다(파일이 끝없이 커지지 않게).
            val cutoff = System.currentTimeMillis() - KEEP_PAST_MS
            events.values.removeAll { it.activeUntil < cutoff }
        }

        // 자동 신청: 첫 수집 직후에도 한다(켜 둔 사람은 지금 열린 강의를 신청하려는 것).
        var regCount = Registrar.Count()
        if (prefs.autoRegister && prefs.profile.isComplete) step("자동 신청") {
            regCount = Registrar.register(context, ids = null, fromUser = false)
        }

        step("다시보기") {
            val etag = Repo.read { meta.etags[Replays.README] }
            val res = Http.get(Replays.README, etag = etag)
            if (res.notModified) return@step
            val parsed = Replays.parseReadme(res.text)
            Repo.edit {
                val now = System.currentTimeMillis()
                for (r in parsed) {
                    val prev = replays[r.slug]
                    if (prev == null) {
                        replays[r.slug] = r.apply { firstSeen = now }
                    } else {
                        // 세션 수가 바뀌었으면 다음에 열 때 세션을 다시 받는다.
                        if (prev.sessionCount != r.sessionCount) prev.sessionsFetchedAt = null
                        prev.title = r.title; prev.pageUrl = r.pageUrl; prev.playlists = r.playlists
                        prev.sessionCount = r.sessionCount; prev.hasSessionFile = r.hasSessionFile
                        prev.tags = r.tags; prev.host = r.host; prev.date = r.date; prev.year = r.year
                    }
                }
                res.etag?.let { meta.etags[Replays.README] = it }
            }
        }

        return Repo.edit {
            val now = System.currentTimeMillis()
            // 첫 수집: 이미 있던 것은 '새 소식'으로 치지 않는다(알림 폭탄 방지).
            if (!meta.bootstrapped && errors.isEmpty()) {
                events.values.forEach { it.notified = true }
                replays.values.forEach { it.notified = true }
                meta.bootstrapped = true
                meta.bootstrappedAt = now
            }
            val newLectures = if (!meta.bootstrapped) emptyList()
            else events.values.filter { interest.accepts(it) && !it.notified && it.activeUntil >= now }.sortedBy { it.deadline ?: Long.MAX_VALUE }.map { it.copy() }
            val newReplays = if (!meta.bootstrapped) emptyList() else replays.values.filter { !it.notified }.map { it.copy() }
            val unnotified = events.values.filter { it.reg?.notified == false }
            val registered = unnotified.filter { it.reg?.status == "registered" }.map { it.copy() }
            val manual = unnotified.filter { it.reg?.needsManual == true && it.activeUntil >= now }.map { it.copy() }
            val result = RunResult(reason, started, now, newLectures.size, newReplays.size, errors, regCount.registered, regCount.manual)
            meta.lastRun = result
            Outcome(result, newLectures, newReplays, registered, manual)
        }
    }

    /** 알림을 보냈거나(또는 알림을 껐거나) 해서 '새 소식'에서 뺀다. */
    suspend fun markNotified(lectureIds: Collection<String>, replaySlugs: Collection<String>) {
        if (lectureIds.isEmpty() && replaySlugs.isEmpty()) return
        Repo.edit {
            lectureIds.forEach { events[it]?.notified = true }
            replaySlugs.forEach { replays[it]?.notified = true }
        }
    }

    /** 신청 결과를 알렸다(또는 알림을 껐다). */
    suspend fun markRegNotified(ids: Collection<String>) {
        if (ids.isEmpty()) return
        Repo.edit { ids.forEach { id -> events[id]?.let { e -> e.reg = e.reg?.copy(notified = true) } } }
    }

    /** 다시보기 세션 목록(처음 열 때 받아 저장). */
    suspend fun loadSessions(context: Context, slug: String): List<Session> = withContext(Dispatchers.IO) {
        Repo.init(context)
        val r = Repo.read { replays[slug]?.copy() } ?: return@withContext emptyList()
        if (!r.hasSessionFile || (r.sessionsFetchedAt != null && r.sessions.isNotEmpty())) return@withContext r.sessions
        val sessions = Replays.parseEvent(Http.get("${Replays.EVENT_BASE}${r.slug}.md").text)
        Repo.edit {
            replays[slug]?.let {
                it.sessions = sessions
                it.sessionsFetchedAt = System.currentTimeMillis()
            }
        }
        sessions
    }
}
