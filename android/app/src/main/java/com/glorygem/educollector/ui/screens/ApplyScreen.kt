package com.glorygem.educollector.ui.screens

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.data.register.Registrar
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.LocalOpenInApp
import com.glorygem.educollector.ui.Message
import kotlinx.coroutines.launch

enum class ApplyTab(val label: String) { TODO("미신청"), MANUAL("직접 신청 필요"), DONE("신청함") }

/** 신청 현황: 미신청 / 직접 신청 필요 / 신청함. */
@Composable
fun ApplyScreen(snap: Snapshot, prefs: Prefs, tab: ApplyTab, onTab: (ApplyTab) -> Unit, onGoMy: () -> Unit) {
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
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ApplyTab.entries.forEach { t ->
                val n = when (t) { ApplyTab.TODO -> todo.size; ApplyTab.MANUAL -> manual.size; ApplyTab.DONE -> done.size }
                FilterChip(selected = tab == t, onClick = { onTab(t) }, label = { Text("${t.label} $n") })
            }
        }
        val list = when (tab) { ApplyTab.TODO -> todo; ApplyTab.MANUAL -> manual; ApplyTab.DONE -> done }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!profileOk) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("자동 신청하려면 마이페이지에서 이름·휴대폰·이메일을 등록하세요.", color = MaterialTheme.colorScheme.onErrorContainer)
                        Button(onClick = onGoMy) { Text("마이페이지로") }
                    }
                }
            }
            when (tab) {
                ApplyTab.TODO -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "관심 분야의 신청 마감 전 강의입니다." +
                                if (prefs.autoRegister) " 수집할 때마다 자동으로 신청합니다." else " 자동 신청은 마이페이지에서 켤 수 있습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (profileOk && todo.isNotEmpty()) {
                            Button(onClick = { confirmAll = true }, enabled = busy.isEmpty()) { Text("모두 신청 (${todo.size}개)") }
                        }
                    }
                }
                ApplyTab.MANUAL -> item {
                    Text(
                        "자동으로 신청하지 못한 강의입니다. '신청 페이지 열기'로 앱 안에서 신청한 뒤 '신청 완료로 표시'를 누르세요. " +
                            "이벤터스·온오프믹스는 마이페이지에서 계정을 넣어 두면 로그인 칸이 자동으로 채워집니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ApplyTab.DONE -> {}
            }
            if (list.isEmpty()) {
                item {
                    Message(
                        when (tab) {
                            ApplyTab.TODO -> "신청할 강의가 없습니다."
                            ApplyTab.MANUAL -> "직접 신청할 강의가 없습니다."
                            ApplyTab.DONE -> "아직 신청한 강의가 없습니다."
                        },
                    )
                }
            }
            items(list, key = { it.id }) { e ->
                LectureCard(e, isNew = snap.isNew(e)) {
                    RegActions(e, tab, e.id in busy, profileOk, register, mark)
                }
            }
        }
    }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("모두 신청할까요?") },
            text = {
                Text(
                    "강의 ${todo.size}개에 마이페이지의 내 정보(${prefs.profile.name}, ${prefs.profile.phone}, ${prefs.profile.email})로 신청합니다. " +
                        "각 신청서(이벤터스·구글폼 등)로 이 정보가 전달됩니다. 자동으로 할 수 없는 강의는 '직접 신청 필요'로 옮겨집니다.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmAll = false; register(null) }) { Text("신청") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("취소") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val status = when {
            reg == null -> null
            reg.status == "registered" -> "✅ 자동 신청 완료 ${Fmt.ago(reg.updatedAt)}" + (reg.reason?.let { " · $it" } ?: "")
            reg.status == "done" -> "✅ 직접 신청함"
            reg.needsManual -> "✋ ${reg.reason ?: "직접 신청 필요"}"
            reg.willRetry -> "⚠️ 지난 시도 실패(다시 시도 예정): ${reg.reason.orEmpty()}"
            else -> null
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("신청 중…", style = MaterialTheme.typography.bodySmall)
            }
        } else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when (tab) {
                ApplyTab.TODO -> {
                    Button(onClick = { register(listOf(e.id)) }, enabled = profileOk) { Text("자동 신청") }
                    OutlinedButton(onClick = { openInApp(e.url, e.title) }) { Text("직접 신청") }
                    TextButton(onClick = { mark(e.id, "done") }) { Text("이미 신청함") }
                    TextButton(onClick = { mark(e.id, "skipped") }) { Text("신청 안 함") }
                }
                ApplyTab.MANUAL -> {
                    Button(onClick = { openInApp(reg?.applyUrl ?: e.url, e.title) }) { Text("신청 페이지 열기") }
                    OutlinedButton(onClick = { mark(e.id, "done") }) { Text("신청 완료로 표시") }
                    TextButton(onClick = { register(listOf(e.id)) }, enabled = profileOk) { Text("다시 시도") }
                    TextButton(onClick = { mark(e.id, "skipped") }) { Text("신청 안 함") }
                }
                ApplyTab.DONE -> {
                    reg?.confirmUrl?.let { url -> OutlinedButton(onClick = { openInApp(url, "신청 확인") }) { Text("신청 확인") } }
                    TextButton(onClick = { mark(e.id, null) }) { Text("미신청으로 되돌리기") }
                }
            }
        }
    }
}
