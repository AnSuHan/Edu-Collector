package com.glorygem.educollector.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Collector
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Replay
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.EmptyState
import com.glorygem.educollector.ui.IconBadge
import com.glorygem.educollector.ui.Loading
import com.glorygem.educollector.ui.Pill
import com.glorygem.educollector.ui.ScreenPadding
import com.glorygem.educollector.ui.SearchField
import com.glorygem.educollector.ui.Tags
import com.glorygem.educollector.ui.Tone
import com.glorygem.educollector.ui.openUrl
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplaysScreen(snap: Snapshot, onCollect: () -> Unit) {
    var openSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    val opened = openSlug?.let { slug -> snap.replays.firstOrNull { it.slug == slug } }
    if (opened != null) {
        BackHandler { openSlug = null }
        ReplayDetail(opened, onBack = { openSlug = null })
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (snap.replays.isNotEmpty()) SearchField(query, { query = it }, "행사명·주최·분야로 찾기")
        PullToRefreshBox(isRefreshing = snap.running, onRefresh = onCollect, modifier = Modifier.fillMaxSize()) {
            val list = remember(snap.replays, query) { Queries.replays(snap.replays, query) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    snap.replays.isEmpty() -> item {
                        EmptyState(
                            Icons.Rounded.VideoLibrary,
                            if (snap.running || !snap.loaded) "다시보기를 모으는 중입니다" else "아직 모은 다시보기가 없어요",
                            body = "개발 행사의 발표 영상을 모아 보여 드려요.",
                        )
                    }
                    list.isEmpty() -> item { EmptyState(Icons.Rounded.SearchOff, "'$query' 에 맞는 행사가 없어요", body = "다른 말로 찾아보세요.") }
                    else -> {
                        item {
                            Text(
                                "행사 ${list.size}개",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                            )
                        }
                        items(list, key = { it.slug }) { r -> ReplayCard(r) { openSlug = r.slug } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplayCard(r: Replay, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(Icons.Rounded.OndemandVideo, Tone.Brand, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                meta(r).takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                    if (r.sessionCount > 0) Pill("영상 ${r.sessionCount}개", Tone.Brand, Icons.Rounded.PlayArrow)
                    if (r.year > 0) Pill("${r.year}", Tone.Neutral)
                }
                Tags(r.tags.take(4), Modifier.padding(top = 2.dp))
            }
        }
    }
}

private fun meta(r: Replay) = listOfNotNull(r.host.takeIf(String::isNotBlank), r.date.takeIf(String::isNotBlank)).joinToString(" · ")

@Composable
private fun ReplayDetail(r: Replay, onBack: () -> Unit) {
    val context = LocalContext.current
    var error by remember(r.slug) { mutableStateOf<String?>(null) }
    var retry by remember(r.slug) { mutableIntStateOf(0) }
    val needsLoad = r.hasSessionFile && r.sessions.isEmpty()
    LaunchedEffect(r.slug, retry) {
        if (!needsLoad) return@LaunchedEffect
        error = null
        try {
            Collector.loadSessions(context, r.slug) // 저장소에 들어가면 화면이 저절로 갱신된다
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "세션 목록을 받지 못했습니다. 인터넷 연결을 확인하세요."
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 4.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "뒤로") }
            }
        }
        item {
            Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(r.title, style = MaterialTheme.typography.headlineSmall)
                meta(r).takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Tags(r.tags)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.playlists.forEach { p ->
                        AssistChip(
                            onClick = { context.openUrl(p.url) },
                            label = { Text(p.label) },
                            leadingIcon = { Icon(Icons.Rounded.PlayCircle, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                    r.pageUrl?.let {
                        AssistChip(
                            onClick = { context.openUrl(it) },
                            label = { Text("행사 페이지") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(AssistChipDefaults.IconSize)) },
                        )
                    }
                }
            }
        }
        when {
            r.sessions.isNotEmpty() -> {
                item {
                    Text(
                        "세션 ${r.sessions.size}개",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 20.dp, bottom = 6.dp),
                    )
                }
                itemsIndexed(r.sessions) { i, s ->
                    Surface(
                        onClick = { context.openUrl(s.url) },
                        enabled = s.url != null,
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) { Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val m = listOf(s.speakers, s.track, s.duration).filter(String::isNotBlank)
                                if (m.isNotEmpty()) {
                                    Text(m.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (s.url != null) Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            error != null -> item { EmptyState(Icons.Rounded.CloudOff, "불러오지 못했어요", body = error, actionLabel = "다시 시도", onAction = { retry++ }) }
            needsLoad -> item { Loading() }
            else -> item {
                EmptyState(Icons.Rounded.VideoLibrary, "세션 목록이 없어요", body = "위의 재생목록이나 행사 페이지에서 영상을 볼 수 있어요.")
            }
        }
    }
}
