package com.glorygem.educollector.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Collector
import com.glorygem.educollector.data.Queries
import com.glorygem.educollector.data.Replay
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.ui.Loading
import com.glorygem.educollector.ui.Message
import com.glorygem.educollector.ui.SearchField
import com.glorygem.educollector.ui.Tags
import com.glorygem.educollector.ui.openUrl
import kotlinx.coroutines.CancellationException

@Composable
fun ReplaysScreen(snap: Snapshot) {
    var openSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    val opened = openSlug?.let { slug -> snap.replays.firstOrNull { it.slug == slug } }
    if (opened != null) {
        BackHandler { openSlug = null }
        ReplayDetail(opened, onBack = { openSlug = null })
        return
    }

    Column(Modifier.fillMaxSize()) {
        if (snap.replays.isEmpty()) {
            Message(if (snap.running || !snap.loaded) "다시보기를 모으는 중입니다…" else "아직 모은 다시보기가 없습니다")
            return
        }
        SearchField(query, { query = it }, "행사명·주최·분야로 찾기")
        val list = remember(snap.replays, query) { Queries.replays(snap.replays, query) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.slug }) { r -> ReplayCard(r) { openSlug = r.slug } }
        }
    }
}

@Composable
private fun ReplayCard(r: Replay, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(meta(r), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Tags(r.tags)
        }
    }
}

private fun meta(r: Replay) = listOfNotNull(
    r.host.takeIf(String::isNotBlank), r.year.takeIf { it > 0 }?.toString(), r.date.takeIf(String::isNotBlank),
    "영상 ${r.sessionCount}개".takeIf { r.sessionCount > 0 },
).joinToString(" · ")

@Composable
private fun ReplayDetail(r: Replay, onBack: () -> Unit) {
    val context = LocalContext.current
    var error by remember(r.slug) { mutableStateOf<String?>(null) }
    var retry by remember(r.slug) { mutableStateOf(0) }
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

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로") }
            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(meta(r), style = MaterialTheme.typography.bodyMedium)
                    Tags(r.tags)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.playlists.forEach { p -> AssistChip(onClick = { context.openUrl(p.url) }, label = { Text("▶ ${p.label}") }) }
                        r.pageUrl?.let { AssistChip(onClick = { context.openUrl(it) }, label = { Text("행사 페이지") }) }
                    }
                }
            }
            when {
                r.sessions.isNotEmpty() -> {
                    item { Text("세션 ${r.sessions.size}개", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp)) }
                    items(r.sessions) { s ->
                        ListItem(
                            headlineContent = { Text(s.title) },
                            supportingContent = {
                                val m = listOf(s.speakers, s.track, s.duration).filter(String::isNotBlank)
                                if (m.isNotEmpty()) Text(m.joinToString(" · "))
                            },
                            leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                            modifier = Modifier.clickable(enabled = s.url != null) { context.openUrl(s.url) },
                        )
                    }
                }
                error != null -> item { Message(error!!, actionLabel = "다시 시도", onAction = { retry++ }) }
                needsLoad -> item { Loading() }
            }
        }
    }
}
