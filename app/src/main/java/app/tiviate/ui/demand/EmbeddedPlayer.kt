// Colossus TV. GPL-3.0. The only WebView is the foreground provider player.
package app.tiviate.ui.demand

import android.annotation.SuppressLint
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.view.ViewGroup
import android.webkit.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.activity.compose.BackHandler
import android.view.View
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
internal fun EmbeddedPlayer(proxy: ProxySettings, title: Title, feed: DiscoveryFeed?,
                            next: (() -> Unit)?, leave: () -> Unit) {
    val ctx = LocalContext.current
    val url = title.link.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
    var via by remember { mutableStateOf(proxy.mode == RouteMode.MANUAL) }
    var failed by remember { mutableStateOf("") }
    val web = remember { runCatching { WebView(ctx) }.getOrNull() }
    val media = remember(web) { web?.let { WebMediaControls(it) } }
    var custom by remember { mutableStateOf<View?>(null) }
    var callback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    fun closeFullScreen() {
        val old = callback
        callback = null
        custom = null
        old?.onCustomViewHidden()
    }
    BackHandler(custom != null) { closeFullScreen() }
    Column(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { media?.handle(it.nativeKeyEvent) == true }) {
        if (custom == null) Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            TabletBack(action = leave)
            Copy(title.display.ifBlank { title.name } + if (via) " · Proxy" else "", 17, Modifier.weight(1f))
            if (media != null && url != null) {
                Pill("Play / Pause", Icons.Rounded.PlayArrow, small = true) { media.send(WebCommand.TOGGLE) }
            }
            if (next != null) Pill("Next", Icons.Rounded.SkipNext, small = true, action = next)
            if (!via && proxy.address.isNotEmpty()) Pill("Try proxy",Icons.Rounded.Refresh,small=true) {
                failed=""; via=true
            }
        }
        if (url == null || web == null) {
            Copy("This provider needs an HTTPS player and a working Android System WebView.",16,lines=3)
            return@Column
        }
        if (failed.isNotEmpty()) Copy(failed,16,Modifier.padding(18.dp),lines=4)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
            custom?.let { player ->
                AndroidView(factory = { player }, modifier = Modifier.fillMaxSize().background(Color.Black))
            }
        }
        LifecycleStartEffect(web) {
            web.onResume()
            media?.start()
            onStopOrDispose { media?.stop(); web.onPause() }
        }
        DisposableEffect(web) {
            web.settings.apply {
                allowFileAccess=false
                allowContentAccess=false
                javaScriptCanOpenWindowsAutomatically=false
                mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(false)
                javaScriptEnabled=true
                domStorageEnabled=feed != null
                setGeolocationEnabled(false)
                // This WebView is created only after choosing an episode. Fire OS decides the
                // iframe's media policy at page creation, before a remote can send Resume.
                mediaPlaybackRequiresUserGesture = feed != DiscoveryFeed.REANIME
            }
            media?.installFrameControls()
            web.webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, cb: CustomViewCallback) {
                    if (custom != null) { cb.onCustomViewHidden(); return }
                    if (view.parent != null) { cb.onCustomViewHidden(); return }
                    custom = view
                    callback = cb
                }
                override fun onHideCustomView() { closeFullScreen() }
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false)
            web.setDownloadListener { _,_,_,_,_ -> }
            onDispose {
                web.stopLoading()
                closeFullScreen()
                web.webChromeClient = null
                (web.parent as? ViewGroup)?.removeView(web)
                web.destroy()
            }
        }
        DisposableEffect(web,via) {
            var active=true
            val onUi=Executor { android.os.Handler(android.os.Looper.getMainLooper()).post(it) }
            val supports=WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
            web.webViewClient=object: WebViewClient() {
                override fun onPageCommitVisible(view: WebView, page: String) = fitPlayer(view, page)
                override fun onPageFinished(view: WebView, page: String) = fitPlayer(view, page)

                // A late-loading embed can have a zero-height video, even after the first frame.
                // Give only that player a viewport height. Leave controls and playback to the site.
                private fun fitPlayer(view: WebView, page: String) {
                    if (feed != null || !active || page.toHttpUrlOrNull()?.isHttps != true) return
                    view.evaluateJavascript("""
                        (() => {
                            if (window !== window.top || window.colossusFitInstalled) return;
                            window.colossusFitInstalled = true;
                            const fit = () => {
                                const box = document.querySelector('body > .vf-player');
                                const video = box && box.querySelector('video');
                                if (!video || innerHeight < 1) return;
                                if (video.clientHeight > 1 && !box.dataset.colossusFit) return;
                                box.dataset.colossusFit = 'true';
                                for (const node of [document.documentElement, document.body, box, video]) {
                                    node.style.setProperty('height', innerHeight + 'px', 'important');
                                    node.style.setProperty('min-height', innerHeight + 'px', 'important');
                                    node.style.setProperty('max-height', 'none', 'important');
                                }
                                video.style.setProperty('object-fit', 'contain', 'important');
                            };
                            window.addEventListener('resize', fit);
                            [0, 500, 1500, 3000, 6000, 12000].forEach(ms => setTimeout(fit, ms));
                        })()
                    """.trimIndent(), null)
                }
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
                if (active) {
                    if (feed == null) web.loadUrl(url.toString(), mapOf("Referer" to "https://fboxtv.bz/"))
                    else web.loadUrl(url.toString())
                }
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
