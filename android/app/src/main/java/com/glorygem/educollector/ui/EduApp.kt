package com.glorygem.educollector.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.size
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.ui.screens.OnboardingScreen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Repo
import com.glorygem.educollector.ui.screens.ApplyScreen
import com.glorygem.educollector.ui.screens.ApplyTab
import com.glorygem.educollector.ui.screens.EventTab
import com.glorygem.educollector.ui.screens.EventsScreen
import com.glorygem.educollector.ui.screens.MyPageScreen
import com.glorygem.educollector.ui.screens.ReplaysScreen
import com.glorygem.educollector.ui.screens.SettingsScreen
import com.glorygem.educollector.work.Scheduler

enum class Tab(val label: String, val title: String, val icon: ImageVector, val iconOff: ImageVector) {
    EVENTS("강의", "무료 강의", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    APPLY("신청", "신청 현황", Icons.Rounded.TaskAlt, Icons.Outlined.TaskAlt),
    REPLAYS("다시보기", "다시보기", Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle),
    MY("마이", "마이페이지", Icons.Rounded.Person, Icons.Outlined.Person),
    SETTINGS("설정", "설정", Icons.Rounded.Settings, Icons.Outlined.Settings),
}

/** 알림을 눌러 열었을 때 보여 줄 화면(Notifier.EXTRA_TAB). */
data class StartTarget(val tab: Tab, val eventTab: EventTab = EventTab.TODAY, val applyTab: ApplyTab? = null)

fun startTargetOf(extra: String?): StartTarget? = when (extra) {
    "today" -> StartTarget(Tab.EVENTS, EventTab.TODAY)
    "open" -> StartTarget(Tab.EVENTS, EventTab.OPEN)
    "replays" -> StartTarget(Tab.REPLAYS)
    "apply_manual" -> StartTarget(Tab.APPLY, applyTab = ApplyTab.MANUAL)
    "apply_done" -> StartTarget(Tab.APPLY, applyTab = ApplyTab.DONE)
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EduApp(start: StartTarget?, onStartConsumed: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.get(context) }
    val snap by Repo.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.EVENTS) }
    var eventTab by rememberSaveable { mutableStateOf(EventTab.TODAY) }
    var applyTab by rememberSaveable { mutableStateOf(ApplyTab.TODO) }
    var browser by remember { mutableStateOf<BrowserRequest?>(null) }
    val interest = remember(prefs.includeIt, prefs.keywordsText) { prefs.interest }
    val collect = { Scheduler.collectNow(context) }

    LaunchedEffect(start) {
        if (start != null) {
            tab = start.tab
            eventTab = start.eventTab
            start.applyTab?.let { applyTab = it }
            onStartConsumed()
        }
    }

    // 저장소를 읽고, 처음이거나 마지막 수집이 오래됐으면 바로 수집.
    LaunchedEffect(Unit) {
        Repo.init(context)
        val last = Repo.state.value.lastRun?.finishedAt ?: 0
        if (System.currentTimeMillis() - last > prefs.intervalHours * 3_600_000L) collect()
    }

    // Android 13+: 알림 권한은 첫 실행 안내의 '시작하기'에서 한 번 묻는다.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val askPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.askedNotificationPermission) {
            prefs.askedNotificationPermission = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    if (!prefs.onboarded) {
        OnboardingScreen(onStart = {
            prefs.onboarded = true
            askPermission()
        })
        return
    }
    val manualCount = remember(snap.lectures) { Queries.manual(snap.lectures).size }

    CompositionLocalProvider(LocalOpenInApp provides { url, title -> browser = BrowserRequest(url, title) }) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(tab.title, style = MaterialTheme.typography.titleLarge)
                        val sub = when {
                            snap.running -> "새 강의를 찾는 중…"
                            else -> snap.lastRun?.let { "마지막 수집 ${Fmt.ago(it.finishedAt)}" + if (it.errors.isNotEmpty()) " · 일부 출처 실패" else "" }
                        }
                        if (sub != null && tab != Tab.MY && tab != Tab.SETTINGS) {
                            Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (tab != Tab.SETTINGS && tab != Tab.MY) {
                        if (snap.running) {
                            CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = collect) { Icon(Icons.Rounded.Refresh, contentDescription = "지금 수집") }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    val selected = tab == t
                    NavigationBarItem(
                        selected = selected,
                        onClick = { tab = t },
                        icon = {
                            BadgedBox(badge = { if (t == Tab.APPLY && manualCount > 0) Badge { Text("$manualCount") } }) {
                                Icon(if (selected) t.icon else t.iconOff, contentDescription = null)
                            }
                        },
                        label = { Text(t.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.EVENTS -> EventsScreen(snap, interest, eventTab, { eventTab = it }, collect)
                Tab.APPLY -> ApplyScreen(snap, prefs, applyTab, { applyTab = it }, collect) { tab = Tab.MY }
                Tab.REPLAYS -> ReplaysScreen(snap, collect)
                Tab.MY -> MyPageScreen(snap, prefs, collect)
                Tab.SETTINGS -> SettingsScreen(snap, prefs, collect)
            }
        }
    }
    browser?.let { BrowserDialog(it) { browser = null } }
    }
}
