// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Only pass media headers, never a source login, cookies or a proxy credential. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun Sources.dataSource(s: Source, item: Title): OkHttpDataSource.Factory {
    val allowed = setOf("user-agent","origin","referer","accept","accept-language")
    val headers = item.media?.headers?.filter { it.first.lowercase() in allowed }?.toMap().orEmpty()
    return OkHttpDataSource.Factory(playerClient(s)).setDefaultRequestProperties(headers)
}

internal fun Title.asMediaItem(): MediaItem {
    val captions = media?.subtitleTracks.orEmpty().distinctBy { it.url }.mapNotNull { track ->
        val url = track.url.toHttpUrlOrNull() ?: return@mapNotNull null
        val mime = when (url.encodedPath.substringAfterLast('.').lowercase()) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ass","ssa" -> MimeTypes.TEXT_SSA
            "ttml","xml" -> MimeTypes.APPLICATION_TTML
            "m3u8" -> return@mapNotNull null // The adaptive manifest carries its own tracks.
            else -> MimeTypes.TEXT_VTT
        }
        val english = track.lang.startsWith("en",true)
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(url.toString())).setMimeType(mime)
            .setLabel(track.lang).setLanguage(if (english) "en" else track.lang)
            .setSelectionFlags(if (english) C.SELECTION_FLAG_DEFAULT else 0).build()
    }
    return MediaItem.Builder().setUri(link).setSubtitleConfigurations(captions).build()
}
