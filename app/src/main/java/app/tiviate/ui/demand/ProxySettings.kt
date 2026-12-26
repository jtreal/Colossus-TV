// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ProtocolException
import java.net.Proxy
import javax.net.ssl.SSLException
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import org.json.JSONObject

internal enum class RouteMode(val label: String) { DIRECT("Direct"), AUTO("Automatic"), MANUAL("Manual") }

/** One user-supplied forward proxy. No public list, OS-wide settings or silent direct fallback. */
internal data class ProxySettings(
    val mode: RouteMode = RouteMode.DIRECT,
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val jellyfin: Boolean = false,
) {
    override fun toString() = "ProxySettings($mode)"
    fun json() = JSONObject().put("mode",mode.name).put("address",address).put("username",username)
        .put("password",password).put("jellyfin",jellyfin)

    companion object {
        fun from(obj: JSONObject?) = if (obj == null) ProxySettings() else ProxySettings(
            RouteMode.valueOf(obj.getString("mode")),obj.getString("address"),obj.getString("username"),
            obj.getString("password"),obj.optBoolean("jellyfin"))
    }

    fun endpoint(): Proxy {
        val raw = address.trim().removePrefix("http://").removeSuffix("/")
        val url = "http://$raw".toHttpUrlOrNull()
        if (url == null || !raw.matches(Regex("""(?:\[[0-9a-fA-F:]+]|[^\s@:/?#\\]+):[0-9]{1,5}""")) ||
            url.username.isNotEmpty() || url.password.isNotEmpty() || url.port !in 1..65535) {
            throw Problem("Enter an HTTP proxy as host:port, for example proxy.example.org:8080.")
        }
        if (username.isBlank() && password.isNotEmpty() || ':' in username) throw Problem("Check the proxy username.")
        return Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(url.host,url.port))
    }

    fun client(parent: OkHttpClient, onFallback: () -> Unit = {}): OkHttpClient {
        val base = parent.newBuilder().cookieJar(CookieJar.NO_COOKIES).followSslRedirects(false)
        val direct = base.proxy(Proxy.NO_PROXY).build()
        if (mode == RouteMode.DIRECT) return direct
        val via = base.proxy(endpoint()).proxyAuthenticator { route, response ->
            if (username.isBlank() || response.request.header("Proxy-Authorization") != null ||
                route?.proxy?.type() != Proxy.Type.HTTP || response.code != 407 ||
                response.challenges().none { it.scheme.equals("Basic",true) }) null
            else response.request.newBuilder().header("Proxy-Authorization", Credentials.basic(username,password)).build()
        }.build()
        if (mode == RouteMode.MANUAL) return via
        return direct.newBuilder().addInterceptor { chain ->
            val req = chain.request()
            // Do not replay purchases, sign-ins, non-repeatable bodies, TLS failures or access denials.
            if (req.method !in setOf("GET","HEAD") && !(req.method == "POST" &&
                    req.header("Authorization") == null && req.body?.isOneShot() == false && !req.body!!.isDuplex())) {
                return@addInterceptor chain.proceed(req)
            }
            try {
                val first = chain.proceed(req)
                if (first.code !in 502..504 || chain.call().isCanceled()) return@addInterceptor first
                first.close()
            } catch (ex: IOException) {
                if (chain.call().isCanceled() || ex is SSLException || ex is ProtocolException || Thread.currentThread().isInterrupted) throw ex
            }
            onFallback()
            via.newCall(req).execute()
        }.build()
    }
}
