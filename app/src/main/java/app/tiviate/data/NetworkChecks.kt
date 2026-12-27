// Colossus TV. GPL-3.0.
package app.tiviate.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import app.tiviate.AppGraph
import app.tiviate.BuildConfig
import app.tiviate.core.xtream.XtreamAccount
import app.tiviate.core.xtream.XtreamJson
import app.tiviate.core.xtream.XtreamUrls
import app.tiviate.data.db.PlaylistType
import app.tiviate.player.StreamFallback
import app.tiviate.player.refusalReason
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

internal enum class CheckState { OK, FAILED, SKIPPED, RUNNING }
internal data class CheckResult(val label: String, val state: CheckState, val note: String, val ms: Long? = null, val status: Int? = null)

internal fun checkExplanation(rows: List<CheckResult>): String {
    val streams = rows.filter { it.label.startsWith("Live TV") || it.label in setOf("Movie", "Episode") }
    val tested = streams.filter { it.state == CheckState.OK || it.state == CheckState.FAILED }
    return when {
        rows.any { it.state == CheckState.RUNNING } -> "Checking one connection at a time…"
        tested.isEmpty() -> "No media requests completed. Review the checks below."
        tested.all { it.state == CheckState.OK } -> "Media data arrived. These short checks do not test full playback or decoding."
        tested.size >= 2 && tested.all { it.status == 456 } ->
            "Every stream returned HTTP 456. Ask your provider why playback was refused, or run this check on another network to compare."
        tested.any { it.status == 456 } -> "At least one request was refused with HTTP 456. Ask the provider what this code means for your line."
        tested.any { it.status in listOf(401, 403) } -> "The service denied access. Check subscription permissions with your provider."
        else -> "Some checks failed. Compare the same stream on a different network to help isolate the cause."
    }
}

/** Only short, pre-defined descriptions leave this class. Never show URLs or error bodies. */
internal class NetworkChecks(private val graph: AppGraph, context: Context) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val client = graph.http.newBuilder().connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).build()
    private var agent = ""
    @Volatile private var active: okhttp3.Call? = null
    fun stop() { active?.cancel() }

    private fun issue(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "DNS could not resolve the server"
        is javax.net.ssl.SSLException -> "Secure connection failed"
        is java.net.ConnectException -> "Connection refused or unreachable"
        is java.io.InterruptedIOException -> "Timed out waiting for the server"
        is java.io.IOException -> "Connection interrupted"
        else -> "Unexpected reply or missing playlist data"
    }

    private inline fun <T> get(url: String, userAgent: String?, login: Boolean = false, read: (Response) -> T): T {
        val req = Request.Builder().url(url).apply {
            if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent)
            if (!login) header("Accept-Encoding", "identity")
        }.build()
        val call = (if (login) client.newBuilder().followRedirects(false).build() else client).newCall(req)
        active = call
        return try { call.execute().use(read) } finally { active = null }
    }

    private fun media(label: String, url: String?, userAgent: String? = null): CheckResult {
        val address = url?.toHttpUrlOrNull()
            ?: return CheckResult(label, CheckState.SKIPPED, "No compatible item in this playlist")
        return get(address.toString(), userAgent ?: agent) { response ->
            val status = response.code
            val transport = if (response.handshake != null) "HTTPS" else "HTTP"
            val hops = generateSequence(response.priorResponse) { it.priorResponse }.count()
            val route = if (hops == 0) "direct" else "redirected"
            val mime = response.body.contentType()
            val data = runCatching { response.peekBody(1024L).bytes() }.getOrDefault(ByteArray(0))
            val text = data.toString(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            val format = when {
                text.startsWith("#EXTM3U") -> "HLS"
                text.contains("<MPD") -> "DASH"
                text.startsWith("<") || mime?.subtype == "html" -> "HTML page"
                text.startsWith("{") || text.startsWith("[") -> "JSON reply"
                data.size >= 376 && data[0] == 0x47.toByte() && data[188] == 0x47.toByte() -> "MPEG-TS"
                data.size >= 8 && String(data, 4, 4, Charsets.US_ASCII) == "ftyp" -> "MP4"
                data.size >= 4 && data[0] == 0x1a.toByte() && data[1] == 0x45.toByte() -> "Matroska"
                data.isNotEmpty() && mime?.type in setOf("audio", "video") -> "Media data"
                data.isEmpty() -> "Empty reply"
                else -> "Unrecognised content"
            }
            val passed = response.isSuccessful && format in setOf("HLS", "DASH", "MPEG-TS", "MP4", "Matroska", "Media data")
            val reason = if (!response.isSuccessful) refusalReason(text) ?: refusalReason(response.message) else null
            CheckResult(label, if (passed) CheckState.OK else CheckState.FAILED,
                listOfNotNull("HTTP $status", reason ?: format, "$transport · $route").joinToString(" · "), status = status)
        }
    }

    suspend fun run(emit: (List<CheckResult>) -> Unit) = withContext(Dispatchers.IO) {
        val rows = mutableListOf<CheckResult>()
        suspend fun update() = withContext(Dispatchers.Main) { emit(rows.toList()) }
        suspend fun check(label: String, block: suspend () -> CheckResult): CheckResult {
            currentCoroutineContext().ensureActive()
            rows += CheckResult(label, CheckState.RUNNING, "Checking…")
            update()
            val start = SystemClock.elapsedRealtime()
            val result = try { block() } catch (e: CancellationException) { throw e }
                catch (e: Exception) { CheckResult(label, CheckState.FAILED, issue(e)) }
            currentCoroutineContext().ensureActive()
            rows[rows.lastIndex] = if (result.state == CheckState.SKIPPED) result
                else result.copy(ms = SystemClock.elapsedRealtime() - start)
            update()
            return result
        }
        val net = check("Network") {
            val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            if (caps == null) return@check CheckResult("Network", CheckState.FAILED, "No active network")
            val link = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
                else -> "Connected"
            }
            CheckResult("Network", CheckState.OK, link + if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                " · Internet validated by Android" else " · Internet access not verified by Android")
        }
        if (net.state != CheckState.OK) return@withContext
        val settings = graph.settings.settings.first()
        val p = settings.activePlaylistId?.let { graph.playlists.get(it) }
        if (p == null || !p.enabled || (p.id.toString() in settings.lockedPlaylists && !graph.player.unlocked.value)) {
            rows += CheckResult("Playlist", CheckState.SKIPPED, "Select an enabled, unlocked playlist first")
            update()
            return@withContext
        }
        val creds = LibraryRepository.libraryCreds(p)
        val channel = graph.db.channels().first(p.id, null)
        val server = (creds?.server ?: channel?.streamUrl)?.toHttpUrlOrNull()
        if (server == null || p.type == PlaylistType.STALKER) {
            rows += CheckResult("Playlist", CheckState.SKIPPED, "Use Xtream Codes or a direct HTTP playlist")
            update()
            return@withContext
        }
        agent = p.userAgent ?: settings.defaultUserAgent ?: "ColossusTV/${BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.RELEASE})"
        if (check("DNS") {
            val results = client.dns.lookup(server.host)
            CheckResult("DNS", if (results.isEmpty()) CheckState.FAILED else CheckState.OK,
                if (results.isEmpty()) "No address found" else "Server address resolved")
        }.state != CheckState.OK) return@withContext
        var account: XtreamAccount? = null
        if (creds != null) {
            val auth = check("Account") {
                get(XtreamUrls.api(creds), p.userAgent, login = true) { response ->
                    if (!response.isSuccessful) return@get CheckResult("Account", CheckState.FAILED, "HTTP ${response.code} · Sign-in unavailable")
                    val a = XtreamJson.account(response.body.source())
                    account = a
                    val used = a.activeConnections
                    val max = a.maxConnections
                    val busy = max != null && max > 0 && used != null && used >= max
                    val available = a.authorized && (a.status.isNullOrBlank() || a.status.equals("active", true))
                    val detail = when {
                        !available -> "Sign-in or subscription inactive"
                        busy -> "All available connections are in use"
                        used != null && max != null && max > 0 -> "Authenticated · $used/$max connections used"
                        else -> "Authenticated"
                    }
                    CheckResult("Account", if (available && !busy) CheckState.OK else CheckState.FAILED, detail)
                }
            }
            if (auth.state != CheckState.OK) return@withContext
        }
        val live = channel?.streamUrl
        val alternate = if (creds != null && p.type == PlaylistType.XTREAM && live != null) StreamFallback.otherFormat(live) else null
        for (url in listOfNotNull(live, alternate).distinct()) {
            val ext = url.substringBefore('?').substringAfterLast('.').lowercase()
            if (url == alternate && account?.allowedFormats?.contains(ext) != true) continue
            val label = when (ext) { "m3u8" -> "Live TV · HLS"; "ts" -> "Live TV · TS"; else -> "Live TV" }
            check(label) { media(label, url, channel?.userAgent) }
        }
        if (live == null) check("Live TV") { media("Live TV", null) }
        check("Movie") {
            val movie = graph.db.vod().recentMovies(p.id, 1).first().firstOrNull()
            media("Movie", movie?.let { graph.library.moviePlay(p, it, 0).url })
        }
        check("Episode") {
            val show = graph.db.vod().findSeries(p.id, "", 1).firstOrNull()
            val ep = show?.let { graph.library.seriesInfo(p, it.seriesId, client).episodes.firstOrNull() }
            val play = if (show != null && ep != null) graph.library.episodePlay(p, show.seriesId, show.name, ep, show.cover, 0) else null
            media("Episode", play?.url)
        }
    }
}
