package com.glorygem.educollector.data

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

val KST: ZoneId = ZoneId.of("Asia/Seoul")
const val HOUR_MS = 3_600_000L
const val DAY_MS = 86_400_000L

/** ISO 날짜·시각 문자열 → epoch ms. 시간대가 없으면 한국 시간으로 본다. */
fun parseIso(s: String?): Long? {
    if (s.isNullOrBlank()) return null
    val t = s.trim()
    runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
    runCatching { return Instant.parse(t).toEpochMilli() }
    runCatching { return LocalDateTime.parse(t).atZone(KST).toInstant().toEpochMilli() }
    runCatching { return LocalDate.parse(t).atStartOfDay(KST).toInstant().toEpochMilli() }
    return null
}

/** 한국 시간 y-mo-d hh:mm → epoch ms. 24:00 같은 값도 다음 날로 넘겨 받는다. 잘못된 날짜면 null. */
fun kst(y: Int, mo: Int, d: Int, hh: Int = 0, mm: Int = 0): Long? = runCatching {
    LocalDate.of(y, mo, d).atStartOfDay(KST).plusHours(hh.toLong()).plusMinutes(mm.toLong()).toInstant().toEpochMilli()
}.getOrNull()

/** 한국 시간 기준 날짜. */
fun kstDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(KST).toLocalDate()

fun shortHash(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)
