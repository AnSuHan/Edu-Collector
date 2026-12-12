package com.glorygem.educollector.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.glorygem.educollector.data.Collector
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Repo

/** 주기 수집(백그라운드)·지금 수집(앱에서 누름). 새 강의·다시보기를 바로 알린다. */
class CollectWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val reason = inputData.getString(KEY_REASON) ?: "periodic"
        val out = Collector.run(applicationContext, reason) ?: return Result.success() // 이미 수집 중
        val prefs = Prefs.get(applicationContext)
        // 알림을 껐어도 '새 소식'에서는 빼서 나중에 한꺼번에 몰려오지 않게 한다.
        if (prefs.notifyNew) Notifier.newLectures(applicationContext, out.newLectures)
        if (prefs.notifyReplays) Notifier.newReplays(applicationContext, out.newReplays)
        Collector.markNotified(out.newLectures.map { it.id }, out.newReplays.map { it.slug })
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

/** 아침 요약: 먼저 수집하고, 오늘·내일 강의와 오늘 마감을 한 통으로 알린 뒤 다음 날 같은 시각을 예약한다. */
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
            Notifier.digest(ctx, Queries.day(lectures), fresh)
            Collector.markNotified(fresh.map { it.id }, out?.newReplays.orEmpty().map { it.slug })
            return Result.success()
        } finally {
            Scheduler.scheduleDigest(ctx, replace = false, fromWorker = true)
        }
    }
}
