package com.glorygem.educollector.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.data.register.Registrar
import com.glorygem.educollector.ui.Banner
import com.glorygem.educollector.ui.EmptyState
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.LocalOpenInApp
import com.glorygem.educollector.ui.SegmentedTabs
import com.glorygem.educollector.ui.Tone
import com.glorygem.educollector.ui.theme.Amber
import kotlinx.coroutines.launch

enum class ApplyTab(val label: String) { TODO("미신청"), MANUAL("직접 신청"), DONE("신청함") }

/** 신청 현황: 미신청 / 직접 신청 필요 / 신청함. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplyScreen(snap: Snapshot, prefs: Prefs, tab: ApplyTab, onTab: (ApplyTab) -> Unit, onCollect: () -> Unit, onGoMy: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val busy by Registrar.busy.collectAsState()
    val interest = remember(prefs.includeIt, prefs.keywordsText) { prefs.interest }
    val todo = remember(snap.lectures, interest) { Queries.unregistered(snap.lectures, interest) }
    val manual = remember(snap.lectures) { Queries.manual(snap.lectures) }
    val done = remember(snap.lectures) { Queries.registered(snap.lectures) }
    val profileOk = prefs.profile.isComplete
    var confirmAll by remember { mutableStateOf(false) }

    val register: (List<String>?) -> Unit = { ids ->
        scope.launch {
            val c = Registrar.register(context, ids, max = ids?.size ?: 50, fromUser = true)
            val msg = c.error ?: listOfNotNull(
                "신청 완료 ${c.registered}건".takeIf { c.registered > 0 },
                "직접 신청 필요 ${c.manual}건".takeIf { c.manual > 0 },
                "실패 ${c.failed}건".takeIf { c.failed > 0 },
            ).joinToString(" · ").ifEmpty { "신청할 강의가 없습니다" }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    val mark: (String, String?) -> Unit = { id, status -> scope.launch { Registrar.mark(context, id, status) } }

    Column(Modifier.fillMaxSize()) {
        SegmentedTabs(
            listOf(ApplyTab.TODO.label to todo.size, ApplyTab.MANUAL.label to manual.size, ApplyTab.DONE.label to done.size),
            tab.ordinal,
            { onTab(ApplyTab.entries[it]) },
        )
        val list = when (tab) { ApplyTab.TODO -> todo; ApplyTab.MANUAL -> manual; ApplyTab.DONE -> done }
        PullToRefreshBox(isRefreshing = snap.running, onRefresh = onCollect, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!profileOk) item {
                    Banner(
                        "신청하려면 마이페이지에 이름·휴대폰·이메일을 등록하세요. 이 정보로 신청서를 채웁니다.",
                        Icons.Rounded.PersonOutline,
                        Tone.Warning,
                        Modifier.padding(top = 4.dp),
                    ) { FilledTonalButton(onClick = onGoMy) { Text("내 정보 등록") } }
                }
                when (tab) {
                    ApplyTab.TODO -> if (todo.isNotEmpty()) item {
                        Banner(
                            if (prefs.autoRegister) "자동 신청이 켜져 있어요. 수집할 때마다 새 강의에 신청합니다."
                            else "관심 분야의 신청 마감 전 강의예요. 자동 신청은 마이페이지에서 켤 수 있어요.",
                            if (prefs.autoRegister) Icons.Rounded.Bolt else Icons.Rounded.Info,
                            if (prefs.autoRegister) Tone.Success else Tone.Brand,
                            Modifier.padding(top = 4.dp),
                        ) {
                            if (profileOk) {
                                Button(onClick = { confirmAll = true }, enabled = busy.isEmpty()) { Text("모두 신청 (${todo.size}개)") }
                            }
                        }
                    }
                    ApplyTab.MANUAL -> if (manual.isNotEmpty()) item {
                        Banner(
                            "자동으로 신청하지 못한 강의예요. 신청 페이지에서 신청한 뒤 '완료 표시'를 눌러 주세요. " +
                                "마이페이지에 사이트 계정을 넣어 두면 로그인 칸이 자동으로 채워져요.",
                            Icons.Rounded.PanTool,
                            Tone.Warning,
                            Modifier.padding(top = 4.dp),
                        )
                    }
                    ApplyTab.DONE -> {}
                }
                if (list.isEmpty()) {
                    item {
                        when (tab) {
                            ApplyTab.TODO -> EmptyState(Icons.Rounded.Inbox, "신청할 강의가 없어요", body = "새 강의를 찾으면 여기에 보여 드려요.")
                            ApplyTab.MANUAL -> EmptyState(Icons.Rounded.TaskAlt, "직접 신청할 강의가 없어요", body = "자동으로 못 한 신청이 생기면 여기에 모여요.")
                            ApplyTab.DONE -> EmptyState(Icons.Rounded.CheckCircle, "아직 신청한 강의가 없어요", body = "신청이 끝난 강의가 여기에 모여요.")
                        }
                    }
                }
                items(list, key = { it.id }) { e ->
                    LectureCard(e, isNew = snap.isNew(e)) {
                        RegActions(e, tab, e.id in busy, profileOk, register, mark)
                    }
                }
            }
        }
    }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            icon = { Icon(Icons.Rounded.Bolt, null) },
            title = { Text("${todo.size}개 강의에 신청할까요?") },
            text = {
                Text(
                    "내 정보(${prefs.profile.name} · ${prefs.profile.phone} · ${prefs.profile.email})로 각 강의의 신청서(이벤터스·구글폼 등)를 채워 보냅니다. " +
                        "자동으로 할 수 없는 강의는 '직접 신청'으로 옮겨져요.",
                )
            },
            confirmButton = { Button(onClick = { confirmAll = false; register(null) }) { Text("신청하기") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun RegActions(
    e: Lecture,
    tab: ApplyTab,
    busy: Boolean,
    profileOk: Boolean,
    register: (List<String>?) -> Unit,
    mark: (String, String?) -> Unit,
) {
    val openInApp = LocalOpenInApp.current
    val reg = e.reg
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val status: Pair<String, Boolean>? = when {
            reg == null -> null
            reg.status == "registered" -> "자동 신청 완료 · ${Fmt.ago(reg.updatedAt)}" + (reg.reason?.let { " · $it" } ?: "") to false
            reg.status == "done" -> "직접 신청함" to false
            reg.needsManual -> (reg.reason ?: "직접 신청이 필요해요") to true
            reg.willRetry -> "지난 시도 실패 · 다시 시도 예정 (${reg.reason.orEmpty()})" to true
            else -> null
        }
        status?.let { (text, warn) ->
            Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (warn) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle, null, Modifier.size(16.dp),
                    tint = if (warn) Amber.accent else MaterialTheme.colorScheme.tertiary,
                )
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) {
                Row(Modifier.weight(1f).padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("신청하는 중…", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                when (tab) {
                    ApplyTab.TODO -> {
                        Button(onClick = { register(listOf(e.id)) }, enabled = profileOk, modifier = Modifier.weight(1f)) { Text("자동 신청") }
                        OutlinedButton(onClick = { openInApp(e.url, e.title) }, modifier = Modifier.weight(1f)) { Text("직접 신청") }
                    }
                    ApplyTab.MANUAL -> {
                        Button(onClick = { openInApp(reg?.applyUrl ?: e.url, e.title) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                            Text("  신청 페이지")
                        }
                        OutlinedButton(onClick = { mark(e.id, "done") }, modifier = Modifier.weight(1f)) { Text("완료 표시") }
                    }
                    ApplyTab.DONE -> {
                        if (reg?.confirmUrl != null) {
                            OutlinedButton(onClick = { openInApp(reg.confirmUrl, "신청 확인") }, modifier = Modifier.weight(1f)) { Text("신청 확인") }
                        } else Box(Modifier.weight(1f))
                    }
                }
            }
            Box {
                IconButton(onClick = { menu = true }, enabled = !busy) { Icon(Icons.Rounded.MoreVert, contentDescription = "더 보기") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    when (tab) {
                        ApplyTab.TODO -> {
                            DropdownMenuItem(text = { Text("이미 신청함") }, onClick = { menu = false; mark(e.id, "done") })
                            DropdownMenuItem(text = { Text("신청 안 함") }, onClick = { menu = false; mark(e.id, "skipped") })
                        }
                        ApplyTab.MANUAL -> {
                            DropdownMenuItem(text = { Text("자동 신청 다시 시도") }, enabled = profileOk, onClick = { menu = false; register(listOf(e.id)) })
                            DropdownMenuItem(text = { Text("신청 안 함") }, onClick = { menu = false; mark(e.id, "skipped") })
                        }
                        ApplyTab.DONE -> {
                            DropdownMenuItem(text = { Text("미신청으로 되돌리기") }, onClick = { menu = false; mark(e.id, null) })
                        }
                    }
                }
            }
        }
    }
}
