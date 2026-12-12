package com.glorygem.educollector.data

import android.content.Context

/**
 * 서버에서 쓰던 .env 형식(KEY=VALUE) 설정을 이 기기에 한 번 옮겨 담는다. 앱은 .env 파일을 계속 읽지 않고,
 * 필요한 값만 기기 설정(비밀 값은 Keystore 암호화)에 저장한다. 그 밖의 키(ADMIN_TOKEN 등)는 버린다.
 */
object EnvImport {
    /** .env 텍스트 → 키·값. 주석·빈 줄·따옴표 처리. */
    fun parse(text: String): Map<String, String> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
        .associate { line ->
            val k = line.substringBefore('=').trim().removePrefix("export ").trim()
            var v = line.substringAfter('=').trim()
            if (v.length >= 2 && (v.first() == '"' && v.last() == '"' || v.first() == '\'' && v.last() == '\'')) v = v.substring(1, v.length - 1)
            else v = v.substringBefore(" #").trim()
            k to v
        }

    /** 저장하고, 반영한 항목 이름(화면 표시용)을 돌려준다. 값은 돌려주지 않는다. */
    fun apply(context: Context, env: Map<String, String>): List<String> {
        val prefs = Prefs.get(context)
        val applied = mutableListOf<String>()
        fun v(vararg keys: String) = keys.firstNotNullOfOrNull { k -> env[k]?.takeIf { it.isNotBlank() } }
        v("PROFILE_NAME")?.let { prefs.name = it; applied += "이름" }
        v("PROFILE_PHONE")?.let { prefs.phone = it; applied += "휴대폰" }
        v("PROFILE_EMAIL")?.let { prefs.email = it; applied += "이메일" }
        v("PROFILE_COMPANY")?.let { prefs.company = it; applied += "소속" }
        v("PROFILE_DEPARTMENT")?.let { prefs.department = it; applied += "부서" }
        v("PROFILE_JOB")?.let { prefs.job = it; applied += "직무" }
        v("INTEREST_KEYWORDS", "KEYWORDS")?.let { prefs.keywordsText = it; applied += "관심 키워드" }
        v("TELEGRAM_BOT_TOKEN")?.let { Secrets.put(context, Secrets.TELEGRAM_TOKEN, it); applied += "텔레그램 봇 토큰" }
        v("TELEGRAM_CHAT_IDS", "TELEGRAM_CHAT_ID")?.let { prefs.telegramChatIds = Telegram.parseChatIds(it).joinToString(", "); applied += "텔레그램 채팅 ID" }
        if (v("TELEGRAM_BOT_TOKEN") != null && v("TELEGRAM_CHAT_IDS", "TELEGRAM_CHAT_ID") != null) prefs.telegramEnabled = true
        val eu = v("EVENTUS_EMAIL")
        val euPw = v("EVENTUS_PASSWORD")
        if (eu != null || euPw != null) {
            val cur = Secrets.account(context, Secrets.EVENTUS)
            Secrets.saveAccount(context, Secrets.EVENTUS, Account(eu ?: cur.id, euPw ?: cur.password))
            applied += "이벤터스 계정"
        }
        v("ALREADY_REGISTERED")?.let { urls ->
            val keys = urls.split(Regex("\\s+")).filter { it.startsWith("http") }.map { Rules.canonicalKey(it) }
            store(context).edit().putStringSet(KEY_ALREADY, alreadyRegistered(context) + keys).apply()
            applied += "이미 신청한 강의 ${keys.size}건"
        }
        v("AUTO_REGISTER")?.let { prefs.autoRegister = it.equals("true", true) || it == "1"; applied += "자동 신청" }
        val oo = v("ONOFFMIX_EMAIL", "ONOFFMIX_ID")
        val ooPw = v("ONOFFMIX_PASSWORD")
        if (oo != null || ooPw != null) {
            val cur = Secrets.account(context, Secrets.ONOFFMIX)
            Secrets.saveAccount(context, Secrets.ONOFFMIX, Account(oo ?: cur.id, ooPw ?: cur.password))
            applied += "온오프믹스 계정"
        }
        return applied
    }

    /** 개인용 빌드(-PbundleEnv)에 들어 있는 assets/bundled.env 를 처음 한 번(내용이 바뀌면 다시) 반영한다. */
    fun applyBundled(context: Context) {
        val text = runCatching { context.assets.open(BUNDLED).bufferedReader().use { it.readText() } }.getOrNull() ?: return
        val sp = context.getSharedPreferences("bundled_env", Context.MODE_PRIVATE)
        val hash = text.hashCode()
        if (sp.getInt("applied_hash", 0) == hash) return
        apply(context, parse(text))
        sp.edit().putInt("applied_hash", hash).apply()
    }

    /** 다른 곳(예: 예전 서버)에서 이미 신청한 강의의 주소 키. 자동 신청이 같은 강의에 다시 신청하지 않게 한다. */
    fun alreadyRegistered(context: Context): Set<String> = store(context).getStringSet(KEY_ALREADY, emptySet()).orEmpty()

    private fun store(context: Context) = context.getSharedPreferences("bundled_env", Context.MODE_PRIVATE)
    private const val KEY_ALREADY = "already_registered"
    private const val BUNDLED = "bundled.env"
}
