// Colossus TV. GPL-3.0. Provider code and attribution live in app/src/providers.
package app.tiviate.ui.demand

import android.content.Context
import eu.kanade.tachiyomi.animeextension.en.animeheaven.AnimeHeaven
import eu.kanade.tachiyomi.animeextension.en.asiaflix.AsiaFlix
import eu.kanade.tachiyomi.animeextension.en.fboxtv.Fboxtv
import eu.kanade.tachiyomi.animeextension.en.kickassanime.KickAssAnime
import eu.kanade.tachiyomi.animeextension.en.wcoanimedub.WcoAnimeDub
import eu.kanade.tachiyomi.animeextension.en.wcoanimesub.WcoAnimeSub
import eu.kanade.tachiyomi.animeextension.en.wcostream.WCOStream
import eu.kanade.tachiyomi.animesource.model.*
import keiyoushi.source.AniSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException

internal data class Provider(val id: String, val name: String, val description: String, val base: String,
                            val create: (() -> AniSource)? = null) {
    fun row() = Source(name, if (create == null) "web" else "builtin", base, id = id)
}

internal val providers = listOf(
    Provider("kaa","KickAssAnime","Japanese & English audio","https://kaa.al") { object : KickAssAnime() {} },
    Provider("wcosub","WcoAnimeSub","Subtitled anime","https://www.wcoanimesub.tv") { object : WcoAnimeSub() {} },
    Provider("wcodub","WcoAnimeDub","Dubbed anime","https://www.wcoanimedub.tv") { object : WcoAnimeDub() {} },
    Provider("animeheaven","AnimeHeaven","Anime","https://animeheaven.me") { object : AnimeHeaven() {} },
    Provider("wcostream","WCOStream","Cartoons & anime","https://www.wcostream.tv") { object : WCOStream() {} },
    Provider("fboxtv","FboxTV","TV series & films","https://fboxtv.bz") { object : Fboxtv() {} },
    Provider("asiaflix","AsiaFlix","Asian dramas","https://asiaflix.net") { object : AsiaFlix() {} },
)

internal class ProviderSession(private val context: Context, private val http: OkHttpClient) {
    private val engines = mutableMapOf<Pair<String,Boolean>,AniSource>()
    @Synchronized
    private fun engine(id: String, english: Boolean): AniSource = engines.getOrPut(id to english) {
        val entry = providers.first { it.id == id }
        checkNotNull(entry.create).invoke().apply {
            name = entry.name
            baseUrl = entry.base
            transport = http
            englishAudio = english
            settings = context.getSharedPreferences("provider_$id", Context.MODE_PRIVATE)
        }
    }

    suspend fun feature(source: Source, title: Title, dub: Boolean): Title {
        val show = SAnime.create().apply { url = title.link; this.title = title.name; thumbnail_url = title.image }
        val item = engine(source.id, dub).fetchAnimeUpdate(show, emptyList(), fetchDetails = true, fetchEpisodes = false).anime
        fun picture(value: String?) = value?.takeIf { it.isNotBlank() }?.let { source.address.toHttpUrlOrNull()?.resolve(it) }
            ?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString().orEmpty()
        return title.copy(image = picture(item.thumbnail_url).ifEmpty { title.image },
            banner = picture(item.background_url).ifEmpty { title.banner },
            detail = item.genre.orEmpty().ifBlank { title.detail },
            summary = synopsis(item.description.orEmpty()).ifBlank { title.summary })
    }

    suspend fun browse(source: Source, parent: Title?, term: String, page: Int, latest: Boolean, dub: Boolean): List<Title> {
        val src = engine(source.id, dub)
        return when (parent?.kind) {
            null -> {
                val result = when {
                    term.isNotBlank() -> {
                        val text = term.trim()
                        val alt = if (source.id == "kaa") alternateQuery(text) else null
                        val result = src.getSearchAnime(page, alt ?: text, src.getFilterList())
                        if (alt != null && result.animes.isEmpty()) src.getSearchAnime(page, text, src.getFilterList()) else result
                    }
                    latest && src.supportsLatest -> src.getLatestUpdates(page)
                    else -> src.getPopularAnime(page)
                }
                result.animes.filter { it.title.isNotBlank() && it.url.isNotBlank() }.distinctBy { it.url }.map {
                    val poster = it.thumbnail_url.orEmpty().trim()
                    val cover = poster.takeIf { url -> url.isNotBlank() }?.let { url ->
                        source.address.toHttpUrlOrNull()?.resolve(url)?.takeIf { parsed ->
                            parsed.username.isEmpty() && parsed.password.isEmpty()
                        }?.toString()
                    }
                    Title(it.title, "show", it.url, it.genre.orEmpty().ifBlank { source.name }, cover.orEmpty(),
                        summary = synopsis(it.description.orEmpty()), banner = it.background_url.orEmpty().toHttpUrlOrNull()
                            ?.takeIf { u -> u.username.isEmpty() && u.password.isEmpty() }?.toString().orEmpty())
                } + if (result.hasNextPage && result.animes.isNotEmpty()) listOf(
                    Title("Next page", "more", (page + 1).toString(), source.name)
                ) else emptyList()
            }
            "show" -> {
                val show = SAnime.create().apply { url = parent.link; title = parent.name; thumbnail_url = parent.image }
                val eps = src.fetchAnimeUpdate(show, emptyList(), fetchDetails = false, fetchEpisodes = true).episodes
                eps.map { ep ->
                    val info = listOfNotNull(ep.scanlator?.takeIf { it.isNotBlank() }, parent.name).joinToString(" · ")
                    Title(ep.name.ifBlank { parent.name }, "episode", ep.url, info, parent.image, ep.scanlator.orEmpty(),order=ep.episode_number.toInt(),display=info+" · "+ep.name)
                }
            }
            "episode" -> {
                val episode = SEpisode.create().apply { url = parent.link; name = parent.name; scanlator = parent.type }
                val servers = try { with(src) { fetchHosterList(episode).sortHosters() } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (e.message?.contains("WCO Premium") == true) throw Problem("This title requires a subscription with the provider.")
                    throw e
                }
                servers.flatMap { host ->
                    if (host.videoList != null) videos(host.videoList, parent)
                    else listOf(Title(host.hosterName.ifBlank { "Play episode" },"server",host.hosterUrl,
                        parent.name,parent.image,host.internalData))
                }
                    .ifEmpty {
                        val audio = if (source.id == "kaa" && parent.type.isNotBlank()) " in ${parent.type}" else ""
                        throw Problem("${source.name} listed no playable servers for this episode$audio.")
                    }
            }
            "server" -> {
                val host = Hoster(parent.link,parent.name,internalData = parent.type)
                videos(with(src) { fetchVideoList(host).sortVideos() }, parent)
                    .ifEmpty { throw Problem("No playable video from this server. Go back and try another server.") }
            }
            else -> throw Problem("Open this title again from the source.")
        }
    }

    private fun videos(list: List<Video>, parent: Title): List<Title> = list.mapNotNull { video ->
        val url = video.videoUrl.toHttpUrlOrNull()?.takeIf { it.username.isBlank() && it.password.isBlank() }
            ?: return@mapNotNull null
        val kind = if (video.internalData == "embed") "embed" else "play"
        Title(video.videoTitle.ifBlank { "Play" },kind,url.toString(),parent.name,parent.image,media = video)
    }.distinctBy { it.link }
}
