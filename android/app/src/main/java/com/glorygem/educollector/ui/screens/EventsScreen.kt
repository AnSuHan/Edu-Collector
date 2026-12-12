package com.glorygem.educollector.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Interest
import com.glorygem.educollector.data.Lecture
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.EmptyState
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.Pill
import com.glorygem.educollector.ui.ScreenPadding
import com.glorygem.educollector.ui.SearchField
import com.glorygem.educollector.ui.SectionHeader
import com.glorygem.educollector.ui.SegmentedTabs
import com.glorygem.educollector.ui.Tags
import com.glorygem.educollector.ui.Tone
import com.glorygem.educollector.ui.openUrl
import com.glorygem.educollector.ui.theme.Amber

enum class EventTab(val label: String) { TODAY("오늘·내일"), OPEN("접수 중"), PAST("지난 강의") }

/** 목록 공통 여백. */
val ListPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 4.dp, bottom = 24.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(snap: Snapshot, interest: Interest, tab: EventTab, onTab: (EventTab) -> Unit, onCollect: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        SegmentedTabs(EventTab.entries.map { it.label to null }, tab.ordinal, { onTab(EventTab.entries[it]) })
        if (tab != EventTab.TODAY && snap.lectures.isNotEmpty()) SearchField(query, { query = it }, "제목·주최·분야로 찾기")
        PullToRefreshBox(isRefreshing = snap.running, onRefresh = onCollect, modifier = Modifier.fillMaxSize()) {
            when {
                snap.lectures.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        if (!snap.loaded || snap.running) {
                            EmptyState(Icons.Rounded.AutoAwesome, "강의를 모으는 중입니다", body = "처음에는 1분쯤 걸려요.")
                        } else {
                            EmptyState(
                                Icons.Rounded.EventBusy, "아직 모은 강의가 없습니다",
                                body = "아래로 당기거나 버튼을 눌러 지금 모아 보세요.", actionLabel = "지금 수집", onAction = onCollect,
                            )
                        }
                    }
                }
                tab == EventTab.TODAY -> TodayList(snap, interest, onOpenAll = { onTab(EventTab.OPEN) })
                else -> {
                    val list = remember(snap.lectures, tab, query, interest) {
                        if (tab == EventTab.OPEN) Queries.open(snap.lectures, query, interest) else Queries.past(snap.lectures, query, interest)
                    }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (list.isEmpty()) {
                            item {
                                EmptyState(
                                    Icons.Rounded.SearchOff,
                                    if (query.isBlank()) "강의가 없습니다" else "'$query' 에 맞는 강의가 없습니다",
                                    body = if (query.isBlank()) null else "다른 말로 찾아보세요.",
                                )
                            }
                        } else {
                            item {
                                Text(
                                    if (tab == EventTab.OPEN) "신청 마감이 가까운 순 · ${list.size}개" else "최근 순 · ${list.size}개",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                                )
                            }
                            items(list, key = { it.id }) { LectureCard(it, isNew = snap.isNew(it), past = tab == EventTab.PAST) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayList(snap: Snapshot, interest: Interest, onOpenAll: () -> Unit) {
    val day = remember(snap.lectures, interest) { Queries.day(snap.lectures, interest) }
    val open = remember(snap.lectures, interest) { Queries.open(snap.lectures, interest = interest) }
    val fresh = remember(open, snap.bootstrappedAt) { open.filter { snap.isNew(it) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { TodayHero(day.today.size, day.tomorrow.size, day.closing.size, fresh.size) }
        section("오늘 강의", Icons.Rounded.Today, day.today, snap)
        section("내일 강의", Icons.Rounded.WbSunny, day.tomorrow, snap)
        section("오늘 신청 마감", Icons.Rounded.HourglassBottom, day.closing, snap)
        section("새로 찾은 강의", Icons.Rounded.AutoAwesome, fresh, snap)
        if (day.isEmpty && fresh.isEmpty()) {
            item {
                EmptyState(
                    Icons.Rounded.EventAvailable, "오늘·내일은 예정된 강의가 없어요",
                    body = "접수 중인 강의 ${open.size}개를 둘러보세요.", actionLabel = "접수 중 보기", onAction = onOpenAll,
                )
            }
        }
    }
}

/** 오늘 요약: 파란 카드에 오늘·내일·마감·새 강의 수. */
@Composable
private fun TodayHero(today: Int, tomorrow: Int, closing: Int, fresh: Int) {
    val scheme = MaterialTheme.colorScheme
    val headline = when {
        today > 0 -> "오늘 강의 ${today}개가 있어요"
        closing > 0 -> "오늘 신청이 마감되는 강의가 있어요"
        tomorrow > 0 -> "내일 강의 ${tomorrow}개가 있어요"
        fresh > 0 -> "새로 찾은 강의 ${fresh}개가 있어요"
        else -> "오늘은 조용한 하루예요"
    }
    val end = scheme.primary.copy(alpha = 0.75f).compositeOver(scheme.tertiary)
    Box(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(scheme.primary, end)))
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(headline, style = MaterialTheme.typography.titleLarge, color = scheme.onPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStat("오늘", today, Modifier.weight(1f))
                HeroStat("내일", tomorrow, Modifier.weight(1f))
                HeroStat("오늘 마감", closing, Modifier.weight(1f))
                HeroStat("새 강의", fresh, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Int, modifier: Modifier) {
    val on = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(on.copy(alpha = 0.14f)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("$value", style = MaterialTheme.typography.headlineSmall, color = on)
        Text(label, style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.85f), maxLines = 1)
    }
}

private fun LazyListScope.section(title: String, icon: ImageVector, list: List<Lecture>, snap: Snapshot) {
    if (list.isEmpty()) return
    item(key = "h-$title") { SectionHeader(title, list.size, icon) }
    items(list, key = { "$title-${it.id}" }) { LectureCard(it, isNew = snap.isNew(it)) }
}

/**
 * 강의 카드: 왼쪽 달력 칸(강의 날짜) · 출처 · 제목 · 주최 · 시간·마감·신청 상태 · 분야.
 * actions 가 있으면 카드 아래에 구분선과 함께 붙인다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LectureCard(e: Lecture, isNew: Boolean = false, past: Boolean = false, actions: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = { context.openUrl(e.url) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
    ) {
        Column {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DateTile(e.lectureAt ?: e.deadline, dim = past)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            e.sources.joinToString(" · ") { Fmt.source(it) },
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isNew) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Amber.accent))
                            Text("NEW", style = MaterialTheme.typography.labelSmall, color = Amber.accent)
                        }
                    }
                    Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (e.host.isNotBlank()) {
                        Text(e.host, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        e.lectureAt?.let { Pill(Fmt.time(it), Tone.Neutral, Icons.Rounded.AccessTime) }
                        if (!past) DeadlinePill(e)
                        RegPill(e)
                    }
                    Tags(e.tags.filterNot { it == "무료" || it == "온라인" }.distinct().take(4), Modifier.padding(top = 2.dp))
                }
            }
            if (actions != null) {
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { actions() }
            }
        }
    }
}

@Composable
private fun DeadlinePill(e: Lecture) {
    val due = e.deadline ?: return
    if (due == e.lectureAt) return // 마감을 따로 모르면 강의 시각과 같다 — 두 번 쓰지 않는다
    val left = Fmt.daysLeft(due) ?: return
    val tone = when {
        left < 0 -> Tone.Neutral
        left <= 1 -> Tone.Danger
        left <= 3 -> Tone.Warning
        else -> Tone.Neutral
    }
    val text = when {
        left < 0 -> "신청 마감됨"
        left == 0L -> "오늘 ${Fmt.time(due)} 마감"
        else -> "${Fmt.dateTime(due)?.substringBefore(' ')} 마감 · D-$left"
    }
    Pill(text, tone, Icons.Rounded.EditCalendar)
}

@Composable
private fun RegPill(e: Lecture) {
    val reg = e.reg ?: return
    when {
        reg.isDone -> Pill("신청함", Tone.Success, Icons.Rounded.CheckCircle)
        reg.needsManual -> Pill("직접 신청 필요", Tone.Warning, Icons.Rounded.PanTool)
    }
}

/** 달력 칸: 12월 / 15 / 월. 날짜를 모르면 '일정 미정'. */
@Composable
private fun DateTile(ms: Long?, dim: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (dim) scheme.surfaceContainerHigh else scheme.primaryContainer
    val fg = if (dim) scheme.onSurfaceVariant else scheme.onPrimaryContainer
    Column(
        Modifier.width(52.dp).clip(RoundedCornerShape(14.dp)).background(bg).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (ms == null) {
            Text("일정", style = MaterialTheme.typography.labelSmall, color = fg)
            Text("미정", style = MaterialTheme.typography.labelMedium, color = fg)
        } else {
            val (m, d, w) = Fmt.calendar(ms)
            Text(m, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
            Text(d, style = MaterialTheme.typography.titleLarge, color = fg)
            Text(w, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
        }
    }
}
