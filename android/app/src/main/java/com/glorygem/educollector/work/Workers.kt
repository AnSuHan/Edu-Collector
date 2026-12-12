package com.glorygem.educollector.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.glorygem.educollector.data.Collector
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Repo
import com.glorygem.educollector.data.Telegram

/** 주기 수집(백그라운드)·지금 수집(앱에서 누름). 새 강의·다시보기·신청 결과를 기기 알림과 (켜 두었으면) 텔레그램으로 알린다. */
class CollectWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val reason = inputData.getString(KEY_REASON) ?: "periodic"
        val out = Collector.run(ctx, reason) ?: return Result.success() // 이미 수집 중
        val prefs = Prefs.get(ctx)
        // 알림을 껐어도 '새 소식'에서는 빼서 나중에 한꺼번에 몰려오지 않게 한다.
        if (prefs.notifyNew) {
            Notifier.newLectures(ctx, out.newLectures)
            Telegram.notify(ctx, Telegram.newLecturesMessage(out.newLectures))
        }
        if (prefs.notifyReplays) {
            Notifier.newReplays(ctx, out.newReplays)
            Telegram.notify(ctx, Telegram.newReplaysMessage(out.newReplays))
        }
        Collector.markNotified(out.newLectures.map { it.id }, out.newReplays.map { it.slug })
        notifyRegistrations(ctx, prefs, out, telegram = true)
        // 출처가 전부 실패했으면(대개 네트워크) 한 번만 다시 시도. 주기 작업은 다음 주기를 기다린다.
        val allFailed = out.result.errors.isNotEmpty() && out.result.errors.size >= enabledSources(prefs)
        return if (allFailed && reason == REASON_MANUAL && runAttemptCount < 1) Result.retry() else Result.success()
    }

    private fun enabledSources(p: Prefs) = listOf(p.devEvent, p.eventus, p.onoffmix).count { it } + 1 // + 다시보기

    companion object {
        const val KEY_REASON = "reason"
        const val REASON_MANUAL = "manual"
    }
}

/** 아침 요약: 먼저 수집하고, 오늘·내일 강의와 오늘 마감·신청 결과를 한 통으로 알린 뒤 다음 날 같은 시각을 예약한다. */
class DigestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs.get(ctx)
        try {
            if (!prefs.notifyDigest) return Result.success()
            val out = Collector.run(ctx, "digest")
            if (out != null && prefs.notifyReplays) Notifier.newReplays(ctx, out.newReplays)
            val lectures = Repo.state.value.lectures
            val fresh = out?.newLectures.orEmpty()
            val day = Queries.day(lectures, prefs.interest)
            Notifier.digest(ctx, day, fresh)
            // 텔레그램은 서버처럼 한 통에 신청 결과·새 다시보기까지 담는다.
            Telegram.notify(ctx, Telegram.digestMessage(
                day, fresh,
                if (prefs.notifyRegister) out?.registered.orEmpty() else emptyList(),
                if (prefs.notifyRegister) out?.manual.orEmpty() else emptyList(),
                if (prefs.notifyReplays) out?.newReplays.orEmpty() else emptyList(),
            ))
            Collector.markNotified(fresh.map { it.id }, out?.newReplays.orEmpty().map { it.slug })
            if (out != null) notifyRegistrations(ctx, prefs, out, telegram = false)
            return Result.success()
        } finally {
            Scheduler.scheduleDigest(ctx, replace = false, fromWorker = true)
        }
    }
}

/** 자동 신청 결과 알림(끄면 알리지 않고 '알림 보냄'으로만 표시). */
internal suspend fun notifyRegistrations(context: Context, prefs: Prefs, out: Collector.Outcome, telegram: Boolean) {
    if (prefs.notifyRegister) {
        Notifier.registrations(context, out.registered, out.manual)
        if (telegram) Telegram.notify(context, Telegram.registrationsMessage(out.registered, out.manual))
    }
    Collector.markRegNotified((out.registered + out.manual).map { it.id })
}
