// Adapted by Colossus TV from Yūzōnō under Apache-2.0. See app/src/providers/NOTICE.
package eu.kanade.tachiyomi.animeextension.en.wcoanimesub

import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.multisrc.wcotheme.Filters
import eu.kanade.tachiyomi.multisrc.wcotheme.WcoTheme
import eu.kanade.tachiyomi.network.GET
import okhttp3.Request

abstract class WcoAnimeSub : WcoTheme() {

    override val useOldIframeExtractor = true

    /** Site searching is broken (server side) so we disable all query search */
    override fun searchRequest(page: Int, query: String, filters: AnimeFilterList): Request {
        val genresFilter = filters.filterIsInstance<Filters.GenresFilter>().firstOrNull()

        if (genresFilter != null && !genresFilter.isDefault()) {
            val url = "$baseUrl/search-by-genre/page/${genresFilter.toUriPart()}"
            return GET(url, headers)
        } else {
            return GET(baseUrl, headers)
        }
    }
}
