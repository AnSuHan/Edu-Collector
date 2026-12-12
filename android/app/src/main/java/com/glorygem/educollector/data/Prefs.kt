package com.glorygem.educollector.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 사용자 설정. 화면에서 바로 반영되도록 Compose 상태로 들고, 바꾸면 SharedPreferences 에 저장한다. */
class Prefs private constructor(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var notifyNew by pref("notify_new", true)
    var notifyDigest by pref("notify_digest", true)
    var notifyReplays by pref("notify_replays", true)
    /** 아침 요약 시각(기기 시간대), 분 단위. 기본 07:00. */
    var digestMinute by pref("digest_minute", 7 * 60)
    /** 백그라운드 수집 주기(시간). */
    var intervalHours by pref("interval_hours", 6)
    var devEvent by pref("src_dev_event", true)
    var eventus by pref("src_eventus", true)
    var onoffmix by pref("src_onoffmix", true)
    var askedNotificationPermission by pref("asked_notif", false)

    private fun pref(key: String, default: Boolean) = Delegate(key, default, { sp.getBoolean(key, it) }, { k, v -> sp.edit().putBoolean(k, v).apply() })
    private fun pref(key: String, default: Int) = Delegate(key, default, { sp.getInt(key, it) }, { k, v -> sp.edit().putInt(k, v).apply() })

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
