package com.glorygem.educollector.data.register

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Profile
import com.glorygem.educollector.data.Registration
import com.glorygem.educollector.data.Repo
import com.glorygem.educollector.data.EnvImport
import com.glorygem.educollector.data.Rules
import com.glorygem.educollector.data.Telegram
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URI

/** 신청 한 번의 결과. status: registered | manual | failed */
data class Outcome(
    val status: String,
    val reason: String? = null,
    val method: String? = null,
    val applyUrl: String? = null,
    val confirmUrl: String? = null,
) {
    companion object {
        fun manual(reason: String?) = Outcome("manual", reason = reason)
    }
}

/**
 * 신청 오케스트레이터(서버 register/index.mjs 포팅). 마이페이지의 내 정보로 신청한다.
 *   - 이벤터스 자체 신청  → 비회원 신청, 회원 전용이면 로그인 세션으로(EventusApply)
 *   - 구글폼(직접 링크·이벤터스 외부 링크·온오프믹스 본문 링크) → 폼 제출(GoogleForm)
 *   - 그 밖(온오프믹스 로그인, 주최사 사이트 등) → manual(직접 신청 필요)과 이유
 * 결과는 Lecture.reg 에 남는다.
 */
object Registrar {
    private const val TAG = "Registrar"
    /** 한 번에(수집 한 번에) 신청 시도할 최대 개수. */
    const val MAX_PER_RUN = 15

    private val lock = Mutex()
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** 지금 신청 중인 강의 id(화면에 진행 표시). */
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    private val SOURCE_NAME = mapOf("eventus" to "이벤터스", "onoffmix" to "온오프믹스", "dev-event" to "Dev-Event")
    private val GFORM = Regex("https?://(?:forms\\.gle/[\\w-]+|docs\\.google\\.com/forms/d/(?:e/)?[\\w-]+(?:/viewform)?)")

    private fun hostOf(url: String) = runCatching { URI(url).host.removePrefix("www.") }.getOrNull() ?: url

    /** 자동 신청 대상: 관심 분야이고, 아직 신청 안 했거나(다시 시도 남은 실패), 신청 마감 전. */
    fun targets(lectures: Collection<Lecture>, interest: Interest, now: Long = System.currentTimeMillis()): List<Lecture> =
        lectures.filter { interest.accepts(it) && (it.reg == null || it.reg!!.willRetry) && (it.deadline ?: 0) >= now }
            .sortedBy { it.deadline }

    /** 한 강의 신청 시도(블로킹). */
    fun registerOne(e: Lecture, profile: Profile, eventusCookie: String?): Outcome {
        val src = e.sources.firstOrNull() ?: e.source
        val eu = EventusApply.ids(e.url)
        val ctx = Answer.Ctx(profile, SOURCE_NAME[if (eu != null) "eventus" else src] ?: "이벤터스")

        if (GoogleForm.isGoogleForm(e.url)) return GoogleForm.submit(e.url, ctx).copy(applyUrl = e.url)

        if (eu != null) {
            val ext = EventusApply.externalApplyUrl(Web.Session().text(e.url))
            if (ext == null) return EventusApply.register(eu, ctx, eventusCookie).copy(applyUrl = e.url)
            if (GoogleForm.isGoogleForm(ext)) return GoogleForm.submit(ext, ctx).copy(applyUrl = ext)
            return Outcome("manual", "주최사 사이트(${hostOf(ext)})에서 신청", applyUrl = ext)
        }

        if (Regex("onoffmix\\.com/event/\\d+").containsMatchIn(e.url)) {
            val gf = GFORM.find(Web.Session().text(e.url))?.value
            if (gf != null) return GoogleForm.submit(gf, ctx.copy(sourceLabel = "온오프믹스")).copy(applyUrl = gf)
            return Outcome("manual", "온오프믹스 회원 신청 — 마이페이지에서 온오프믹스에 로그인한 뒤 신청 페이지에서 신청", applyUrl = e.url)
        }

        // 그 밖의 페이지: 본문에 구글폼 링크가 있으면 그걸로
        try {
            GFORM.find(Web.Session().text(e.url))?.value?.let { return GoogleForm.submit(it, ctx).copy(applyUrl = it) }
        } catch (_: Exception) {
            // 페이지를 못 읽으면 직접 신청
        }
        return Outcome("manual", "주최사 사이트(${hostOf(e.url)})에서 신청", applyUrl = e.url)
    }

    /** 마이페이지에서 로그인해 둔 이벤터스 세션 쿠키(WebView). 없으면 null. */
    private fun eventusCookie(): String? = runCatching {
        CookieManager.getInstance().getCookie("https://${EventusApply.APPLY_HOST}")
    }.getOrNull()?.takeIf { it.isNotBlank() }

    data class Count(val registered: Int = 0, val manual: Int = 0, val failed: Int = 0, val error: String? = null)

    /**
     * 신청 시도. ids 가 null 이면 자동 신청 대상 전부(최대 max), 아니면 그 강의들.
     * fromUser: 화면에서 누른 것이면 결과를 바로 보므로 알림을 보내지 않는다.
     */
    suspend fun register(context: Context, ids: List<String>?, max: Int = MAX_PER_RUN, fromUser: Boolean): Count = withContext(Dispatchers.IO) {
        lock.withLock {
            Repo.init(context)
            val prefs = Prefs.get(context)
            val profile = prefs.profile
            if (!profile.isComplete) return@withLock Count(error = "마이페이지에 이름·휴대폰·이메일을 먼저 등록하세요")
            val now = System.currentTimeMillis()
            // 이미 다른 곳에서 신청한 강의는 신청함으로 표시만 하고 다시 신청하지 않는다.
            val already = EnvImport.alreadyRegistered(context)
            if (already.isNotEmpty()) Repo.edit {
                events.values.filter { it.reg?.isDone != true && Rules.canonicalKey(it.url) in already }.forEach {
                    it.reg = Registration("registered", reason = "이미 신청함", applyUrl = it.url, attempts = 0, updatedAt = now, notified = true)
                }
            }
            val list = Repo.read {
                if (ids == null) targets(events.values, prefs.interest, now)
                else ids.mapNotNull { events[it] }.filter { it.reg?.isDone != true }
            }.take(max).map { it.copy() }
            val cookie = eventusCookie()
            var count = Count()
            val doneIds = mutableListOf<String>()
            for ((i, e) in list.withIndex()) {
                _busy.value = _busy.value + e.id
                val r = try {
                    registerOne(e, profile, cookie)
                } catch (ex: CancellationException) {
                    _busy.value = _busy.value - e.id
                    throw ex
                } catch (ex: Exception) {
                    Log.w(TAG, "신청 실패 ${e.url}", ex)
                    Outcome("failed", reason = ex.message ?: ex.javaClass.simpleName)
                }
                Repo.edit {
                    events[e.id]?.let { cur ->
                        val prev = cur.reg
                        cur.reg = Registration(
                            status = r.status,
                            reason = r.reason,
                            method = r.method,
                            applyUrl = r.applyUrl ?: prev?.applyUrl,
                            confirmUrl = r.confirmUrl,
                            attempts = (prev?.attempts ?: 0) + 1,
                            updatedAt = System.currentTimeMillis(),
                            notified = fromUser,
                        )
                    }
                }
                _busy.value = _busy.value - e.id
                doneIds += e.id
                count = when (r.status) {
                    "registered" -> count.copy(registered = count.registered + 1)
                    "manual" -> count.copy(manual = count.manual + 1)
                    else -> count.copy(failed = count.failed + 1)
                }
                Log.i(TAG, "신청 ${r.status}: ${e.title.take(40)}${r.reason?.let { " — $it" } ?: ""}")
                if (i < list.lastIndex) delay(800)
            }
            // 화면에서 누른 신청도 텔레그램에는 기록을 남긴다(기기 알림은 화면에서 바로 보므로 생략).
            if (fromUser && prefs.notifyRegister && doneIds.isNotEmpty()) {
                val now2 = System.currentTimeMillis()
                val (ok, manual) = Repo.read {
                    val ls = doneIds.mapNotNull { events[it]?.copy() }
                    ls.filter { it.reg?.status == "registered" } to ls.filter { it.reg?.needsManual == true && it.activeUntil >= now2 }
                }
                Telegram.notify(context, Telegram.registrationsMessage(ok, manual))
            }
            count
        }
    }

    /** 사용자가 직접 표시: done(직접 신청함) | skipped(신청 안 함) | null(미신청으로 되돌리기). */
    suspend fun mark(context: Context, id: String, status: String?) {
        Repo.init(context)
        Repo.edit {
            events[id]?.let { cur ->
                cur.reg = status?.let {
                    Registration(
                        status = it,
                        reason = if (it == "done") "직접 신청함" else null,
                        applyUrl = cur.reg?.applyUrl,
                        confirmUrl = cur.reg?.confirmUrl,
                        attempts = cur.reg?.attempts ?: 0,
                        updatedAt = System.currentTimeMillis(),
                        notified = true,
                    )
                }
            }
        }
    }
}
