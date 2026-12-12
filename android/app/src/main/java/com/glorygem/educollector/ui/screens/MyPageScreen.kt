package com.glorygem.educollector.ui.screens

import android.webkit.CookieManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalClipboardManager
import com.glorygem.educollector.data.EnvImport
import com.glorygem.educollector.data.Telegram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.glorygem.educollector.data.Account
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Profile
import com.glorygem.educollector.data.Secrets
import com.glorygem.educollector.data.Snapshot
import com.glorygem.educollector.data.register.Registrar
import com.glorygem.educollector.ui.Fmt
import com.glorygem.educollector.ui.LocalOpenInApp
import com.glorygem.educollector.ui.Sites
import com.glorygem.educollector.ui.Tags
import kotlinx.coroutines.launch

/** 마이페이지(로그인 없음): 신청에 쓸 내 정보, 자동 신청, 관심 분야, 사이트 계정. 모두 이 기기에만 저장. */
@Composable
fun MyPageScreen(snap: Snapshot, prefs: Prefs, onCollect: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmAuto by remember { mutableStateOf(false) }
    var pasteOpen by remember { mutableStateOf(false) }
    /** 설정을 가져오면 올려서 계정·키워드 칸을 다시 읽게 한다. */
    var refresh by remember { mutableIntStateOf(0) }
    val profile = prefs.profile
    val importEnv: (String) -> Unit = { text ->
        val applied = EnvImport.apply(context, EnvImport.parse(text))
        refresh++
        Toast.makeText(
            context,
            if (applied.isEmpty()) "가져올 항목이 없습니다(PROFILE_*, TELEGRAM_*, EVENTUS_* 키)" else "가져옴: ${applied.joinToString(", ")}",
            Toast.LENGTH_LONG,
        ).show()
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty() }
                .onSuccess(importEnv)
                .onFailure { Toast.makeText(context, "파일을 읽지 못했습니다", Toast.LENGTH_SHORT).show() }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Section("설정 가져오기")
        Hint("서버에서 쓰던 .env 형식(KEY=VALUE)을 한 번 가져와 이 기기에만 저장합니다. 앱은 .env 파일을 계속 읽지 않습니다. " +
            "가져오는 키: PROFILE_NAME·PHONE·EMAIL·COMPANY, TELEGRAM_BOT_TOKEN·CHAT_IDS, EVENTUS_EMAIL·PASSWORD (그 밖의 키는 버림)")
        Row(Modifier.padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickFile.launch(arrayOf("*/*")) }) { Text("파일에서") }
            OutlinedButton(onClick = { pasteOpen = true }) { Text("붙여넣기") }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("내 정보")
        Hint("강의 신청서에 그대로 들어갑니다. 이 기기에만 저장되고, 신청할 때 그 행사 신청서(이벤터스·구글폼 등)로만 보내집니다.")
        Field("이름 *", prefs.name, { prefs.name = it })
        Field("휴대폰 *", prefs.phone, { prefs.phone = it }, KeyboardType.Phone, "010-1234-5678",
            error = prefs.phone.isNotBlank() && prefs.phone.count(Char::isDigit) < 9)
        Field("이메일 *", prefs.email, { prefs.email = it }, KeyboardType.Email, "name@example.com",
            error = prefs.email.isNotBlank() && !Profile.EMAIL.matches(prefs.email.trim()))
        Field("소속(선택)", prefs.company, { prefs.company = it }, placeholder = "비우면 '개인'")
        Field("부서(선택)", prefs.department, { prefs.department = it })
        Field("직무·직책(선택)", prefs.job, { prefs.job = it })

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("자동 신청")
        ListItem(
            headlineContent = { Text("수집할 때 자동 신청") },
            supportingContent = {
                Text(
                    if (profile.isComplete) "관심 분야의 신청 마감 전 무료 강의에 내 정보로 신청합니다. 자동으로 못 하는 강의는 '직접 신청 필요'로 알려 드립니다."
                    else "이름·휴대폰·이메일을 먼저 입력하세요.",
                )
            },
            trailingContent = {
                Switch(
                    checked = prefs.autoRegister && profile.isComplete,
                    enabled = profile.isComplete,
                    onCheckedChange = { on -> if (on) confirmAuto = true else prefs.autoRegister = false },
                )
            },
        )

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("관심 분야")
        ListItem(
            headlineContent = { Text("개발·IT 강의") },
            supportingContent = { Text("AI·개발·클라우드·데이터·보안 등") },
            trailingContent = { Switch(checked = prefs.includeIt, onCheckedChange = { prefs.includeIt = it }) },
        )
        var keywords by rememberSaveable(refresh) { mutableStateOf(prefs.keywordsText) }
        OutlinedTextField(
            value = keywords,
            onValueChange = { keywords = it },
            label = { Text("관심 키워드(쉼표로 구분)") },
            placeholder = { Text("예: 디자인, 마케팅, 회계, 영어") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Hint("개발 말고도 이 키워드가 제목·분야에 있는 무료 온라인 강의를 모으고, 자동 신청 대상에 넣습니다. 온오프믹스는 이 키워드로도 검색합니다.")
        val parsed = keywords.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        Tags(parsed, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Button(
            onClick = {
                prefs.keywordsText = parsed.joinToString(", ")
                keywords = prefs.keywordsText
                onCollect()
                Toast.makeText(context, "관심 분야를 저장했습니다. 다시 수집합니다.", Toast.LENGTH_SHORT).show()
            },
            enabled = parsed.joinToString(", ") != prefs.keywordsText || keywords != prefs.keywordsText,
            modifier = Modifier.padding(16.dp, 4.dp),
        ) { Text("저장하고 다시 수집") }
        if (!prefs.includeIt && prefs.keywords.isEmpty()) {
            Text("개발·IT 를 끄고 키워드도 없으면 강의가 하나도 보이지 않습니다.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("사이트 계정")
        Hint(
            "회원만 신청할 수 있는 행사용입니다. 계정을 저장하고 '로그인'을 누르면 앱 안 웹 화면에 계정이 채워지고, 로그인 버튼만 누르면 됩니다. " +
                "로그인해 두면 이벤터스 회원 전용 행사도 자동 신청을 시도하고, '직접 신청 필요' 강의를 앱 안에서 바로 신청할 수 있습니다. " +
                "비밀번호는 기기 보안 저장소(Android Keystore)로 암호화해 이 기기에만 둡니다.",
        )
        AccountBlock("이벤터스", Secrets.EVENTUS, Sites.EVENTUS_LOGIN, prefs.eventusLoggedInAt, "가입한 이메일", refresh)
        AccountBlock("온오프믹스", Secrets.ONOFFMIX, Sites.ONOFFMIX_LOGIN, prefs.onoffmixLoggedInAt, "가입한 이메일", refresh)
        TextButton(
            onClick = {
                CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
                prefs.eventusLoggedInAt = 0
                prefs.onoffmixLoggedInAt = 0
                Toast.makeText(context, "앱 안 웹 화면의 로그인을 모두 해제했습니다", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.padding(horizontal = 8.dp),
        ) { Text("앱 안 로그인 모두 해제") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("텔레그램 알림")
        TelegramBlock(prefs, refresh)
        Spacer(Modifier.height(16.dp))
    }

    if (pasteOpen) {
        var text by remember { mutableStateOf("") }
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text(".env 내용 붙여넣기") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("PROFILE_NAME=…\nTELEGRAM_BOT_TOKEN=…") })
                    TextButton(onClick = { text = clipboard.getText()?.text.orEmpty() }) { Text("클립보드에서 붙여넣기") }
                }
            },
            confirmButton = { TextButton(onClick = { pasteOpen = false; importEnv(text) }, enabled = text.isNotBlank()) { Text("가져오기") } },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("취소") } },
        )
    }

    if (confirmAuto) {
        val n = remember(snap.lectures, prefs.includeIt, prefs.keywordsText) { Registrar.targets(snap.lectures, prefs.interest).size }
        AlertDialog(
            onDismissRequest = { confirmAuto = false },
            title = { Text("자동 신청을 켤까요?") },
            text = {
                Text(
                    "수집할 때마다 관심 분야의 신청 마감 전 무료 강의에 내 정보(${profile.name}, ${profile.phone}, ${profile.email})로 신청합니다. " +
                        "각 신청서로 이 정보가 전달됩니다.\n\n지금 신청 대상: ${n}개 — 켜면 바로 신청을 시작합니다.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmAuto = false
                    prefs.autoRegister = true
                    scope.launch {
                        val c = Registrar.register(context, ids = null, fromUser = true)
                        Toast.makeText(context, c.error ?: "신청 완료 ${c.registered} · 직접 신청 필요 ${c.manual} · 실패 ${c.failed}", Toast.LENGTH_LONG).show()
                    }
                }) { Text("켜기") }
            },
            dismissButton = { TextButton(onClick = { confirmAuto = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun AccountBlock(label: String, site: String, loginUrl: String, loggedInAt: Long, idHint: String, refresh: Int) {
    val context = LocalContext.current
    val openInApp = LocalOpenInApp.current
    val saved = remember(site, refresh) { Secrets.account(context, site) }
    var id by remember(site, refresh) { mutableStateOf(saved.id) }
    var pw by remember(site, refresh) { mutableStateOf(saved.password) }
    var hasSaved by remember(site, refresh) { mutableStateOf(saved.isSet) }
    val save = {
        Secrets.saveAccount(context, site, Account(id, pw))
        hasSaved = id.isNotBlank() && pw.isNotEmpty()
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(
            if (loggedInAt > 0) "앱 안에서 로그인함 · ${Fmt.ago(loggedInAt)}" else "앱 안에서 로그인하지 않음",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(id, { id = it }, label = { Text(idHint) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pw, { pw = it }, label = { Text("비밀번호") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                save()
                Toast.makeText(context, "$label 계정을 저장했습니다", Toast.LENGTH_SHORT).show()
            }) { Text("저장") }
            Button(onClick = {
                save()
                openInApp(loginUrl, "$label 로그인")
            }) { Text("로그인") }
            if (hasSaved) TextButton(onClick = {
                Secrets.clearAccount(context, site)
                id = ""
                pw = ""
                hasSaved = false
            }) { Text("지우기") }
        }
    }
}

/** 텔레그램 봇으로도 알림: 봇 토큰(암호화 저장)·채팅 ID·켜기, 채팅 ID 찾기, 시험 메시지. */
@Composable
private fun TelegramBlock(prefs: Prefs, refresh: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember(refresh) { mutableStateOf(Secrets.get(context, Secrets.TELEGRAM_TOKEN)) }
    var chats by remember(refresh) { mutableStateOf(prefs.telegramChatIds) }
    var status by remember { mutableStateOf<String?>(null) }
    val save = {
        Secrets.put(context, Secrets.TELEGRAM_TOKEN, token.trim())
        prefs.telegramChatIds = Telegram.parseChatIds(chats).joinToString(", ")
        chats = prefs.telegramChatIds
    }
    val ready = token.isNotBlank() && Telegram.parseChatIds(chats).isNotEmpty()
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "새 강의·자동 신청 결과·아침 정리를 기기 알림과 함께 텔레그램 봇으로도 보냅니다(서버 없이 이 기기에서 직접). " +
                "봇 토큰은 @BotFather 에서 받고, 봇에게 아무 말이나 보낸 뒤 '채팅 ID 찾기'를 누르세요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ListItem(
            headlineContent = { Text("텔레그램으로도 받기") },
            trailingContent = {
                Switch(checked = prefs.telegramEnabled && ready, enabled = ready, onCheckedChange = { save(); prefs.telegramEnabled = it })
            },
        )
        OutlinedTextField(token, { token = it }, label = { Text("봇 토큰") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        OutlinedTextField(chats, { chats = it }, label = { Text("채팅 ID(여러 개면 쉼표)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { save(); status = "저장했습니다" }) { Text("저장") }
            OutlinedButton(onClick = {
                save()
                status = "찾는 중…"
                scope.launch {
                    status = runCatching { withContext(Dispatchers.IO) { Telegram.findChats(token.trim()) } }.fold(
                        onSuccess = { found ->
                            if (found.isEmpty()) "봇에게 온 메시지가 없습니다. 텔레그램에서 봇에게 /start 를 보낸 뒤 다시 누르세요."
                            else {
                                chats = (Telegram.parseChatIds(chats) + found.map { it.first }).distinct().joinToString(", ")
                                save()
                                "찾음: " + found.joinToString { "${it.second} (${it.first})" }
                            }
                        },
                        onFailure = { it.message ?: "실패" },
                    )
                }
            }, enabled = token.isNotBlank()) { Text("채팅 ID 찾기") }
            Button(onClick = {
                save()
                status = "보내는 중…"
                scope.launch {
                    status = runCatching {
                        withContext(Dispatchers.IO) { Telegram.sendBlocking(Telegram.config(context), "✅ <b>Edu-Collector</b> 앱에서 보낸 시험 메시지입니다.") }
                    }.fold(onSuccess = { "보냈습니다" }, onFailure = { it.message ?: "실패" })
                }
            }, enabled = ready) { Text("시험") }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    type: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
    error: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
}
