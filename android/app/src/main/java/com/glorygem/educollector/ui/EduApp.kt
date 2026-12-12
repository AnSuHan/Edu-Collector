package com.glorygem.educollector.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import com.glorygem.educollector.ui.screens.EventTab
import com.glorygem.educollector.ui.screens.EventsScreen
import com.glorygem.educollector.ui.screens.ReplaysScreen
import com.glorygem.educollector.ui.screens.SettingsScreen
import com.glorygem.educollector.work.Scheduler

enum class Tab(val label: String, val title: String, val icon: ImageVector) {
    EVENTS("강의", "무료 온라인 강의", Icons.Default.DateRange),
    REPLAYS("다시보기", "다시보기", Icons.Default.PlayArrow),
    SETTINGS("설정", "설정", Icons.Default.Settings),
}

/** 알림을 눌러 열었을 때 보여 줄 화면(Notifier.EXTRA_TAB). */
data class StartTarget(val tab: Tab, val eventTab: EventTab)

fun startTargetOf(extra: String?): StartTarget? = when (extra) {
    "today" -> StartTarget(Tab.EVENTS, EventTab.TODAY)
    "open" -> StartTarget(Tab.EVENTS, EventTab.OPEN)
    "replays" -> StartTarget(Tab.REPLAYS, EventTab.TODAY)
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
    val collect = { Scheduler.collectNow(context) }

    LaunchedEffect(start) {
        if (start != null) {
            tab = start.tab
            eventTab = start.eventTab
            onStartConsumed()
        }
    }

    // 저장소를 읽고, 처음이거나 마지막 수집이 오래됐으면 바로 수집.
    LaunchedEffect(Unit) {
        Repo.init(context)
        val last = Repo.state.value.lastRun?.finishedAt ?: 0
        if (System.currentTimeMillis() - last > prefs.intervalHours * 3_600_000L) collect()
    }

    // Android 13+: 처음 한 번 알림 권한을 묻는다.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !prefs.askedNotificationPermission) {
            prefs.askedNotificationPermission = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(tab.title) },
                    actions = {
                        if (tab != Tab.SETTINGS) {
                            IconButton(onClick = collect, enabled = !snap.running) {
                                Icon(Icons.Default.Refresh, contentDescription = "지금 수집")
                            }
                        }
                    },
                )
                if (snap.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                else snap.lastRun?.let {
                    Text(
                        "마지막 수집 ${Fmt.ago(it.finishedAt)}" + if (it.errors.isNotEmpty()) " · 일부 출처 실패" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.EVENTS -> EventsScreen(snap, eventTab, { eventTab = it }, collect)
                Tab.REPLAYS -> ReplaysScreen(snap)
                Tab.SETTINGS -> SettingsScreen(snap, prefs, collect)
            }
        }
    }
}
