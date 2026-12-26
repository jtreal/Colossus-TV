// Colossus TV. GPL-3.0. The only WebView is the foreground provider player.
package app.tiviate.ui.demand

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import app.tiviate.ui.glass.Copy
import app.tiviate.ui.glass.Pill
import app.tiviate.ui.glass.TabletBack
import java.util.concurrent.Executor
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Only user-selected HTTPS embeds. Never pass credentials to a provider's JS or HTTP auth callbacks. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbeddedPlayer(proxy: ProxySettings, title: Title, leave: () -> Unit) {
    val ctx = LocalContext.current
    val url = title.link.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
    var via by remember { mutableStateOf(proxy.mode == RouteMode.MANUAL) }
    var failed by remember { mutableStateOf("") }
    val web = remember { runCatching { WebView(ctx) }.getOrNull() }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            TabletBack(action = leave)
            Copy(title.name + if (via) " · Proxy" else "",17,Modifier.weight(1f))
            if (!via && proxy.address.isNotEmpty()) Pill("Try proxy",Icons.Rounded.Refresh,small=true) {
                failed=""; via=true
            }
        }
        if (url == null || web == null) {
            Copy("This provider needs an HTTPS player and a working Android System WebView.",16,lines=3)
            return@Column
        }
        if (failed.isNotEmpty()) Copy(failed,16,Modifier.padding(18.dp),lines=4)
        AndroidView(factory={ web },modifier=Modifier.fillMaxWidth().weight(1f))
        LifecycleStartEffect(web) { web.onResume(); onStopOrDispose { web.onPause() } }
        DisposableEffect(web) {
            web.settings.apply {
                allowFileAccess=false
                allowContentAccess=false
                javaScriptCanOpenWindowsAutomatically=false
                mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(false)
                javaScriptEnabled=true
                setGeolocationEnabled(false)
                mediaPlaybackRequiresUserGesture=true
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
            web.setDownloadListener { _,_,_,_,_ -> }
            onDispose {
                web.stopLoading()
                (web.parent as? ViewGroup)?.removeView(web)
                web.destroy()
            }
        }
        DisposableEffect(web,via) {
            var active=true
            val onUi=Executor { android.os.Handler(android.os.Looper.getMainLooper()).post(it) }
            val supports=WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
            web.webViewClient=object: WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean =
                    req.url.scheme != "https" || req.isForMainFrame && req.url.host != url.host
                override fun onReceivedError(view: WebView, req: WebResourceRequest, error: WebResourceError) {
                    if (!active || !req.isForMainFrame) return
                    if (!via && proxy.mode == RouteMode.AUTO && error.errorCode in
                        setOf(ERROR_CONNECT,ERROR_HOST_LOOKUP,ERROR_TIMEOUT)) via=true
                    else failed="The embedded player could not load. Try another server."
                }
                override fun onReceivedHttpError(view: WebView, req: WebResourceRequest, error: WebResourceResponse) {
                    if (!active || !req.isForMainFrame) return
                    if (!via && proxy.mode==RouteMode.AUTO && error.statusCode in 502..504) via=true
                    else failed="The embedded player returned HTTP ${error.statusCode}."
                }
            }
            val load = Runnable {
                if (active) web.loadUrl(url.toString(),mapOf("Referer" to "https://fboxtv.bz/"))
            }
            when {
                via && (!supports || proxy.username.isNotBlank()) -> failed =
                    "This web player requires a WebView with proxy support and a proxy without sign-in. No direct retry was made."
                !supports -> load.run()
                else -> {
                    val rules = ProxyConfig.Builder().removeImplicitRules()
                    if (via) rules.addProxyRule(proxy.address.trim().removeSuffix("/")) else rules.addDirect()
                    runCatching { ProxyController.getInstance().setProxyOverride(rules.build(),onUi,load) }
                        .onFailure { failed = "Could not apply the web player connection settings." }
                }
            }
            onDispose {
                active=false
                web.stopLoading()
                if (supports) runCatching { ProxyController.getInstance().clearProxyOverride(onUi) {} }
            }
        }
    }
}
