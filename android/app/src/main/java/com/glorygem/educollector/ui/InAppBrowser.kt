package com.glorygem.educollector.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glorygem.educollector.data.Account
import com.glorygem.educollector.data.Prefs
import com.glorygem.educollector.data.Secrets
import org.json.JSONObject

/** 앱 안 웹 화면으로 열기(url, 제목). EduApp 이 제공한다. */
val LocalOpenInApp = staticCompositionLocalOf<(String, String) -> Unit> { { _, _ -> } }

data class BrowserRequest(val url: String, val title: String)

/** 계정이 필요한 신청 사이트: 로그인 페이지와 자동 입력. */
object Sites {
    const val EVENTUS_LOGIN = "https://event-us.kr/Account/Login"
    const val ONOFFMIX_LOGIN = "https://onoffmix.com/account/login"

    private fun host(url: String) = runCatching { android.net.Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")

    fun siteFor(url: String): String? = host(url).let {
        when {
            it == "event-us.kr" || it.endsWith(".event-us.kr") -> Secrets.EVENTUS
            it == "onoffmix.com" || it.endsWith(".onoffmix.com") -> Secrets.ONOFFMIX
            else -> null
        }
    }

    fun isLoginPage(url: String): Boolean {
        val h = host(url)
        return h == "auth.event-us.kr" || h == "oauth.onoffmix.com" || url.contains("/account/login", ignoreCase = true)
    }

    /**
     * 화면에 보이는 비밀번호 칸과 그 앞의 아이디(이메일) 칸을 채운다. Vue·React 가 값을 알아채도록 input 이벤트를 낸다.
     * 로그인 버튼은 누르지 않는다(사용자가 확인하고 누름 — 보안 문자가 나올 수도 있다). '이메일로 계속' 같은 입력 칸 여는 버튼만 누른다.
     */
    fun fillScript(a: Account): String = """
        (function(id, pw){
          function vis(e){ return e && e.offsetParent !== null; }
          function set(el, v){
            if(!el || !v) return;
            var d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
            d.set.call(el, v);
            el.dispatchEvent(new Event('input', {bubbles:true}));
            el.dispatchEvent(new Event('change', {bubbles:true}));
          }
          var tries = 0, clicked = false;
          (function fill(){
            var pws = Array.prototype.filter.call(document.querySelectorAll('input[type=password]'), vis);
            if(!pws.length){
              // 온오프믹스처럼 '이메일로 계속'을 눌러야 입력 칸이 나오는 화면
              if(!clicked){
                var btn = Array.prototype.find.call(document.querySelectorAll('button,a,[role=button]'), function(e){
                  return vis(e) && /^(이메일로\s*(계속|로그인|시작)|이메일\s*로그인|continue with e-?mail|sign in with e-?mail)/i.test((e.innerText||'').trim());
                });
                if(btn){ clicked = true; btn.click(); }
              }
              if(++tries < 100) setTimeout(fill, 300);
              return;
            }
            var ins = Array.prototype.filter.call(document.querySelectorAll('input[type=email],input[type=text],input:not([type])'), vis);
            var idEl = ins.find(function(e){ return /mail|id|user|login/i.test((e.name||'') + ' ' + (e.id||'') + ' ' + (e.type||'') + ' ' + (e.autocomplete||'')); }) || ins[0];
            set(idEl, id); set(pws[0], pw);
          })();
        })(${JSONObject.quote(a.id)}, ${JSONObject.quote(a.password)});
    """.trimIndent()
}

/**
 * 앱 안 웹 화면. 로그인 세션(쿠키)이 앱 안에 남아, 이벤터스 회원 신청·온오프믹스 신청에 쓰인다.
 * 이벤터스·온오프믹스 로그인 페이지가 열리면 마이페이지에 저장한 계정을 자동으로 채운다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserDialog(req: BrowserRequest, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs.get(context) }
    var title by remember { mutableStateOf(req.title) }
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(req.url) }
    /** 로그인 페이지를 거친 사이트(그 뒤 사이트로 돌아오면 로그인한 것으로 본다). */
    val loginSeen = remember { mutableSetOf<String>() }
    val close = {
        CookieManager.getInstance().flush()
        onClose()
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false)) {
        BackHandler {
            val w = webView
            if (w != null && w.canGoBack()) w.goBack() else close()
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                val site = Sites.siteFor(currentUrl)
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.Default.Close, contentDescription = "닫기") } },
                    actions = {
                        if (site != null && Sites.isLoginPage(currentUrl)) {
                            TextButton(onClick = {
                                val a = Secrets.account(context, site)
                                if (a.isSet) webView?.evaluateJavascript(Sites.fillScript(a), null)
                            }) { Text("계정 입력") }
                        }
                        TextButton(onClick = { context.openUrl(webView?.url ?: req.url) }) { Text("브라우저") }
                    },
                )
                if (progress in 0..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val u = request.url
                                    if (u.scheme == "http" || u.scheme == "https") return false
                                    // intent:·카카오톡 등 앱 링크는 밖으로
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    return true
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    currentUrl = url
                                    view.title?.takeIf { it.isNotBlank() && !it.startsWith("http") }?.let { title = it }
                                    val s = Sites.siteFor(url) ?: return
                                    if (Sites.isLoginPage(url)) {
                                        loginSeen += s
                                        Secrets.account(ctx, s).takeIf { it.isSet }?.let { view.evaluateJavascript(Sites.fillScript(it), null) }
                                    } else if (s in loginSeen) {
                                        loginSeen -= s
                                        val now = System.currentTimeMillis()
                                        if (s == Secrets.EVENTUS) prefs.eventusLoggedInAt = now else prefs.onoffmixLoggedInAt = now
                                        CookieManager.getInstance().flush()
                                    }
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            loadUrl(req.url)
                            webView = this
                        }
                    },
                    onRelease = { it.destroy() },
                )
            }
        }
    }
}
