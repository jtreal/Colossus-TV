package app.tiviate.ui.guide

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tiviate.data.AppSettings
import app.tiviate.data.Parental
import app.tiviate.data.db.ChannelEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class GuidePreviewTest {
    private val channel = ChannelEntity(
        id = 1, playlistId = 1, stableKey = "one", number = 1, name = "Test", groupName = "Test",
        logoUrl = null, streamUrl = "https://example.invalid/test.ts", tvgId = null, tvgName = null,
        userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null,
        sortIndex = 1, syncStamp = 1
    )
    private val settings = AppSettings()

    @Test fun onlyEligibleChannelsUseTheDecoder() {
        assertTrue(canFetchGuideFrame(channel, settings, false))
        for (c in listOf(channel.copy(hidden = true), channel.copy(drmScheme = "widevine"),
            channel.copy(drmLicense = "protected"), channel.copy(manifestType = "dash"),
            channel.copy(streamUrl = "file:///test.ts"))) {
            assertFalse(canFetchGuideFrame(c, settings, true))
        }
        for (s in listOf(settings.copy(guideStills = false), settings.copy(guideOverlay = true),
            settings.copy(alwaysExternalPlayer = true))) {
            assertFalse(canFetchGuideFrame(channel, s, true))
        }
    }

    @Test fun respectsLockedChannelsGroupsAndPlaylists() {
        val pin = settings.copy(pinHash = "set")
        for (s in listOf(pin.copy(lockedPlaylists = setOf("1")),
            pin.copy(lockedGroups = setOf(Parental.groupKey(1, "Test"))),
            pin.copy(lockedChannels = setOf(Parental.channelKey(channel))))) {
            assertFalse(canFetchGuideFrame(channel, s, false))
            assertTrue(canFetchGuideFrame(channel, s, true))
        }
    }

    @Test fun aShortVisitNeverOpensTheStream() = runTest {
        val previews = GuideStills()
        val job = async { previews.load(channel) { error("should not fetch while scrolling") } }
        advanceTimeBy(1799)
        previews.stop()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test fun pressingOkCancelsAnInFlightCapture() = runTest {
        val previews = GuideStills()
        var open = false
        val job = async { previews.load(channel) {
            open = true
            try { awaitCancellation() } finally { open = false }
        } }
        advanceTimeBy(1800)
        runCurrent()
        assertTrue(open)
        previews.stop()
        job.join()
        assertFalse(open)
    }

    @Test fun reusesOnlyASuccessfulFrameFromThisPlaylist() = runTest {
        val previews = GuideStills()
        val frame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        assertNull(previews.load(channel) { null })
        assertSame(frame, previews.load(channel) { frame })
        assertSame(frame, previews.load(channel) { error("should use cached frame") })
        assertNull(previews.load(channel.copy(playlistId = 2)) { null })
    }

    @Test fun guideLabelsUseTheSuppliedClockAndTimeZone() {
        val format = SimpleDateFormat("HH:mm", Locale.UK).apply { timeZone = TimeZone.getTimeZone("GMT+02:00") }
        val times = GuideTimes(format)
        assertEquals("02:00", times.label(0))
        assertEquals("02:30", times.label(1_800_000))
        repeat(120) { times.label(it * 60_000L) }
        assertEquals("02:00", times.label(0))
    }
}
