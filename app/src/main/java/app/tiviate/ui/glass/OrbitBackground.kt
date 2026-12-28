// Colossus TV. GPL-3.0.
package app.tiviate.ui.glass

import android.animation.ValueAnimator
import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.EGL14 as E
import android.opengl.EGLConfig
import android.opengl.GLES30 as G
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.tiviate.data.AppSettings
import app.tiviate.ui.LocalScreenActive
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The HTML export and Android share all four shader sources. No browser or networking on TV. */
@Composable
internal fun BoxScope.HomeBackdrop(settings: AppSettings): Boolean {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduced = remember(lifecycle) {
        if (Build.VERSION.SDK_INT >= 26) !ValueAnimator.areAnimatorsEnabled()
        else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var failed by remember(settings.homeParticles) { mutableStateOf(false) }
    if (!settings.homeParticles || !settings.animations || reduced || failed) return false
    Box(Modifier.matchParentSize().background(Color(0xff020615))) {
        if (lifecycle == Lifecycle.State.RESUMED && LocalScreenActive.current) {
            AndroidView(
                factory = { OrbitView(it) { failed = true } },
                onRelease = { it.stop() },
                modifier = Modifier.fillMaxSize().testTag("home_orbit")
            )
        }
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Color(0x30010617), .085f to Color(0xa0030a22), .34f to Color(0x6603081b),
            .63f to Color.Transparent
        )).background(Brush.verticalGradient(0f to Color(0x20031027), .16f to Color.Transparent,
            .69f to Color.Transparent, .82f to Color(0x29010a24), 1f to Color.Transparent)))
    }
    return true
}

private class OrbitView(context: android.content.Context, val unavailable: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var drawing: OrbitThread? = null

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    fun stop() {
        drawing?.running = false
        drawing = null
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
        stop()
        // Cap fill rate on 4K TVs. Text and controls stay at native resolution.
        val factor = minOf(1.0, sqrt(900000.0 / (w.toDouble() * h).coerceAtLeast(1.0)))
        texture.setDefaultBufferSize((w * factor).roundToInt().coerceAtLeast(1), (h * factor).roundToInt().coerceAtLeast(1))
        val renderer = OrbitThread(texture, context.assets) { source ->
            post { if (source === drawing) unavailable() }
        }
        drawing = renderer
        renderer.start()
    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        stop()
        return true
    }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = Unit
}

private class OrbitThread(
    private val texture: SurfaceTexture, private val assets: AssetManager,
    private val failed: (OrbitThread) -> Unit
) : Thread("ColossusOrbit") {
    @Volatile var running = true

    override fun run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        val display = E.eglGetDisplay(E.EGL_DEFAULT_DISPLAY)
        var ctx = E.EGL_NO_CONTEXT
        var surface = E.EGL_NO_SURFACE
        try {
            check(E.eglInitialize(display, null, 0, null, 0))
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attrs = intArrayOf(E.EGL_RENDERABLE_TYPE, 0x40, E.EGL_SURFACE_TYPE, E.EGL_WINDOW_BIT,
                E.EGL_RED_SIZE, 8, E.EGL_GREEN_SIZE, 8, E.EGL_BLUE_SIZE, 8, E.EGL_NONE)
            check(E.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
            ctx = E.eglCreateContext(display, configs[0], E.EGL_NO_CONTEXT,
                intArrayOf(E.EGL_CONTEXT_CLIENT_VERSION, 3, E.EGL_NONE), 0)
            check(ctx != E.EGL_NO_CONTEXT)
            if (!running) return
            surface = E.eglCreateWindowSurface(display, configs[0], texture, intArrayOf(E.EGL_NONE), 0)
            check(surface != E.EGL_NO_SURFACE && E.eglMakeCurrent(display, surface, surface, ctx))
            fun extent(key: Int): Int {
                check(E.eglQuerySurface(display, surface, key, count, 0))
                return count[0]
            }
            val w = extent(E.EGL_WIDTH)
            val h = extent(E.EGL_HEIGHT)
            val html = assets.open("colossus-orbit.html").bufferedReader().use { it.readText() }
            val sky = program(html, "sky")
            val orbit = program(html, "orbit")
            val clock = G.glGetUniformLocation(orbit, "time")
            val quality = G.glGetUniformLocation(orbit, "quality")
            G.glViewport(0, 0, w, h)
            G.glUseProgram(orbit)
            G.glUniform2f(G.glGetUniformLocation(orbit, "resolution"), w.toFloat(), h.toFloat())
            G.glBlendFunc(G.GL_ONE, G.GL_ONE)
            var groups = if (w * h < 650000) 480 else 1000
            var samples = 0
            var total = 0L
            val start = SystemClock.elapsedRealtime()
            while (running) {
                val before = SystemClock.elapsedRealtime()
                G.glDisable(G.GL_BLEND)
                G.glUseProgram(sky)
                G.glDrawArrays(G.GL_TRIANGLES, 0, 3)
                G.glEnable(G.GL_BLEND)
                G.glUseProgram(orbit)
                G.glUniform1f(clock, (before - start) * .001f)
                G.glUniform1f(quality, groups / 1000f)
                G.glDrawArrays(G.GL_POINTS, 0, groups * 100)
                check(G.glGetError() == G.GL_NO_ERROR && E.eglSwapBuffers(display, surface))
                val spent = SystemClock.elapsedRealtime() - before
                total += spent
                if (++samples == 30) {
                    if (total > 780) groups = (groups * 3 / 4).coerceAtLeast(180)
                    else if (total < 220) groups = (groups + 60).coerceAtMost(1000)
                    samples = 0
                    total = 0
                }
                // Leave GPU time for the remote, focus effects and scrolling.
                if (spent < 33 && running) sleep(33 - spent)
            }
        } catch (_: Exception) {
            if (running) failed(this)
        } finally {
            if (display != E.EGL_NO_DISPLAY) {
                E.eglMakeCurrent(display, E.EGL_NO_SURFACE, E.EGL_NO_SURFACE, E.EGL_NO_CONTEXT)
                if (surface != E.EGL_NO_SURFACE) E.eglDestroySurface(display, surface)
                if (ctx != E.EGL_NO_CONTEXT) E.eglDestroyContext(display, ctx)
                E.eglReleaseThread()
                E.eglTerminate(display)
            }
        }
    }

    private fun program(html: String, name: String): Int {
        val program = G.glCreateProgram()
        val ok = IntArray(1)
        fun attach(type: Int, suffix: String) {
            val source = html.substringAfter("id=\"$name-$suffix\"").substringAfter(">").substringBefore("</script>")
            val shader = G.glCreateShader(type)
            G.glShaderSource(shader, source)
            G.glCompileShader(shader)
            G.glGetShaderiv(shader, G.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0)
            G.glAttachShader(program, shader)
            G.glDeleteShader(shader)
        }
        attach(G.GL_VERTEX_SHADER, "v")
        attach(G.GL_FRAGMENT_SHADER, "f")
        G.glLinkProgram(program)
        G.glGetProgramiv(program, G.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0)
        return program
    }
}
