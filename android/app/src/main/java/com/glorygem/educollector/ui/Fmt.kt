package com.glorygem.educollector.ui

import com.glorygem.educollector.data.KST
import com.glorygem.educollector.data.kstDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** 날짜 표기. 강의는 모두 한국 시간 기준. */
object Fmt {
    private val DATE_TIME = DateTimeFormatter.ofPattern("M/d(E) HH:mm", Locale.KOREAN)
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)

    /** "12/12(토) 20:00" */
    fun dateTime(ms: Long?): String? = ms?.let { Instant.ofEpochMilli(it).atZone(KST).format(DATE_TIME) }

    private val MONTH = DateTimeFormatter.ofPattern("M월", Locale.KOREAN)
    private val DAY = DateTimeFormatter.ofPattern("d", Locale.KOREAN)
    private val WEEKDAY = DateTimeFormatter.ofPattern("E", Locale.KOREAN)

    /** 달력 칸 표시용: ("12월", "15", "월"). */
    fun calendar(ms: Long): Triple<String, String, String> = Instant.ofEpochMilli(ms).atZone(KST).let {
        Triple(it.format(MONTH), it.format(DAY), it.format(WEEKDAY))
    }

    /** 마감까지 남은 날 수(오늘 0). 지났으면 음수, 없으면 null. */
    fun daysLeft(ms: Long?, now: Long = System.currentTimeMillis()): Long? = ms?.let {
        if (it < now) -1 else ChronoUnit.DAYS.between(kstDate(now), kstDate(it))
    }

    /** "20:00" */
    fun time(ms: Long?): String = ms?.let { Instant.ofEpochMilli(it).atZone(KST).format(TIME) } ?: ""

    /** 마감까지 남은 날: 오늘 / D-3. 지났으면 "마감". */
    fun dDay(ms: Long?, now: Long = System.currentTimeMillis()): String? {
        ms ?: return null
        if (ms < now) return "마감"
        val days = ChronoUnit.DAYS.between(kstDate(now), kstDate(ms))
        return if (days == 0L) "오늘" else "D-$days"
    }

    /** "3분 전" / "2시간 전" / "12/11(목) 07:00" */
    fun ago(ms: Long?, now: Long = System.currentTimeMillis()): String {
        ms ?: return "아직 없음"
        val min = (now - ms) / 60_000
        return when {
            min < 1 -> "방금"
            min < 60 -> "${min}분 전"
            min < 24 * 60 -> "${min / 60}시간 전"
            else -> dateTime(ms) ?: ""
        }
    }

    fun source(key: String) = when (key) {
        "dev-event" -> "Dev-Event"
        "eventus" -> "이벤터스"
        "onoffmix" -> "온오프믹스"
        else -> key
    }
}
