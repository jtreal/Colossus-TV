// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

internal enum class WebCommand { PLAY, PAUSE, TOGGLE }

internal fun webCommand(key: Int): WebCommand? = when (key) {
    KeyEvent.KEYCODE_MEDIA_PLAY -> WebCommand.PLAY
    KeyEvent.KEYCODE_MEDIA_PAUSE -> WebCommand.PAUSE
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> WebCommand.TOGGLE
    else -> null
}

/** A session only while this embed is foreground. Fire OS can deliver a media key either to the
 * focused view or to a media session. Handle a down once and consume repeats and releases. */
internal class WebMediaControls(private val web: WebView) {
    private var session: MediaSession? = null
    private val nested = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    private var state = PlaybackState.STATE_NONE
    private var request = 0

    // A provider may use an HTTPS player in a child frame. Send just a media command down the
    // visible player path. No JS-to-Android interface, URLs, page data or credentials are shared.
    // The handler exists only in this dedicated player WebView, and only for its lifetime.
    fun installFrameControls() {
        if (!nested) return
        WebViewCompat.addDocumentStartJavaScript(web, """
            (() => {
                if (window === top || location.protocol !== 'https:') return;
                const control = $CONTROL;
                window.addEventListener('message', event => {
                    if (event.source !== parent || !event.origin.startsWith('https://')) return;
                    const action = event.data?.colossusMedia;
                    const id = event.data?.id;
                    if (!Number.isSafeInteger(id)) return;
                    if (action === 'PLAY' || action === 'PAUSE' || action === 'TOGGLE') control(action, true, id);
                });
            })()
        """.trimIndent(), setOf("*"))
    }

    fun start() {
        session = MediaSession(web.context, "Colossus web player").apply {
            setCallback(object : MediaSession.Callback() {
                @Suppress("DEPRECATION")
                override fun onMediaButtonEvent(intent: Intent): Boolean {
                    val key = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                    return handle(key)
                }
                override fun onPlay() = send(WebCommand.PLAY)
                override fun onPause() = send(WebCommand.PAUSE)
            })
            isActive = true
        }
        report(state)
    }

    fun stop() {
        session?.run { isActive = false; setCallback(null); release() }
        session = null
    }

    private fun report(next: Int, reason: String? = null) {
        state = next
        session?.setPlaybackState(PlaybackState.Builder()
            .apply { if (reason != null) setErrorMessage(reason) }
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
            .setState(next,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (next == PlaybackState.STATE_PLAYING) 1f else 0f).build())
    }

    fun handle(event: KeyEvent): Boolean {
        val action = webCommand(event.keyCode) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) send(action)
        return true
    }

    fun send(action: WebCommand) {
        val active = session ?: return
        val id = ++request
        if (!nested) {
            // Older WebViews may have no child-frame control API.
            web.requestFocus()
            val key = when (action) {
                WebCommand.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                WebCommand.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                WebCommand.TOGGLE -> KeyEvent.KEYCODE_SPACE
            }
            web.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            web.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            return
        }
        web.evaluateJavascript("($CONTROL)('${action.name}', $nested, $id)", null)
        // A forwarded button press is not proof that the video is playing. Acknowledge only a
        // confirmed pause or an advancing video clock. Never poll once the player has closed.
        fun check(attempt: Int) {
            web.postDelayed({
                if (session !== active || id != request) return@postDelayed
                web.evaluateJavascript("window.colossusTransport?.id === $id ? window.colossusTransport.state : null") { result ->
                    if (session !== active || id != request) return@evaluateJavascript
                    val status = result.trim('"')
                    when (status) {
                        "playing" -> report(PlaybackState.STATE_PLAYING)
                        "paused" -> report(PlaybackState.STATE_PAUSED)
                        "blocked" -> report(PlaybackState.STATE_ERROR, "The web player needs a direct Play press")
                        "failed" -> report(PlaybackState.STATE_ERROR, "The web player could not resume")
                        else -> {
                            if (attempt < 4) check(attempt + 1)
                            else report(PlaybackState.STATE_BUFFERING)
                        }
                    }
                    if (app.tiviate.BuildConfig.APPLICATION_ID.endsWith(".testbed") &&
                        status in setOf("playing","paused","blocked","failed","missing","waiting","forwarded","stalled")) {
                        android.util.Log.i("ColossusControls", "${action.name} $status")
                    }
                }
            }, 180L shl attempt)
        }
        check(0)
    }
}

private val CONTROL = """
    (action, canForward, id) => {
        const report = state => {
            if (window === top) {
                if (!window.colossusTransport || window.colossusTransport.id <= id) window.colossusTransport = {id, state};
            }
            else parent.postMessage({colossusReply: state, id}, '*');
        };
        const area = v => v.clientWidth * v.clientHeight;
        const visible = v => area(v) > 0 && getComputedStyle(v).visibility !== 'hidden';
        const video = Array.from(document.querySelectorAll('video')).filter(visible)
            .sort((a,b) => (a.paused - b.paused) || (area(b) - area(a)))[0];
        const frame = canForward && Array.from(document.querySelectorAll('iframe')).filter(visible)
            .sort((a,b) => area(b) - area(a))[0];
        if (frame && frame.contentWindow && (!video || (video.paused && area(frame) > area(video)))) {
            const reply = event => {
                if (event.source !== frame.contentWindow || event.data?.id !== id) return;
                const state = event.data?.colossusReply;
                if (['playing','paused','blocked','failed','waiting','missing','stalled'].includes(state)) report(state);
            };
            window.addEventListener('message', reply);
            setTimeout(() => window.removeEventListener('message', reply), 5500);
            report('forwarded');
            frame.contentWindow.postMessage({colossusMedia: action, id}, '*');
            return;
        }
        if (!video) { report('missing'); return; }
        const play = action === 'PLAY' || (action === 'TOGGLE' && (video.paused || video.ended));
        if (!play) { video.pause(); report(video.paused ? 'paused' : 'waiting'); return; }
        const start = video.currentTime;
        report('waiting');
        video.play().then(() => {
            let checks = 0;
            const verify = () => {
                if (video.paused) report('paused');
                else if (video.currentTime > start) report('playing');
                else if (++checks < 16) setTimeout(verify, 250);
                else report('stalled');
            };
            verify();
        }).catch(error => report(error.name === 'NotAllowedError' ? 'blocked' : 'failed'));
    }
""".trimIndent()
