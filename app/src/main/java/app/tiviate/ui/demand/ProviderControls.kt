// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import okio.Path.Companion.toOkioPath
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.tiviate.ui.components.*
import app.tiviate.ui.images.imageHttpClient
import app.tiviate.ui.glass.*
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.okhttp.OkHttpNetworkFetcherFactory

@Composable
internal fun ProviderRow(group: List<Provider>, columns: Int, blocked: Set<String>, health: Map<String,String>,
                         open: (Source) -> Unit, change: (String) -> Unit, entry: (String) -> Modifier) {
    Row(Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        group.forEach { item ->
            val enabled = item.id !in blocked
            val tv = item.id in setOf("fboxtv","asiaflix")
            val accent = when {
                !enabled -> Color(0xff536580)
                tv -> Color(0xff00747d)
                item.id == "wcostream" -> Color(0xffa34265)
                item.id.startsWith("wco") -> Color(0xff6641b3)
                else -> Color(0xff0566c2)
            }
            FocusSurface(onClick = { if (enabled) open(item.row()) else change(item.id) },
                modifier = entry(item.id).weight(1f), container = Pane, scale = 1.025f,
                shape = RoundedCornerShape(16.dp), focusedContainer = Color(0xff2471c2)) {
                Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(accent,Color.Transparent)))
                    .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(when {
                        !enabled -> Icons.Rounded.AddCircle
                        tv -> Icons.Rounded.Tv
                        item.id == "wcostream" -> Icons.Rounded.Animation
                        else -> Icons.Rounded.PlayCircle
                    },null,Modifier.size(32.dp),tint=Color.White)
                    Column(Modifier.weight(1f)) {
                        Copy(item.name,18)
                        Copy(if (enabled) health[item.id] ?: item.description else "Enable source",14,colour=Color(0xffdceeff),lines=2)
                    }
                }
            }
        }
        repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun ProxyForm(value: ProxySettings, compact: Boolean, save: (ProxySettings) -> Unit) {
    var mode by remember { mutableStateOf(value.mode) }
    var address by remember { mutableStateOf(value.address) }
    var user by remember { mutableStateOf(value.username) }
    var secret by remember { mutableStateOf(value.password) }
    var include by remember { mutableStateOf(value.jellyfin) }
    var message by remember { mutableStateOf("") }
    Column(Modifier.widthIn(max=790.dp).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SourceActions(compact) {
            RouteMode.entries.forEach { option ->
                Pill(option.label, if (option == mode) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    option == mode,true) { mode = option; message = "" }
            }
        }
        Copy(when(mode) {
            RouteMode.DIRECT -> "Connect to the built-in providers directly. Save an optional proxy here for manual retries."
            RouteMode.AUTO -> "Try a direct connection first. Retry a connection failure or HTTP 502–504 once through your proxy."
            RouteMode.MANUAL -> "Use only your proxy for the built-in providers. If it fails, requests stop."
        },16,colour=Mist,lines=4)
        TvTextField("HTTP proxy",address,{ address=it; message="" },hint="proxy.example.org:8080")
        TvTextField("Proxy username (optional)",user,{user=it},keyboardType=KeyboardType.Text)
        TvTextField("Proxy password (optional)",secret,{secret=it},keyboardType=KeyboardType.Password,password=true)
        Pill("Include Jellyfin",if (include) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
            include,true) { include = !include }
        Copy("Use a trusted HTTP forward proxy with HTTPS CONNECT support. It can see destinations and unencrypted requests. Basic proxy credentials travel to it without encryption. Live TV and custom repositories are unaffected.",
            14,colour=Mist,lines=7)
        if (message.isNotEmpty()) Copy(message,16,colour=Color(0xffffd9bd),lines=3)
        SourceActions(compact) {
            Pill("Save settings",Icons.Rounded.Check,true,true) {
                val input = ProxySettings(mode,address.trim(),user.trim(),secret,include)
                try {
                    if (mode != RouteMode.DIRECT || address.isNotBlank() || user.isNotEmpty() || secret.isNotEmpty()) input.endpoint()
                    save(input)
                } catch (e: Problem) { message = e.display }
            }
            Pill("Clear proxy",Icons.Rounded.Delete,small=true) {
                address=""; user=""; secret=""; include=false; mode=RouteMode.DIRECT; message=""
            }
        }
    }
}

/** Single bounded image cache for public artwork. Authenticated artwork remains memory-only. */
private object Covers {
    private var disk:coil3.disk.DiskCache?=null
    @Synchronized fun cache(app:android.content.Context):coil3.disk.DiskCache =
        disk ?: coil3.disk.DiskCache.Builder().directory(java.io.File(app.cacheDir,"online-art").toOkioPath())
            .maxSizeBytes(48L*1024*1024).build().also {disk=it}
}
@Composable
internal fun providerImages(api:Sources,low:Boolean,jelly:Source?=null):ImageLoader {
    val app=LocalContext.current.applicationContext
    val loader=remember(api,low,jelly) {
        val client = jelly?.let { api.playerClient(it) } ?: imageHttpClient(api.routed)
        ImageLoader.Builder(app).diskCache(if(jelly==null) Covers.cache(app) else null)
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes((if(low) 6L else 18L)*1024*1024).build() }
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { client }))
                add(coil3.svg.SvgDecoder.Factory())
            }.build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    return loader
}
@Composable
internal fun ProviderPoster(image: String, loader: ImageLoader, fallback: String = "") {
    // Keep a placeholder only while loading. Successful posters no longer draw the harbour underneath.
    var url by remember(image, fallback) { mutableStateOf(image.ifBlank { fallback }) }
    var loaded by remember(url, loader) { mutableStateOf(false) }
    if (!loaded) Cover(-1, null, Modifier.fillMaxSize(), wide = true)
    if (url.isNotBlank()) AsyncImage(
        model = url, imageLoader = loader, contentDescription = null, modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop, onSuccess = { loaded = true },
        onError = { if (fallback.isNotBlank() && url != fallback) url = fallback },
    )
}
