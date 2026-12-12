package com.glorygem.educollector.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.glorygem.educollector.MainActivity
import com.glorygem.educollector.R
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Replay
import com.glorygem.educollector.ui.Fmt

/** 기기 알림. 채널: 새 강의 / 아침 요약 / 새 다시보기. */
object Notifier {
    const val CH_NEW = "new_lectures"
    const val CH_DIGEST = "daily_digest"
    const val CH_REPLAY = "new_replays"
    const val CH_REG = "registrations"
    const val EXTRA_TAB = "tab"

    private const val ID_NEW = 1001
    private const val ID_DIGEST = 1002
    private const val ID_REPLAY = 1003
    private const val ID_REG = 1004

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_NEW, "새 강의", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "새로 찾은 무료 온라인 IT 강의" },
            NotificationChannel(CH_DIGEST, "아침 요약", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "오늘·내일 강의와 오늘 신청 마감" },
            NotificationChannel(CH_REPLAY, "새 다시보기", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "새로 올라온 행사 다시보기" },
            NotificationChannel(CH_REG, "신청 결과", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "자동 신청 완료·직접 신청이 필요한 강의" },
        ))
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun open(context: Context, tab: String, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code,
        Intent(context, MainActivity::class.java).putExtra(EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun line(e: Lecture): String {
        val time = Fmt.dateTime(e.lectureAt)?.let { "🎤$it " } ?: Fmt.dateTime(e.deadline)?.let { "📝~$it " } ?: ""
        return "$time${e.title}"
    }

    @SuppressLint("MissingPermission") // canNotify 로 확인
    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder): Boolean {
        if (!canNotify(context)) return false
        NotificationManagerCompat.from(context).notify(id, builder.build())
        return true
    }

    private fun base(context: Context, channel: String, title: String, text: String, tab: String, code: Int) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open(context, tab, code))
            .setAutoCancel(true)

    /** 새 강의 묶음 알림. 보냈으면 true. */
    fun newLectures(context: Context, list: List<Lecture>): Boolean {
        if (list.isEmpty()) return false
        val title = if (list.size == 1) "새 무료 강의" else "새 무료 강의 ${list.size}개"
        val style = NotificationCompat.InboxStyle().also { s -> list.take(6).forEach { s.addLine(line(it)) } }
        if (list.size > 6) style.setSummaryText("외 ${list.size - 6}개")
        return post(context, ID_NEW, base(context, CH_NEW, title, list.first().title, "open", 1).setStyle(style).setNumber(list.size))
    }

    fun newReplays(context: Context, list: List<Replay>): Boolean {
        if (list.isEmpty()) return false
        val title = if (list.size == 1) "새 다시보기" else "새 다시보기 ${list.size}개"
        val style = NotificationCompat.InboxStyle().also { s -> list.take(6).forEach { s.addLine("${it.title} · ${it.host}") } }
        return post(context, ID_REPLAY, base(context, CH_REPLAY, title, list.first().title, "replays", 3).setStyle(style))
    }

    /** 자동 신청 결과: 신청 완료 / 직접 신청 필요. */
    fun registrations(context: Context, done: List<Lecture>, manual: List<Lecture>): Boolean {
        if (done.isEmpty() && manual.isEmpty()) return false
        val title = listOfNotNull(
            "✅ 자동 신청 ${done.size}건".takeIf { done.isNotEmpty() },
            "✋ 직접 신청 필요 ${manual.size}건".takeIf { manual.isNotEmpty() },
        ).joinToString(" · ")
        val style = NotificationCompat.InboxStyle()
        done.take(5).forEach { style.addLine("✅ ${line(it)}") }
        manual.take(5).forEach { style.addLine("✋ ${it.title}${it.reg?.reason?.let { r -> " — $r" } ?: ""}") }
        val tab = if (manual.isNotEmpty()) "apply_manual" else "apply_done"
        return post(context, ID_REG, base(context, CH_REG, title, (done + manual).first().title, tab, 4).setStyle(style))
    }

    /** 아침 요약. 알릴 것이 없으면 보내지 않는다. */
    fun digest(context: Context, day: Queries.Day, fresh: List<Lecture>): Boolean {
        val newCount = fresh.size
        if (day.isEmpty && newCount == 0) return false
        val parts = listOfNotNull(
            "오늘 ${day.today.size}".takeIf { day.today.isNotEmpty() },
            "내일 ${day.tomorrow.size}".takeIf { day.tomorrow.isNotEmpty() },
            "오늘 마감 ${day.closing.size}".takeIf { day.closing.isNotEmpty() },
            "새 강의 $newCount".takeIf { newCount > 0 },
        )
        val style = NotificationCompat.InboxStyle()
        day.today.forEach { style.addLine("📌 ${Fmt.time(it.lectureAt)} ${it.title}") }
        day.tomorrow.forEach { style.addLine("🗓 내일 ${Fmt.time(it.lectureAt)} ${it.title}") }
        day.closing.forEach { style.addLine("⏰ ${Fmt.time(it.deadline)} 마감 ${it.title}") }
        fresh.take(5).forEach { style.addLine("🆕 ${line(it)}") }
        val text = (day.today + day.tomorrow + day.closing + fresh).firstOrNull()?.title.orEmpty()
        return post(context, ID_DIGEST, base(context, CH_DIGEST, "☀️ 오늘의 강의 — ${parts.joinToString(" · ")}", text, "today", 2).setStyle(style))
    }
}
