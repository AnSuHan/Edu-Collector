package com.glorygem.educollector.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.Badge
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.Message
import com.glorygem.educollector.ui.SearchField
import com.glorygem.educollector.ui.Tags
import com.glorygem.educollector.ui.openUrl

enum class EventTab(val label: String) { TODAY("오늘·내일"), OPEN("접수 중"), PAST("지난 강의") }

@Composable
fun EventsScreen(snap: Snapshot, interest: Interest, tab: EventTab, onTab: (EventTab) -> Unit, onCollect: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EventTab.entries.forEach { t -> FilterChip(selected = tab == t, onClick = { onTab(t) }, label = { Text(t.label) }) }
        }
        if (snap.lectures.isEmpty()) {
            if (snap.running || !snap.loaded) Message("강의를 모으는 중입니다…")
            else Message("아직 모은 강의가 없습니다.", actionLabel = "지금 수집", onAction = onCollect)
            return
        }
        if (tab == EventTab.TODAY) {
            TodayList(snap, interest)
            return
        }
        SearchField(query, { query = it }, "제목·주최·분야로 찾기")
        val list = remember(snap.lectures, tab, query, interest) {
            if (tab == EventTab.OPEN) Queries.open(snap.lectures, query, interest) else Queries.past(snap.lectures, query, interest)
        }
        if (list.isEmpty()) {
            Message(if (query.isBlank()) "강의가 없습니다" else "'$query' 에 맞는 강의가 없습니다")
            return
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("${list.size}개", style = MaterialTheme.typography.labelMedium) }
            items(list, key = { it.id }) { LectureCard(it, isNew = snap.isNew(it)) }
        }
    }
}

@Composable
private fun TodayList(snap: Snapshot, interest: Interest) {
    val day = remember(snap.lectures, interest) { Queries.day(snap.lectures, interest) }
    val fresh = remember(snap.lectures, snap.bootstrappedAt, interest) { Queries.open(snap.lectures, interest = interest).filter { snap.isNew(it) } }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        section("📌 오늘 강의", day.today, snap)
        section("🗓 내일 강의", day.tomorrow, snap)
        section("⏰ 오늘 신청 마감", day.closing, snap)
        section("🆕 새로 찾은 강의", fresh, snap)
        if (day.isEmpty && fresh.isEmpty()) {
            item { Message("오늘·내일 예정된 강의가 없습니다.\n'접수 중' 에서 다가오는 강의를 확인하세요.") }
        }
    }
}

private fun LazyListScope.section(title: String, list: List<Lecture>, snap: Snapshot) {
    if (list.isEmpty()) return
    item(key = "h-$title") { Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
    items(list, key = { "$title-${it.id}" }) { LectureCard(it, isNew = snap.isNew(it)) }
}

@Composable
fun LectureCard(e: Lecture, isNew: Boolean = false, actions: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth().clickable { context.openUrl(e.url) }) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isNew) Badge("NEW", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                e.sources.forEach {
                    Badge(Fmt.source(it), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
                val reg = e.reg
                when {
                    reg == null -> {}
                    reg.isDone -> Badge("신청함", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
                    reg.needsManual -> Badge("직접 신청 필요", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (e.host.isNotBlank()) Text(e.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Fmt.dateTime(e.lectureAt)?.let { Text("🎤 강의 $it", style = MaterialTheme.typography.bodyMedium) }
            Fmt.dateTime(e.deadline)?.let { due ->
                val d = Fmt.dDay(e.deadline)
                Text("📝 신청 마감 $due${d?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodyMedium)
            }
            Tags(e.tags.filterNot { it == "무료" || it == "온라인" }.distinct().take(6))
            actions?.invoke()
        }
    }
}
