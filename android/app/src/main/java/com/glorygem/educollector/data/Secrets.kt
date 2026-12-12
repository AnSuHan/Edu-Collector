package com.glorygem.educollector.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 사이트 계정(아이디·비밀번호). 마이페이지에서 직접 넣는다. */
data class Account(val id: String, val password: String) {
    val isSet get() = id.isNotBlank() && password.isNotEmpty()
}

/**
 * 비밀번호 같은 민감한 값 저장소. Android Keystore 의 AES 키로 암호화해 앱 전용 SharedPreferences 에 둔다.
 * 키는 기기 밖으로 나가지 않고, 앱을 지우면 함께 사라진다(백업 대상도 아님).
 */
object Secrets {
    private const val ALIAS = "edu_collector_secrets"
    private const val FILE = "secrets"

    const val EVENTUS = "eventus"
    const val ONOFFMIX = "onoffmix"
    const val TELEGRAM_TOKEN = "telegram.token"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ct = c.doFinal(plain.toByteArray())
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = runCatching {
        val (iv, ct) = stored.split(':', limit = 2)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        String(c.doFinal(Base64.decode(ct, Base64.NO_WRAP)))
    }.getOrNull()

    private fun sp(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun account(context: Context, site: String): Account {
        val sp = sp(context)
        val id = sp.getString("$site.id", "").orEmpty()
        val pw = sp.getString("$site.pw", null)?.let(::decrypt).orEmpty()
        return Account(id, pw)
    }

    fun saveAccount(context: Context, site: String, account: Account) {
        sp(context).edit()
            .putString("$site.id", account.id.trim())
            .apply { if (account.password.isEmpty()) remove("$site.pw") else putString("$site.pw", encrypt(account.password)) }
            .apply()
    }

    /** 낱개 비밀 값(텔레그램 봇 토큰 등). */
    fun get(context: Context, name: String): String = sp(context).getString(name, null)?.let(::decrypt).orEmpty()

    fun put(context: Context, name: String, value: String) {
        sp(context).edit().apply { if (value.isEmpty()) remove(name) else putString(name, encrypt(value)) }.apply()
    }

    fun clearAccount(context: Context, site: String) {
        sp(context).edit().remove("$site.id").remove("$site.pw").apply()
    }
}
