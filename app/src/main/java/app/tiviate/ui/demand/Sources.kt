// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.demand

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.tiviate.BuildConfig
import app.tiviate.core.m3u.M3uParser
import java.io.IOException
import eu.kanade.tachiyomi.animesource.model.Video
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

internal data class Source(
    val name: String, val kind: String, val address: String, val id: String = UUID.randomUUID().toString(),
    val user: String = "", val token: String = "", val enabled: Boolean = true
) {
    fun json() = JSONObject().put("name", name).put("kind", kind).put("address", address).put("id", id)
        .put("user", user).put("token", token).put("enabled", enabled)
    override fun toString() = "Source($kind)"
}

internal data class Title(
    val name: String, val kind: String, val link: String, val detail: String = "", val image: String = "",
    val type: String = "", val source: String = "", val media: Video? = null
) {
    fun json() = JSONObject().put("name", name).put("kind", kind).put("link", link).put("detail", detail)
        .put("image", image).put("type", type).put("source", source)
    fun same(other: Title) = link == other.link && kind == other.kind && source == other.source && type == other.type
    override fun toString() = "Title($kind)"
}

internal data class Shelf(val sources: List<Source> = emptyList(), val saved: List<Title> = emptyList(),
    val proxy: ProxySettings = ProxySettings(), val disabled: Set<String> = emptySet())

private fun JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }
private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name).trim()
private fun safeUrl(s: String): HttpUrl {
    val url = s.trim().toHttpUrlOrNull() ?: throw Problem("Enter a complete HTTP or HTTPS address.")
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) throw Problem("Remove login details from the address.")
    return url
}

internal class Problem(val display: String) : IOException(display)

/** Device-only storage. The password is never saved. Source addresses can themselves contain credentials. */
internal class ShelfStore(context: Context) {
    private val prefs = context.getSharedPreferences("on_demand", Context.MODE_PRIVATE)
    private val alias = "colossus-shelf-v1"
    private fun key(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    suspend fun load(): Shelf = withContext(Dispatchers.IO) {
        val data = prefs.getString("shelf", null) ?: return@withContext Shelf()
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0,12)))
        val json = JSONObject(String(cipher.doFinal(bytes,12,bytes.size-12), Charsets.UTF_8))
        Shelf(json.optJSONArray("sources").objects().map {
            Source(it.getString("name"),it.getString("kind"),it.getString("address"),it.getString("id"),
                it.text("user"),it.text("token"),it.optBoolean("enabled",true))
        }, json.optJSONArray("saved").objects().map {
            Title(it.getString("name"),it.getString("kind"),it.getString("link"),it.text("detail"),it.text("image"),it.text("type"),it.text("source"))
        }, ProxySettings.from(json.optJSONObject("proxy")), buildSet {
            val disabled = json.optJSONArray("disabled")
            if (disabled != null) for (i in 0 until disabled.length()) add(disabled.getString(i))
        })
    }
    suspend fun write(s: Shelf) = withContext(Dispatchers.IO) {
        val json = JSONObject().put("sources", JSONArray(s.sources.map { it.json() })).put("saved", JSONArray(s.saved.map { it.json() }))
            .put("proxy",s.proxy.json()).put("disabled",JSONArray(s.disabled.toList()))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        check(prefs.edit().putString("shelf",Base64.encodeToString(bytes,Base64.NO_WRAP)).commit())
    }
}

internal class Sources(context: Context, val parent: OkHttpClient, val proxy: ProxySettings = ProxySettings()) {
    val usedFallback = kotlinx.coroutines.flow.MutableStateFlow(false)
    val routed by lazy { proxy.client(parent) { usedFallback.value = true } }
    private val providers by lazy { ProviderSession(context.applicationContext,routed) }
    private val app = context.applicationContext
    private val http = parent.newBuilder().cookieJar(CookieJar.NO_COOKIES).followSslRedirects(false).build()
    private fun auth(id: String) = "MediaBrowser Client=\"Colossus TV\", Device=\"Android\", DeviceId=\"$id\", Version=\"${BuildConfig.VERSION_NAME}\""
    // Jellyfin credentials only travel to the server and base path that issued them.
    fun playerClient(source: Source): OkHttpClient {
        if (source.kind == "builtin") return routed
        if (source.kind != "jellyfin") return http
        val base = safeUrl(source.address)
        // Redirects must also be disabled on the automatic retry client.
        val scoped = http.newBuilder().followRedirects(false).addInterceptor { chain ->
            val u = chain.request().url
            if (u.scheme != base.scheme || u.host != base.host || u.port != base.port ||
                !u.encodedPath.startsWith(base.encodedPath.trimEnd('/') + "/")) throw IOException("Outside Jellyfin server")
            chain.proceed(chain.request().newBuilder().header("Authorization", auth(source.id) + ", Token=\"${source.token}\"").build())
        }.build()
        return if (proxy.jellyfin) proxy.client(scoped) { usedFallback.value = true } else scoped
    }
    private fun fetch(address: String, source: Source? = null, login: JSONObject? = null): String {
        val req = Request.Builder().url(safeUrl(address))
        if (login != null) {
            req.header("Authorization",auth(checkNotNull(source).id))
            req.post(login.toString().toRequestBody("application/json".toMediaType()))
        }
        val client = when {
            login != null -> (if (proxy.jellyfin) routed else http).newBuilder().followRedirects(false).build()
            source != null -> playerClient(source)
            else -> http
        }
        return client.newCall(req.build()).execute().use { response ->
            if (!response.isSuccessful) throw Problem(when(response.code) {
                401,403 -> "Access denied. Check your login or reconnect the server."
                in 300..399 -> "Enter the final server address, including HTTPS and any base path."
                else -> "The server returned HTTP ${response.code}. Check the address."
            })
            val buffered = response.body.source()
            if (buffered.request(12L*1024*1024)) throw Problem("This catalogue is larger than 12 MB.")
            buffered.readUtf8().removePrefix("\uFEFF").trim()
        }
    }

    suspend fun signIn(address: String, name: String, password: String): Source = withContext(Dispatchers.IO) {
        val base = safeUrl(address)
        if (base.query != null || base.fragment != null) throw Problem("Use the Jellyfin server address, without a query or fragment.")
        val root = base.toString().trimEnd('/')
        val source = Source("Jellyfin · ${base.host}", "jellyfin", root)
        if (name.isBlank()) throw Problem("Enter your Jellyfin username.")
        val body = JSONObject().put("Username",name.trim()).put("Pw",password)
        val data = JSONObject(fetch("$root/Users/AuthenticateByName",source,body))
        val token = data.getString("AccessToken")
        if (token.isBlank() || !token.matches(Regex("[A-Za-z0-9._~-]+"))) throw Problem("Unexpected Jellyfin login response.")
        source.copy(token = token, user = data.getJSONObject("User").getString("Id"))
    }

    /** Repositories describe sources, never executable code. Preview and enable each one separately. */
    suspend fun inspect(address: String): List<Source> = withContext(Dispatchers.IO) {
        val url = safeUrl(address.replaceFirst("stremio://","https://"))
        val data = fetch(url.toString())
        when {
            data.startsWith("#EXTM3U") -> listOf(Source(url.host,"m3u",url.toString()))
            data.startsWith("[") -> throw Problem("This looks like an extension index. Use a Colossus repository, catalogue, M3U or HTTP add-on manifest. Android APK extensions cannot run here.")
            else -> {
                val json = JSONObject(data)
                val name = json.text("name").ifBlank { url.host }
                when {
                    json.has("sources") -> json.optJSONArray("sources").objects().take(200).mapNotNull { entry ->
                        val type = entry.text("type").lowercase()
                        if (type !in listOf("catalog","m3u","stremio") || entry.text("url").isBlank()) return@mapNotNull null
                        val target = url.resolve(entry.text("url")) ?: return@mapNotNull null
                        Source(entry.text("name").ifBlank { target.host },type,safeUrl(target.toString()).toString())
                    }
                    json.has("catalogs") && url.encodedPath.endsWith("/manifest.json") -> listOf(Source(name,"stremio",url.toString()))
                    json.has("items") -> listOf(Source(name,"catalog",url.toString()))
                    else -> emptyList()
                }
            }
        }.ifEmpty { throw Problem("No compatible sources were found in this repository.") }
    }

    private fun jellyfin(s: Source, parent: Title?): List<Title> {
        val id = s.user
        val url = if (parent == null) "${s.address}/UserViews?userId=$id" else
            "${s.address}/Items?userId=$id&parentId=${parent.link}&sortBy=SortName&fields=Overview&limit=250&startIndex=${parent.type.toIntOrNull() ?: 0}"
        val json = JSONObject(fetch(url,s))
        val entries = json.optJSONArray("Items").objects()
        val result = entries.mapNotNull { row ->
            val key = row.text("Id")
            val folder = row.optBoolean("IsFolder") || row.text("Type") in listOf("CollectionFolder","Folder","Series","Season","BoxSet","UserView")
            if (!folder && row.text("MediaType") != "Video" && row.text("Type") !in listOf("Movie","Episode","Video","MusicVideo")) return@mapNotNull null
            val poster = if (row.optJSONObject("ImageTags")?.has("Primary") == true) "${s.address}/Items/$key/Images/Primary?maxWidth=500" else ""
            Title(row.text("Name"),if (folder) "folder" else "play",if (folder) key else "${s.address}/Videos/$key/stream?static=true",
                row.text("Type") + row.text("ProductionYear").let { if (it.isEmpty()) "" else " · $it" },poster)
        }
        val offset = (parent?.type?.toIntOrNull() ?: 0) + entries.size
        return if (parent != null && entries.isNotEmpty() && offset < json.optInt("TotalRecordCount"))
            result + parent.copy(name = "More titles", type = offset.toString(), detail = "Next page") else result
    }

    private fun manifest(s: Source, parent: Title?): List<Title> {
        if (parent == null) return JSONObject(fetch(s.address)).optJSONArray("catalogs").objects().map {
            Title(it.text("name").ifBlank { it.text("id") },"catalogue",it.getString("id"),it.text("type"),type = it.getString("type"))
        }
        val method = when (parent.kind) { "catalogue" -> "catalog"; "series" -> "meta"; else -> "stream" }
        val url = safeUrl(s.address).newBuilder().removePathSegment(safeUrl(s.address).pathSegments.lastIndex)
            .addPathSegment(method).addPathSegment(parent.type).addPathSegment(parent.link + ".json").build()
        val obj = JSONObject(fetch(url.toString()))
        return when (method) {
            "catalog" -> obj.optJSONArray("metas").objects().map {
                val kind = it.text("type").ifBlank { parent.type }
                Title(it.text("name"),if (kind == "series") "series" else "streams", it.getString("id"),
                    it.text("releaseInfo").ifBlank { kind },it.text("poster"),kind)
            }
            "meta" -> obj.optJSONObject("meta")?.optJSONArray("videos").objects().map {
                Title(it.text("title").ifBlank { it.text("name") },"streams",it.getString("id"),
                    "Season ${it.text("season")} · Episode ${it.text("episode")}",it.text("thumbnail"),parent.type)
            }
            else -> obj.optJSONArray("streams").objects().mapNotNull {
                val target = it.text("url").toHttpUrlOrNull() ?: return@mapNotNull null
                Title(it.text("name").ifBlank { parent.name },"play",target.toString(),
                    it.text("title").ifBlank { it.text("description") },parent.image)
            }.ifEmpty { throw Problem("This add-on returned no direct HTTP video for this title.") }
        }
    }
    suspend fun browse(s: Source, parent: Title?, term: String = "", page: Int = 1, latest: Boolean = false, dub: Boolean = false): List<Title> = withContext(Dispatchers.IO) {
        val result = when (s.kind) {
            "builtin" -> providers.browse(s,parent,term,page,latest,dub)
            "jellyfin" -> jellyfin(s,parent)
            "stremio" -> manifest(s,parent)
            "demo","m3u" -> {
                val list = mutableListOf<Title>()
                val raw = if (s.kind == "demo") app.assets.open("demo.m3u").bufferedReader().use { it.readText() } else fetch(s.address)
                val stats = M3uParser.parse(Buffer().writeUtf8(raw)) { item ->
                    if (item.url.toHttpUrlOrNull() != null) list.add(Title(item.name,"play",item.url,item.groupTitle.orEmpty(),item.tvgLogo.orEmpty()))
                }
                if (stats.hlsStream) listOf(Title(s.name,"play",s.address,"HLS")) else list
            }
            else -> {
                val base = safeUrl(parent?.link ?: s.address)
                JSONObject(fetch(base.toString())).optJSONArray("items").objects().mapNotNull {
                    val folder = it.text("catalog").isNotBlank()
                    val path = it.text(if (folder) "catalog" else "url")
                    if (path.isBlank()) return@mapNotNull null
                    val target = base.resolve(path) ?: return@mapNotNull null
                    val image = it.text("poster").takeIf { p -> p.isNotBlank() }?.let { p -> base.resolve(p)?.toString() }.orEmpty()
                    Title(it.text("title").ifBlank { "Untitled" },if (folder) "folder" else "play",target.toString(),it.text("description"),image)
                }
            }
        }
        result.map { it.copy(source = s.id) }
    }
}
