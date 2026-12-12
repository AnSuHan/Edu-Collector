package com.glorygem.educollector.ui.screens

import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.BuildConfig
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.Banner
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.GroupDivider
import com.glorygem.educollector.ui.SettingRow
import com.glorygem.educollector.ui.SettingsGroup
import com.glorygem.educollector.ui.Tone
import com.glorygem.educollector.ui.VSpace
import com.glorygem.educollector.ui.openUrl
import com.glorygem.educollector.work.Notifier
import com.glorygem.educollector.work.Scheduler

private const val PRIVACY_URL = "https://github.com/AnSuHan/Edu-Collector/blob/main/docs/privacy.md"

@Composable
fun SettingsScreen(snap: Snapshot, prefs: Prefs, onCollect: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        if (!Notifier.canNotify(context)) {
            Banner(
                "알림이 꺼져 있어요. 새 강의와 아침 요약을 받으려면 알림을 켜 주세요.",
                Icons.Rounded.NotificationsOff,
                Tone.Danger,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                FilledTonalButton(onClick = {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                    }
                    context.startActivity(intent)
                }) { Text("알림 설정 열기") }
            }
        }

        val run = snap.lastRun
        SettingsGroup("수집", footer = "백그라운드 수집 시각은 배터리 절약 상태에 따라 조금 늦어질 수 있어요.") {
            SettingRow(
                when {
                    snap.running -> "지금 모으는 중…"
                    run == null -> "아직 모으지 않았어요"
                    else -> "마지막 수집 ${Fmt.ago(run.finishedAt)}"
                },
                icon = Icons.Rounded.Sync,
                description = run?.let {
                    "새 강의 ${it.newLectures}개" +
                        (if (it.registered + it.manual > 0) " · 자동 신청 ${it.registered} · 직접 신청 필요 ${it.manual}" else "") +
                        (if (it.errors.isNotEmpty()) "\n일부 출처를 읽지 못했어요: ${it.errors.joinToString(", ")}" else "")
                },
            ) { Button(onClick = onCollect, enabled = !snap.running) { Text("지금 수집") } }
            GroupDivider()
            SettingRow("자동 수집 주기", icon = Icons.Rounded.Schedule, description = "${prefs.intervalHours}시간마다 새 강의를 찾아요")
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Prefs.INTERVAL_CHOICES.forEach { h ->
                    FilterChip(
                        selected = prefs.intervalHours == h,
                        onClick = {
                            prefs.intervalHours = h
                            Scheduler.ensure(context, updateInterval = true)
                        },
                        label = { Text("${h}시간", maxLines = 1, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        SettingsGroup("출처", footer = "무료·온라인 강의 중 마이페이지의 관심 분야에 맞는 것만 모아요.") {
            Toggle("Dev-Event", "개발 행사 모음(GitHub)", Icons.Rounded.Code, prefs.devEvent) { prefs.devEvent = it }
            GroupDivider()
            Toggle("이벤터스", "event-us.kr", Icons.Rounded.Event, prefs.eventus) { prefs.eventus = it }
            GroupDivider()
            Toggle("온오프믹스", "onoffmix.com", Icons.Rounded.Storefront, prefs.onoffmix) { prefs.onoffmix = it }
        }

        SettingsGroup("알림") {
            Toggle("새 강의", "새로 찾은 강의를 바로 알려요", Icons.Rounded.NewReleases, prefs.notifyNew) { prefs.notifyNew = it }
            GroupDivider()
            Toggle("아침 요약", "매일 ${hhmm(prefs.digestMinute)} 오늘·내일 강의와 오늘 마감", Icons.Rounded.WbSunny, prefs.notifyDigest) {
                prefs.notifyDigest = it
                Scheduler.scheduleDigest(context, replace = true)
            }
            if (prefs.notifyDigest) {
                TextButton(
                    onClick = {
                        TimePickerDialog(context, { _, h, m ->
                            prefs.digestMinute = h * 60 + m
                            Scheduler.scheduleDigest(context, replace = true)
                        }, prefs.digestMinute / 60, prefs.digestMinute % 60, true).show()
                    },
                    modifier = Modifier.padding(start = 58.dp, bottom = 4.dp),
                ) { Text("요약 시각 바꾸기 · ${hhmm(prefs.digestMinute)}") }
            }
            GroupDivider()
            Toggle("새 다시보기", "새로 올라온 행사 영상", Icons.Rounded.OndemandVideo, prefs.notifyReplays) { prefs.notifyReplays = it }
            GroupDivider()
            Toggle("신청 결과", "자동 신청 완료·직접 신청이 필요한 강의", Icons.Rounded.HowToReg, prefs.notifyRegister) { prefs.notifyRegister = it }
        }

        SettingsGroup("정보") {
            SettingRow(
                "개인정보처리방침",
                icon = Icons.Rounded.Shield,
                description = "모은 내용과 내 정보는 이 기기에만 저장돼요",
                onClick = { context.openUrl(PRIVACY_URL) },
            ) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.outline) }
        }
        VSpace(8.dp)
        Text(
            "Edu-Collector ${BuildConfig.VERSION_NAME}\n서버 없이 이 기기에서 직접 모으고 알려요",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
    }
}

private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

@Composable
private fun Toggle(title: String, desc: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(title, icon = icon, description = desc, onClick = { onChange(!checked) }) {
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
