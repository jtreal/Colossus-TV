// Colossus TV. GPL-3.0.
package app.tiviate.ui.components

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

/** A few stations supply coloured logos on a solid white canvas. Only change the
 * decoded guide copy. The original artwork and the smaller grid logos stay intact. */
internal object GuideLogoMatte : Transformation() {
    override val cacheKey = "colossus.guide.logo.transparent-edges.v2"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width
        val h = input.height
        if (w !in 8..768 || h !in 8..768) return input
        if (!white(input.getPixel(0, 0)) || !white(input.getPixel(w - 1, 0)) ||
            !white(input.getPixel(0, h - 1)) || !white(input.getPixel(w - 1, h - 1))) return input
        val pixels = IntArray(w * h)
        input.getPixels(pixels, 0, w, 0, 0, w, h)
        if (!clearWhiteBorder(pixels, w, h)) return input
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).apply { density = input.density }
    }

    private fun minimum(pixel: Int) = minOf(pixel ushr 16 and 255, pixel ushr 8 and 255, pixel and 255)
    // A compressed white corner can pick up a slight tint from adjacent artwork.
    // Apply the same near-white threshold to both the corner check and the fill.
    private const val WHITE_FLOOR = 232
    private fun white(pixel: Int) = pixel ushr 24 == 255 && minimum(pixel) >= WHITE_FLOOR

    internal fun clearWhiteBorder(pixels: IntArray, w: Int, h: Int): Boolean {
        if (w < 2 || h < 2 || w * h != pixels.size) return false
        if (!white(pixels[0]) || !white(pixels[w - 1]) ||
            !white(pixels[pixels.size - w]) || !white(pixels.last())) return false
        // Leave existing transparency, dark wordmarks and monochrome artwork alone.
        var colour = 0
        var dark = 0
        for (pixel in pixels) {
            if (pixel ushr 24 != 255) return false
            val peak = maxOf(pixel ushr 16 and 255, pixel ushr 8 and 255, pixel and 255)
            if (peak < 96) dark++
            if (peak >= 130 && peak - minimum(pixel) >= 60) colour++
        }
        if (colour < pixels.size / 12 || dark > colour / 3) return false

        // Four-way fill from the perimeter keeps white letters inside a badge.
        // Zero alpha is also our visited flag, so every pixel is queued at most once.
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        fun visit(i: Int) {
            val p = pixels[i]
            if (p ushr 24 != 255) return
            val min = minimum(p)
            if (min >= WHITE_FLOOR) {
                pixels[i] = 0
                queue[tail++] = i
            } else if (min > 150) {
                // Undo the white blend on the anti-aliased boundary.
                val a = (WHITE_FLOOR - min) * 255 / (WHITE_FLOOR - 150)
                fun unblend(v: Int) = ((v - 255 + a) * 255 / a).coerceIn(0, 255)
                pixels[i] = (a shl 24) or (unblend(p ushr 16 and 255) shl 16) or
                    (unblend(p ushr 8 and 255) shl 8) or unblend(p and 255)
            }
        }
        for (x in 0 until w) { visit(x); visit(pixels.size - w + x) }
        for (y in 1 until h - 1) { visit(y * w); visit(y * w + w - 1) }
        while (head < tail) {
            val i = queue[head++]
            if (i % w != 0) visit(i - 1)
            if (i % w != w - 1) visit(i + 1)
            if (i >= w) visit(i - w)
            if (i + w < pixels.size) visit(i + w)
        }
        return true
    }
}
