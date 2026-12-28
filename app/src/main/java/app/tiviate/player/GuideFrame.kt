// Colossus TV. GPL-3.0.
package app.tiviate.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import app.tiviate.data.db.ChannelEntity
import app.tiviate.data.sync.HttpClients
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import okhttp3.Call
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** A one-frame video sink. Never tunes the app's player, saves history or requests audio focus.
 * MediaCodec setup, copying and release all run off the guide's UI thread. */
@OptIn(UnstableApi::class)
internal suspend fun guideFrame(
    context: Context, http: OkHttpClient, channel: ChannelEntity, agent: String?
): Bitmap? = withContext(Dispatchers.Default) {
    val thread = HandlerThread("GuideStill").apply { start() }
    val handler = Handler(thread.looper)
    try {
        withContext(handler.asCoroutineDispatcher()) {
            withTimeoutOrNull(6500L) { readFrame(context, http, channel, agent, handler) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // Unsupported decoder, connection error or surface unavailable. Keep the logo.
    } finally {
        thread.quitSafely()
    }
}

@OptIn(UnstableApi::class)
private suspend fun readFrame(
    context: Context, http: OkHttpClient, channel: ChannelEntity, agent: String?, handler: Handler
): Bitmap? {
    val client = http.newBuilder().callTimeout(6, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).addInterceptor(ManifestTokenInterceptor()).build()
    // Cancel only network calls belonging to this frame, including redirects and HLS segments.
    val requests = FrameCalls(client)
    val network = OkHttpDataSource.Factory(requests)
        .setDefaultRequestProperties(channel.requestHeaders())
        .setUserAgent(agent?.takeUnless { it == HttpClients.defaultUserAgent }
            ?: "ColossusTV/${app.tiviate.BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.RELEASE})")
    val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
    )
    val sources = DefaultMediaSourceFactory(DataSource.Factory {
        val upstream = network.createDataSource()
        if (StreamType.lengthIsMadeUp(channel.streamUrl)) LengthUnknown(upstream) else upstream
    }, extractors)
    val buffer = DefaultLoadControl.Builder().setBufferDurationsMs(700, 1800, 150, 300)
        .setTargetBufferBytes(3 * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(false).build()
    val texture = SurfaceTexture(false)
    val surface = Surface(texture)
    var decoder: ExoPlayer? = null
    try {
        val player = ExoPlayer.Builder(context).setLooper(handler.looper)
            .setMediaSourceFactory(sources).setLoadControl(buffer).build()
        decoder = player
        player.volume = 0f
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setMaxVideoSize(960, 540).setForceLowestBitrate(true).build()
        player.setVideoSurface(surface)
        player.setMediaItem(MediaItem.Builder().setUri(channel.streamUrl)
            .setMimeType(DrmSupport.mime(channel.manifestType) ?: StreamType.mimeFromUrl(channel.streamUrl)).build())
        return suspendCancellableCoroutine { result ->
            result.invokeOnCancellation { requests.cancel() }
            fun finish(image: Bitmap?) {
                if (result.isActive) result.resumeWith(Result.success(image))
            }
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) = finish(null)
                override fun onRenderedFirstFrame() {
                    if (!result.isActive) return
                    val size = player.videoSize
                    val aspect = if (size.width > 0 && size.height > 0)
                        size.width * size.pixelWidthHeightRatio / size.height else 16f / 9
                    val width = minOf(512, (288 * aspect).toInt()).coerceAtLeast(1)
                    val height = (width / aspect).toInt().coerceIn(1, 288)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        PixelCopy.request(surface, bitmap, { code ->
                            finish(bitmap.takeIf { code == PixelCopy.SUCCESS })
                        }, handler)
                    } catch (_: IllegalArgumentException) {
                        finish(null)
                    }
                }
            })
            // A paused player renders its first frame as soon as its video decoder is ready.
            player.playWhenReady = false
            player.prepare()
        }
    } finally {
        requests.cancel()
        try { decoder?.release() } finally { surface.release(); texture.release() }
    }
}

private class FrameCalls(private val client: OkHttpClient) : Call.Factory {
    private var closed = false
    private val calls = mutableListOf<Call>()

    @Synchronized override fun newCall(request: okhttp3.Request): Call =
        client.newCall(request).also { if (closed) it.cancel() else calls.add(it) }

    @Synchronized fun cancel() {
        closed = true
        calls.forEach { it.cancel() }
        calls.clear()
    }
}
