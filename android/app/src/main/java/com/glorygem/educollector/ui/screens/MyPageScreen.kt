package com.glorygem.educollector.ui.screens

import android.webkit.CookieManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import com.glorygem.educollector.ui.GroupDivider
import com.glorygem.educollector.ui.Pill
import com.glorygem.educollector.ui.SettingRow
import com.glorygem.educollector.ui.SettingsGroup
import com.glorygem.educollector.ui.Tone
import com.glorygem.educollector.ui.VSpace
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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

    var keywordsDirty by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        ProfileHeader(profile)

        SettingsGroup("내 정보", footer = "강의 신청서에 그대로 들어가요. 이 기기에만 저장되고, 신청할 때 그 행사의 신청서(이벤터스·구글폼 등)로만 보내져요.") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field("이름", prefs.name, { prefs.name = it }, icon = Icons.Rounded.Person)
                Field("휴대폰", prefs.phone, { prefs.phone = it }, Icons.Rounded.PhoneIphone, KeyboardType.Phone, "010-1234-5678",
                    error = prefs.phone.isNotBlank() && prefs.phone.count(Char::isDigit) < 9)
                Field("이메일", prefs.email, { prefs.email = it }, Icons.Rounded.AlternateEmail, KeyboardType.Email, "name@example.com",
                    error = prefs.email.isNotBlank() && !Profile.EMAIL.matches(prefs.email.trim()))
                Field("소속 (선택)", prefs.company, { prefs.company = it }, Icons.Rounded.Business, placeholder = "비우면 '개인'")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("부서 (선택)", prefs.department, { prefs.department = it }, modifier = Modifier.weight(1f))
                    Field("직무 (선택)", prefs.job, { prefs.job = it }, modifier = Modifier.weight(1f))
                }
            }
        }

        SettingsGroup("자동 신청") {
            SettingRow(
                "수집할 때 자동 신청",
                icon = Icons.Rounded.Bolt,
                description = if (profile.isComplete) "관심 분야의 무료 강의에 내 정보로 신청해요. 자동으로 못 하면 '직접 신청'으로 알려 드려요."
                else "이름·휴대폰·이메일을 먼저 입력하세요.",
                enabled = profile.isComplete,
            ) {
                Switch(
                    checked = prefs.autoRegister && profile.isComplete,
                    enabled = profile.isComplete,
                    onCheckedChange = { on -> if (on) confirmAuto = true else prefs.autoRegister = false },
                )
            }
        }

        SettingsGroup("관심 분야", footer = "이 키워드가 제목·분야에 있는 무료 온라인 강의를 모으고 자동 신청 대상에 넣어요. 온오프믹스는 이 키워드로도 검색해요.") {
            SettingRow("개발·IT", icon = Icons.Rounded.Code, description = "AI·개발·클라우드·데이터·보안 등", onClick = { prefs.includeIt = !prefs.includeIt; keywordsDirty = true }) {
                Switch(checked = prefs.includeIt, onCheckedChange = { prefs.includeIt = it; keywordsDirty = true })
            }
            GroupDivider()
            KeywordEditor(prefs, refresh) { keywordsDirty = true }
            if (!prefs.includeIt && prefs.keywords.isEmpty()) {
                Text(
                    "개발·IT 를 끄고 키워드도 없으면 강의가 하나도 보이지 않아요.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }
            if (keywordsDirty) {
                FilledTonalButton(
                    onClick = {
                        keywordsDirty = false
                        onCollect()
                        Toast.makeText(context, "바뀐 관심 분야로 다시 모읍니다", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                ) { Text("바뀐 관심 분야로 다시 수집") }
            }
        }

        SettingsGroup(
            "사이트 계정",
            footer = "회원만 신청할 수 있는 행사용이에요. 앱 안 웹 화면의 로그인 칸이 자동으로 채워지고, 로그인해 두면 이벤터스 회원 전용 행사도 자동 신청해요. 비밀번호는 기기 보안 저장소(Android Keystore)로 암호화해 이 기기에만 둬요.",
        ) {
            AccountBlock("이벤터스", Secrets.EVENTUS, Sites.EVENTUS_LOGIN, prefs.eventusLoggedInAt, refresh)
            GroupDivider()
            AccountBlock("온오프믹스", Secrets.ONOFFMIX, Sites.ONOFFMIX_LOGIN, prefs.onoffmixLoggedInAt, refresh)
            GroupDivider()
            SettingRow(
                "앱 안 로그인 모두 해제",
                icon = Icons.AutoMirrored.Rounded.Logout,
                onClick = {
                    CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush() }
                    prefs.eventusLoggedInAt = 0
                    prefs.onoffmixLoggedInAt = 0
                    Toast.makeText(context, "앱 안 웹 화면의 로그인을 모두 해제했어요", Toast.LENGTH_SHORT).show()
                },
            )
        }

        SettingsGroup("텔레그램 알림", footer = "새 강의·신청 결과·아침 요약을 기기 알림과 함께 내 텔레그램 봇으로도 보내요. 서버 없이 이 기기에서 직접 보내요.") {
            TelegramBlock(prefs, refresh)
        }

        SettingsGroup("설정 가져오기", footer = "예전에 쓰던 .env 형식(KEY=VALUE)을 한 번 가져와 이 기기에만 저장해요. 앱은 그 파일을 계속 읽지 않아요. " +
            "가져오는 키: PROFILE_*, INTEREST_KEYWORDS, TELEGRAM_BOT_TOKEN·CHAT_IDS, EVENTUS_*, ONOFFMIX_*, AUTO_REGISTER") {
            SettingRow("파일에서 가져오기", icon = Icons.Rounded.FileOpen, onClick = { pickFile.launch(arrayOf("*/*")) })
            GroupDivider()
            SettingRow("붙여넣기로 가져오기", icon = Icons.Rounded.ContentPaste, onClick = { pasteOpen = true })
        }
        VSpace(16.dp)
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

/** 프로필 요약 카드: 이름 첫 글자, 연락처, 신청 준비 상태. */
@Composable
private fun ProfileHeader(profile: Profile) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                val initial = profile.name.trim().firstOrNull()?.toString()
                if (initial != null) Text(initial, style = MaterialTheme.typography.titleLarge, color = scheme.onPrimary)
                else Icon(Icons.Rounded.Person, null, tint = scheme.onPrimary, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(profile.name.ifBlank { "내 정보를 등록하세요" }, style = MaterialTheme.typography.titleLarge)
                val contact = listOf(profile.email, profile.phone).filter { it.isNotBlank() }.joinToString(" · ")
                if (contact.isNotEmpty()) Text(contact, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (profile.isComplete) Pill("신청 준비 완료", Tone.Success, Icons.Rounded.CheckCircle)
                else Pill("이름·휴대폰·이메일이 필요해요", Tone.Warning, Icons.Rounded.Info)
            }
        }
    }
}

/** 관심 키워드: 칩으로 보이고, 입력해서 추가·눌러서 지운다. 바꾸면 바로 저장. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeywordEditor(prefs: Prefs, refresh: Int, onChanged: () -> Unit) {
    var words by remember(refresh) { mutableStateOf(prefs.keywords) }
    var input by rememberSaveable { mutableStateOf("") }
    val save = { list: List<String> ->
        words = list
        prefs.keywordsText = list.joinToString(", ")
        onChanged()
    }
    val add = {
        val new = input.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (new.isNotEmpty()) save((words + new).distinct())
        input = ""
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("관심 키워드", style = MaterialTheme.typography.bodyLarge)
        if (words.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                words.forEach { w ->
                    InputChip(
                        selected = true,
                        onClick = { save(words - w) },
                        label = { Text(w) },
                        trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "$w 지우기", Modifier.size(InputChipDefaults.IconSize)) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            placeholder = { Text("예: 디자인, 마케팅, 회계") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = {
                IconButton(onClick = add, enabled = input.isNotBlank()) { Icon(Icons.Rounded.Add, contentDescription = "추가") }
            },
        )
    }
}

@Composable
private fun AccountBlock(label: String, site: String, loginUrl: String, loggedInAt: Long, refresh: Int) {
    val context = LocalContext.current
    val openInApp = LocalOpenInApp.current
    val saved = remember(site, refresh) { Secrets.account(context, site) }
    var id by remember(site, refresh) { mutableStateOf(saved.id) }
    var pw by remember(site, refresh) { mutableStateOf(saved.password) }
    var hasSaved by remember(site, refresh) { mutableStateOf(saved.isSet) }
    var open by rememberSaveable(site) { mutableStateOf(false) }
    val save = {
        Secrets.saveAccount(context, site, Account(id, pw))
        hasSaved = id.isNotBlank() && pw.isNotEmpty()
    }
    SettingRow(
        label,
        icon = Icons.Rounded.Key,
        description = when {
            loggedInAt > 0 -> "앱 안에서 로그인함 · ${Fmt.ago(loggedInAt)}"
            hasSaved -> "계정 저장됨 · ${saved.id.ifBlank { id }}"
            else -> "계정 없음"
        },
        onClick = { open = !open },
    ) {
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.outline)
    }
    AnimatedVisibility(open) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(id, { id = it }, label = { Text("가입한 이메일") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(pw, { pw = it }, label = { Text("비밀번호") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { save(); openInApp(loginUrl, "$label 로그인") }, modifier = Modifier.weight(1f)) { Text("저장하고 로그인") }
                OutlinedButton(onClick = {
                    save()
                    Toast.makeText(context, "$label 계정을 저장했어요", Toast.LENGTH_SHORT).show()
                }) { Text("저장") }
                if (hasSaved) {
                    IconButton(onClick = {
                        Secrets.clearAccount(context, site)
                        id = ""
                        pw = ""
                        hasSaved = false
                    }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "계정 지우기") }
                }
            }
        }
    }
}

/** 텔레그램 봇으로도 알림: 켜기 · 봇 토큰(암호화 저장)·채팅 ID · 채팅 ID 찾기 · 시험 메시지. */
@Composable
private fun TelegramBlock(prefs: Prefs, refresh: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember(refresh) { mutableStateOf(Secrets.get(context, Secrets.TELEGRAM_TOKEN)) }
    var chats by remember(refresh) { mutableStateOf(prefs.telegramChatIds) }
    var status by remember { mutableStateOf<String?>(null) }
    val ready = token.isNotBlank() && Telegram.parseChatIds(chats).isNotEmpty()
    var open by rememberSaveable { mutableStateOf(!ready) }
    val save = {
        Secrets.put(context, Secrets.TELEGRAM_TOKEN, token.trim())
        prefs.telegramChatIds = Telegram.parseChatIds(chats).joinToString(", ")
        chats = prefs.telegramChatIds
    }
    SettingRow(
        "텔레그램으로도 받기",
        icon = Icons.AutoMirrored.Rounded.Send,
        description = if (ready) "채팅 ${Telegram.parseChatIds(chats).size}곳으로 보내요" else "봇 토큰과 채팅 ID 를 넣으면 켤 수 있어요",
        enabled = ready,
    ) {
        Switch(checked = prefs.telegramEnabled && ready, enabled = ready, onCheckedChange = { save(); prefs.telegramEnabled = it })
    }
    SettingRow("봇 설정", icon = Icons.Rounded.Tune, onClick = { open = !open }) {
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.outline)
    }
    AnimatedVisibility(open) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "@BotFather 에서 봇을 만들어 토큰을 받고, 그 봇에게 아무 말이나 보낸 뒤 '채팅 ID 찾기'를 누르세요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(token, { token = it }, label = { Text("봇 토큰") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(chats, { chats = it }, label = { Text("채팅 ID (여러 개면 쉼표)") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    save()
                    status = "찾는 중…"
                    scope.launch {
                        status = runCatching { withContext(Dispatchers.IO) { Telegram.findChats(token.trim()) } }.fold(
                            onSuccess = { found ->
                                if (found.isEmpty()) "봇에게 온 메시지가 없어요. 텔레그램에서 봇에게 /start 를 보낸 뒤 다시 눌러 주세요."
                                else {
                                    chats = (Telegram.parseChatIds(chats) + found.map { it.first }).distinct().joinToString(", ")
                                    save()
                                    "찾았어요: " + found.joinToString { "${it.second} (${it.first})" }
                                }
                            },
                            onFailure = { it.message ?: "실패했어요" },
                        )
                    }
                }, enabled = token.isNotBlank(), modifier = Modifier.weight(1f)) { Text("채팅 ID 찾기") }
                OutlinedButton(onClick = { save(); status = "저장했어요" }) { Text("저장") }
                Button(onClick = {
                    save()
                    status = "보내는 중…"
                    scope.launch {
                        status = runCatching {
                            withContext(Dispatchers.IO) { Telegram.sendBlocking(Telegram.config(context), "✅ <b>Edu-Collector</b> 앱에서 보낸 시험 메시지입니다.") }
                        }.fold(onSuccess = { "시험 메시지를 보냈어요" }, onFailure = { it.message ?: "보내지 못했어요" })
                    }
                }, enabled = ready) { Text("시험") }
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    icon: ImageVector? = null,
    type: KeyboardType = KeyboardType.Text,
    placeholder: String? = null,
    error: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = icon?.let { { Icon(it, null) } },
        singleLine = true,
        isError = error,
        supportingText = if (error) ({ Text(if (type == KeyboardType.Phone) "휴대폰 번호를 확인하세요" else "이메일 형식을 확인하세요") }) else null,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}
