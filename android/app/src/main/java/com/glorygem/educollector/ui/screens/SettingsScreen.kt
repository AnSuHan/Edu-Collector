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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.BuildConfig
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.work.Notifier
import com.glorygem.educollector.work.Scheduler

@Composable
fun SettingsScreen(snap: Snapshot, prefs: Prefs, onCollect: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section("수집")
        val run = snap.lastRun
        Text(
            when {
                snap.running -> "지금 수집 중입니다…"
                run == null -> "아직 수집하지 않았습니다."
                else -> "마지막 수집: ${Fmt.ago(run.finishedAt)} · 새 강의 ${run.newLectures}개" +
                    (if (run.registered + run.manual > 0) " · 자동 신청 ${run.registered}개, 직접 신청 필요 ${run.manual}개" else "") +
                    (if (run.errors.isNotEmpty()) "\n⚠️ ${run.errors.joinToString("\n⚠️ ")}" else "")
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Button(onClick = onCollect, enabled = !snap.running, modifier = Modifier.padding(16.dp, 8.dp)) { Text("지금 수집") }
        Text("백그라운드 수집 주기", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
        Row(Modifier.padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Prefs.INTERVAL_CHOICES.forEach { h ->
                FilterChip(
                    selected = prefs.intervalHours == h,
                    onClick = {
                        prefs.intervalHours = h
                        Scheduler.ensure(context, updateInterval = true)
                    },
                    label = { Text("${h}시간") },
                )
            }
        }
        Toggle("Dev-Event", "개발 행사 모음(GitHub)", prefs.devEvent) { prefs.devEvent = it }
        Toggle("이벤터스", "무료·온라인 행사(관심 분야)", prefs.eventus) { prefs.eventus = it }
        Toggle("온오프믹스", "무료·온라인 행사(관심 분야)", prefs.onoffmix) { prefs.onoffmix = it }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("알림")
        if (!Notifier.canNotify(context)) {
            Text("알림이 꺼져 있습니다. 새 강의 알림을 받으려면 켜 주세요.", color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp))
            OutlinedButton(
                onClick = {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                    }
                    context.startActivity(intent)
                },
                modifier = Modifier.padding(16.dp, 4.dp),
            ) { Text("알림 설정 열기") }
        }
        Toggle("새 강의 알림", "수집할 때 새로 찾은 강의를 바로 알림", prefs.notifyNew) { prefs.notifyNew = it }
        Toggle("아침 요약", "매일 ${hhmm(prefs.digestMinute)} 오늘·내일 강의와 오늘 마감", prefs.notifyDigest) {
            prefs.notifyDigest = it
            Scheduler.scheduleDigest(context, replace = true)
        }
        if (prefs.notifyDigest) {
            OutlinedButton(
                onClick = {
                    TimePickerDialog(context, { _, h, m ->
                        prefs.digestMinute = h * 60 + m
                        Scheduler.scheduleDigest(context, replace = true)
                    }, prefs.digestMinute / 60, prefs.digestMinute % 60, true).show()
                },
                modifier = Modifier.padding(16.dp, 4.dp),
            ) { Text("요약 시각 바꾸기 (${hhmm(prefs.digestMinute)})") }
        }
        Toggle("새 다시보기 알림", "새로 올라온 행사 영상", prefs.notifyReplays) { prefs.notifyReplays = it }
        Toggle("신청 결과 알림", "자동 신청 완료·직접 신청이 필요한 강의", prefs.notifyRegister) { prefs.notifyRegister = it }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("정보")
        Text(
            "서버 없이 이 기기에서 직접 Dev-Event·이벤터스·온오프믹스·Dev-Event-Replay 를 읽어 모읍니다. " +
                "모은 내용과 마이페이지 정보는 이 기기에만 저장되며, 내 정보는 신청할 때 그 행사 신청서로만 보내집니다.\n" +
                "백그라운드 수집 시각은 배터리 절약 상태에 따라 조금 늦어질 수 있습니다.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text("버전 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(16.dp))
    }
}

private fun hhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp))
}

@Composable
private fun Toggle(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(desc) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.fillMaxWidth(),
    )
}
