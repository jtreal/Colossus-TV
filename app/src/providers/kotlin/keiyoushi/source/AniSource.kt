// Colossus TV. Only compiled-in sources are supported. No external APK loader or shared login state.
package keiyoushi.source

import android.content.SharedPreferences
import eu.kanade.tachiyomi.animesource.model.*
import keiyoushi.source.model.Related
import keiyoushi.source.model.SAnimeUpdate
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

abstract class AniSource {
    lateinit var baseUrl: String
    lateinit var name: String
    lateinit var settings: SharedPreferences
    lateinit var transport: OkHttpClient
    var englishAudio: Boolean = false
    open val supportsLatest = false
    open val hasRelatedAnime = false
    open fun headersBuilder() = Headers.Builder().add("User-Agent",
        "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Mobile Safari/537.36")
    val headers by lazy { headersBuilder().build() }
    protected open fun OkHttpClient.Builder.configureClient() = this
    val client by lazy { transport.newBuilder().configureClient().build() }
    open fun getAnimeUrl(anime: SAnime) = baseUrl + anime.url
    open fun getEpisodeUrl(episode: SEpisode) = baseUrl + episode.url
    private fun path(url: String) = url.toHttpUrlOrNull()?.let { u ->
        u.encodedPath + (u.encodedQuery?.let { "?$it" } ?: "") + (u.encodedFragment?.let { "#$it" } ?: "")
    } ?: url
    fun SAnime.setUrlWithoutDomain(value: String) { url = path(value) }
    fun SEpisode.setUrlWithoutDomain(value: String) { url = path(value) }
    open fun getFilterList() = AnimeFilterList()
    abstract suspend fun getPopularAnime(page: Int): AnimesPage
    open suspend fun getLatestUpdates(page: Int) = getPopularAnime(page)
    abstract suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage
    abstract suspend fun fetchAnimeUpdate(anime: SAnime, episodes: List<SEpisode>, fetchDetails: Boolean, fetchEpisodes: Boolean): SAnimeUpdate
    open suspend fun fetchRelatedAnime(anime: SAnime) = emptyList<Related>()
    abstract suspend fun fetchHosterList(episode: SEpisode): List<Hoster>
    open suspend fun fetchVideoList(hoster: Hoster) = hoster.videoList.orEmpty()
    open fun List<Video>.sortVideos() = this
    open fun List<Hoster>.sortHosters() = this
}
