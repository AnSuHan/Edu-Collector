package com.glorygem.educollector.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.R
import com.glorygem.educollector.ui.IconBadge
import com.glorygem.educollector.ui.Tone

/** 첫 실행 안내: 무엇을 해 주는 앱인지 세 줄로, 그리고 시작(알림 권한 요청). */
@Composable
fun OnboardingScreen(onStart: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(scheme.surface).systemBarsPadding().padding(horizontal = 24.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 48.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF1E3A8A)),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(88.dp))
            }
            Text("무료 강의,\n이제 놓치지 마세요", style = MaterialTheme.typography.headlineSmall)
            Text(
                "개발·AI는 물론 관심 있는 분야의 무료 온라인 강의를 모아 알려 드리고, 신청까지 도와드려요.",
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
            )
            Box(Modifier.height(12.dp))
            Feature(Icons.Rounded.AutoAwesome, Tone.Brand, "알아서 모아요", "Dev-Event·이벤터스·온오프믹스에서 무료 온라인 강의를 주기적으로 찾아요.")
            Feature(Icons.Rounded.Bolt, Tone.Success, "신청까지 한 번에", "마이페이지의 내 정보로 신청서를 채워 보내요. 원할 때만 자동으로 해요.")
            Feature(Icons.Rounded.NotificationsActive, Tone.Warning, "필요할 때 알려요", "새 강의, 오늘 마감, 아침 요약을 알림으로 받아요.")
            Feature(Icons.Rounded.Lock, Tone.Neutral, "내 정보는 이 기기에만", "회원가입·서버 없이 동작해요. 내 정보는 신청할 때 그 신청서로만 보내져요.")
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).height(54.dp)) {
            Text("시작하기", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "시작하면 새 강의 알림을 보내도 되는지 물어봐요.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.outline,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun Feature(icon: ImageVector, tone: Tone, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
        IconBadge(icon, tone, size = 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
