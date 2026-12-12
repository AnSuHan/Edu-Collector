package com.glorygem.educollector

import android.app.Application
import com.glorygem.educollector.work.Notifier
import com.glorygem.educollector.work.Scheduler

class EduApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        // 백그라운드 수집·아침 요약 예약(이미 있으면 그대로 둔다).
        Scheduler.ensure(this)
    }
}
