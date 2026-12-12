package com.glorygem.educollector.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 신청서에 쓰는 내 정보(마이페이지). 기기 안에만 저장한다. */
data class Profile(
    val name: String,
    val phone: String,
    val email: String,
    val company: String = "",
    val department: String = "",
    val job: String = "",
) {
    /** 자동 신청에 꼭 필요한 값이 모두 있는지. */
    val isComplete get() = name.isNotBlank() && phone.count(Char::isDigit) >= 9 && EMAIL.matches(email.trim())

    companion object {
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}

/** 관심 분야: 개발(IT) 포함 여부 + 사용자가 입력한 키워드. */
data class Interest(val includeIt: Boolean = true, val keywords: List<String> = emptyList()) {
    private val userRegex: Regex? = if (keywords.isEmpty()) null else Rules.keywordRegex(keywords)

    /** 제목·태그·분야 글에 관심 분야가 있는지. */
    fun matches(text: String) = (includeIt && Rules.itRegex.containsMatchIn(text)) || userRegex?.containsMatchIn(text) == true

    /** 저장된 강의를 목록·알림·자동 신청에 넣을지. Dev-Event·이벤터스 IT 분야는 개발 강의로 본다. */
    fun accepts(e: Lecture): Boolean {
        if (!e.matched) return false
        val text = "${e.title} ${e.tags.joinToString(" ")} ${e.host}"
        if (includeIt && ("dev-event" in e.sources || e.tags.any { it in Rules.eventusCategories } || Rules.itRegex.containsMatchIn(text))) return true
        return userRegex?.containsMatchIn(text) == true
    }

    /** 사용자 키워드 중 맞은 것(화면에 '관심: 디자인' 표시). */
    fun matchedKeyword(text: String): String? = userRegex?.find(text)?.value

    /** 제외 단어 중 사용자가 관심 분야로 넣은 것(예: 재테크)은 빼고 적용한다. */
    val excludeTitle: Regex = Rules.excludeTitleFor(keywords)
}

/** 사용자 설정. 화면에서 바로 반영되도록 Compose 상태로 들고, 바꾸면 SharedPreferences 에 저장한다. */
class Prefs private constructor(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    // ---- 알림·수집 ----
    var notifyNew by pref("notify_new", true)
    var notifyDigest by pref("notify_digest", true)
    var notifyReplays by pref("notify_replays", true)
    var notifyRegister by pref("notify_register", true)
    /** 아침 요약 시각(기기 시간대), 분 단위. 기본 07:00. */
    var digestMinute by pref("digest_minute", 7 * 60)
    /** 백그라운드 수집 주기(시간). */
    var intervalHours by pref("interval_hours", 6)
    var devEvent by pref("src_dev_event", true)
    var eventus by pref("src_eventus", true)
    var onoffmix by pref("src_onoffmix", true)
    var askedNotificationPermission by pref("asked_notif", false)
    /** 첫 실행 안내를 봤는지. */
    var onboarded by pref("onboarded", false)

    // ---- 마이페이지 ----
    var name by pref("p_name", "")
    var phone by pref("p_phone", "")
    var email by pref("p_email", "")
    var company by pref("p_company", "")
    var department by pref("p_department", "")
    var job by pref("p_job", "")
    /** 수집할 때 마감 전인 강의를 내 정보로 자동 신청. 내 정보·동의가 있어야 켤 수 있다. */
    var autoRegister by pref("auto_register", false)
    /** 개발(IT) 강의도 받기. 끄면 관심 키워드에 맞는 것만. */
    var includeIt by pref("include_it", true)
    /** 관심 분야 키워드(쉼표로 구분). */
    var keywordsText by pref("keywords", "")
    /** 이벤터스·온오프믹스 로그인(앱 안 웹 화면) 상태 표시용. 실제 세션은 WebView 쿠키에 있다. */
    /** 텔레그램으로도 알림(봇 토큰은 Secrets, 채팅 ID 는 여기). */
    var telegramEnabled by pref("telegram_enabled", false)
    var telegramChatIds by pref("telegram_chat_ids", "")
    var eventusLoggedInAt by pref("eventus_login_at", 0L)
    var onoffmixLoggedInAt by pref("onoffmix_login_at", 0L)

    val profile get() = Profile(name.trim(), phone.trim(), email.trim(), company.trim(), department.trim(), job.trim())
    val keywords get() = keywordsText.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val interest get() = Interest(includeIt, keywords)

    private fun pref(key: String, default: Boolean) = Delegate(key, default, { sp.getBoolean(key, it) }, { k, v -> sp.edit().putBoolean(k, v).apply() })
    private fun pref(key: String, default: Int) = Delegate(key, default, { sp.getInt(key, it) }, { k, v -> sp.edit().putInt(k, v).apply() })
    private fun pref(key: String, default: Long) = Delegate(key, default, { sp.getLong(key, it) }, { k, v -> sp.edit().putLong(k, v).apply() })
    private fun pref(key: String, default: String) = Delegate(key, default, { sp.getString(key, it) ?: it }, { k, v -> sp.edit().putString(k, v).apply() })

    class Delegate<T>(private val key: String, default: T, load: (T) -> T, private val store: (String, T) -> Unit) {
        private var state by mutableStateOf(load(default))
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = state
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            state = value
            store(key, value)
        }
    }

    companion object {
        @Volatile private var instance: Prefs? = null
        fun get(context: Context): Prefs = instance ?: synchronized(this) { instance ?: Prefs(context).also { instance = it } }
        val INTERVAL_CHOICES = listOf(3, 6, 12, 24)
    }
}
