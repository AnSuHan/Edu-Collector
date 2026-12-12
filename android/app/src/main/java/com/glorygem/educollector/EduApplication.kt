package com.glorygem.educollector

import android.app.Application
import com.glorygem.educollector.data.EnvImport
import com.glorygem.educollector.work.Notifier
import com.glorygem.educollector.work.Scheduler

class EduApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        // 개인용 빌드에 넣은 설정이 있으면 기기 설정으로 한 번 옮긴다(일반 빌드는 해당 없음).
        EnvImport.applyBundled(this)
        // 백그라운드 수집·아침 요약 예약(이미 있으면 그대로 둔다).
        Scheduler.ensure(this)
    }
}
