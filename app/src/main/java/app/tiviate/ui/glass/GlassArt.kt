// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.glass

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.tiviate.R
import app.tiviate.ui.ColossusMark
import app.tiviate.ui.theme.ThemeState
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.RemoteImage
import kotlin.math.roundToInt

internal val Midnight = Color(0xff071345)
internal val Mist = Color(0xffd5e6ff)
internal val GlassBackdrop = Brush.linearGradient(listOf(Color(0xff031844), Color(0xff09247a), Color(0xff331976)))
internal val Pane = Color(0x382e62df)

@Composable
internal fun Copy(
    words: String, size: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal,
    colour: Color = Color.White, lines: Int = 1, tracking: Float = 0f
) {
    Text(words, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis, style = TextStyle(
        color = colour, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.16f).sp, letterSpacing = tracking.sp
    ))
}

@Composable
internal fun Wordmark(small: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        ColossusMark(Modifier.size(if (small) 32.dp else 42.dp))
        Copy("Colossus TV", if (small) 19 else 24, weight = FontWeight.SemiBold, tracking = -.7f)
    }
}

/** A single decode for each sheet of genre covers. Both assets use four quadrants. */
internal val LocalCovers = staticCompositionLocalOf<Pair<ImageBitmap, ImageBitmap>> { error("Covers unavailable") }

@Composable
internal fun Covers(content: @Composable () -> Unit) {
    val covers = ImageBitmap.imageResource(R.drawable.colossus_genres)
    val more = ImageBitmap.imageResource(R.drawable.colossus_more_genres)
    CompositionLocalProvider(LocalCovers provides remember(covers, more) { covers to more }, content = content)
}

@Composable
internal fun Cover(genre: Int, url: String?, modifier: Modifier, wide: Boolean = false) {
    val harbour = genre !in 0..7
    val image = when {
        harbour -> ImageBitmap.imageResource(R.drawable.colossus_harbour)
        genre >= 4 -> LocalCovers.current.second
        else -> LocalCovers.current.first
    }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = if (harbour) image.width else image.width / 2
            val h = if (harbour) image.height else image.height / 2
            val ratio = size.width / size.height.coerceAtLeast(1f)
            val sw = minOf(w - 4, ((h - 4) * ratio).roundToInt()).coerceAtLeast(1)
            val sh = minOf(h - 4, ((w - 4) / ratio.coerceAtLeast(.01f)).roundToInt()).coerceAtLeast(1)
            val x = if (harbour) 0 else genre % 2 * w
            val y = if (harbour) 0 else genre % 4 / 2 * h
            val px = x + ((w - sw) * (if (harbour && wide) .75f else .5f)).roundToInt()
            val py = y + if (harbour && wide) 2 else (h - sh) / 2
            drawImage(image, srcOffset = IntOffset(px, py), srcSize = IntSize(sw, sh),
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
        }
        RemoteImage(url, Modifier.matchParentSize())
    }
}

// Keep the artwork fixed to the viewport as the rows scroll. Only the picture
// crossfades, so the contrast behind the labels stays constant during a change.
private val captionShade = Brush.horizontalGradient(
    0f to Color(0xd9021032), .26f to Color(0xb3041742), .58f to Color(0x3d071b43), .88f to Color.Transparent
)
private val rowShade = Brush.verticalGradient(
    0f to Color(0x44031232), .23f to Color.Transparent, .43f to Color(0x10031636),
    .57f to Color(0x7005163d), .76f to Color(0x86051435), 1f to Color(0xa0030d29)
)

@Composable
internal fun BoxScope.ScreenArtwork(genre: Int = -1, url: String? = null, modifier: Modifier = Modifier) {
    Crossfade(genre to url, modifier.matchParentSize(),
        animationSpec = if (ThemeState.animations) tween(280) else snap(), label = "Full screen artwork"
    ) { (category, image) ->
        Cover(category, image, Modifier.fillMaxSize(), wide = true)
    }
    Box(Modifier.matchParentSize().background(captionShade).background(rowShade))
}

@Composable
internal fun HeroShade() {
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
        0f to Color(0xff02133e), .24f to Color(0xe0091e59), .56f to Color(0x52081b59), .86f to Color.Transparent
    )).background(Brush.verticalGradient(
        0f to Color(0x73041238), .24f to Color.Transparent, .58f to Color.Transparent, 1f to Midnight
    )))
}

@Composable
internal fun Pill(
    title: String, icon: ImageVector, primary: Boolean = false, small: Boolean = false,
    modifier: Modifier = Modifier, action: () -> Unit
) {
    val ink = if (primary) Midnight else Color.White
    val shape = RoundedCornerShape(12.dp)
    FocusSurface(onClick = action, modifier = modifier.border(1.dp, Color.White.copy(.35f), shape),
        shape = shape, container = if (primary) Color.White else Color(0x66244994),
        focusedContainer = if (primary) Color(0xffc0efff) else Color(0xff154eb7), scale = 1.04f) {
        Row(Modifier.height(if (small) 46.dp else 54.dp).padding(horizontal = if (small) 18.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(if (small) 22.dp else 26.dp))
            Copy(title, if (small) 16 else 18, weight = FontWeight.SemiBold, colour = ink)
        }
    }
}

private val colours = listOf(
    listOf(Color(0xff0072df), Color(0xff1551cb), Color(0xff3029a9)),
    listOf(Color(0xff6551e9), Color(0xff5f2bc5), Color(0xff4a1899)),
    listOf(Color(0xff008caa), Color(0xff026eaa), Color(0xff06439e)),
    listOf(Color(0xffca3ca4), Color(0xff9b257e), Color(0xff641a86))
)

@Composable
internal fun GlassTile(
    index: Int, icon: ImageVector, title: String, hint: String, modifier: Modifier, small: Boolean, action: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    FocusSurface(onClick = action, modifier = modifier.border(1.dp, Color.White.copy(.22f), shape),
        container = Midnight, focusedContainer = Midnight, shape = shape, scale = 1.025f) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(colours[index % colours.size]))) {
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * 1.09f, -size.height * .42f)
                val radius = size.height * 1.15f
                for (i in 1..3) {
                    val r = radius * (.58f + i * .19f)
                    drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.White.copy(.135f)), center, r), r, center)
                    drawCircle(Color.White.copy(.12f), r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f))
                }
            }
            val inset = if (small) 15.dp else 22.dp
            Column(Modifier.fillMaxSize().padding(inset), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Icon(icon, null, Modifier.size(if (small) 29.dp else 36.dp), tint = Color.White)
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(if (small) 19.dp else 23.dp), tint = Color.White)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Copy(title, if (small) 19 else 23, weight = FontWeight.SemiBold, tracking = -.4f)
                    Copy(hint, if (small) 13 else 15, colour = Color.White.copy(.88f))
                }
            }
        }
    }
}
