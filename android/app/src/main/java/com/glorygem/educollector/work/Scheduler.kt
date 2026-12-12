package com.glorygem.educollector.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.glorygem.educollector.data.Prefs
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * 백그라운드 작업 예약(WorkManager — 재부팅 뒤에도 유지되고, 배터리 절약 모드에 맞춰 실행된다).
 * - collect: N시간마다 수집 → 새 강의 알림
 * - digest:  매일 정해진 시각(기기 시간대) 아침 요약. 한 번 돌 때마다 다음 날을 다시 예약해 시각이 밀리지 않게 한다.
 */
object Scheduler {
    private const val COLLECT = "collect"
    private const val COLLECT_NOW = "collect-now"
    private const val DIGEST = "digest"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** 앱 시작·설정 변경 때. updateInterval 이면 주기를 새 값으로 바꾼다. */
    fun ensure(context: Context, updateInterval: Boolean = false) {
        val prefs = Prefs.get(context)
        val hours = prefs.intervalHours.toLong()
        val req = PeriodicWorkRequestBuilder<CollectWorker>(hours, TimeUnit.HOURS, 1, TimeUnit.HOURS)
            .setConstraints(network)
            // 초기 지연을 두지 않는다: 주기 작업은 이미 각 주기의 마지막 1시간(flex) 안에 돌므로,
            // 지연을 더하면 설치 후 첫 백그라운드 수집이 두 주기 가까이 밀린다.
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            COLLECT,
            if (updateInterval) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
        scheduleDigest(context, replace = false)
    }

    /**
     * replace: 설정을 바꿨을 때 기존 예약을 새 시각으로 바꾼다.
     * fromWorker: 요약 작업이 끝나며 다음 날을 예약할 때 — REPLACE 는 실행 중인 자기 자신을 취소하므로
     * 이어 붙인다(APPEND_OR_REPLACE: 지금 작업이 끝난 시점부터 지연을 센다).
     */
    fun scheduleDigest(context: Context, replace: Boolean, fromWorker: Boolean = false) {
        val prefs = Prefs.get(context)
        val wm = WorkManager.getInstance(context)
        if (!prefs.notifyDigest) {
            wm.cancelUniqueWork(DIGEST)
            return
        }
        val req = OneTimeWorkRequestBuilder<DigestWorker>()
            .setInitialDelay(delayUntil(prefs.digestMinute).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        val policy = when {
            fromWorker -> ExistingWorkPolicy.APPEND_OR_REPLACE
            replace -> ExistingWorkPolicy.REPLACE
            else -> ExistingWorkPolicy.KEEP
        }
        wm.enqueueUniqueWork(DIGEST, policy, req)
    }

    /** 다음 hh:mm(기기 시간대)까지 남은 시간. 1분 안쪽이면 다음 날로. */
    fun delayUntil(minuteOfDay: Int, now: ZonedDateTime = ZonedDateTime.now()): Duration {
        var next = now.with(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))
        if (!next.isAfter(now.plusMinutes(1))) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** 앱에서 '지금 수집'. 네트워크가 연결되면 곧바로 돈다. */
    fun collectNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<CollectWorker>()
            .setConstraints(network)
            .setInputData(workDataOf(CollectWorker.KEY_REASON to CollectWorker.REASON_MANUAL))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(COLLECT_NOW, ExistingWorkPolicy.KEEP, req)
    }
}
