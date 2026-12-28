package app.tiviate.ui.components

import org.junit.Assert.*
import org.junit.Test

class GuideLogoMatteTest {
    private val blue = 0xff147ecb.toInt()
    private fun badge() = IntArray(24 * 16) { i ->
        val x = i % 24
        val y = i / 24
        if (x in 3..20 && y in 3..12 && !(x in 9..13 && y in 5..10)) blue else -1
    }

    @Test fun keepsWhiteLetteringInsideAWideLogo() {
        val pixels = badge()
        assertTrue(GuideLogoMatte.clearWhiteBorder(pixels, 24, 16))
        assertEquals(0, pixels.first())
        assertEquals(0, pixels[8 * 24 + 22])
        assertEquals(blue, pixels[8 * 24 + 5])
        assertEquals(-1, pixels[8 * 24 + 11])
    }

    @Test fun leavesTransparentAndDarkMarksAlone() {
        for (image in listOf(badge().also { it[74] = 0 }, badge().also { it[0] = blue },
            badge().map { if (it == blue) 0xff161616.toInt() else it }.toIntArray(), IntArray(384) { -1 })) {
            val copy = image.copyOf()
            assertFalse(GuideLogoMatte.clearWhiteBorder(image, 24, 16))
            assertArrayEquals(copy, image)
        }
    }

    @Test fun softensTheOuterBoundaryWithoutFloodingTheCentre() {
        val pixels = badge()
        pixels[5 * 24 + 2] = 0xffb0cce0.toInt()
        assertTrue(GuideLogoMatte.clearWhiteBorder(pixels, 24, 16))
        assertTrue(pixels[5 * 24 + 2] ushr 24 in 1..254)
        assertEquals(-1, pixels[5 * 24 + 10])
    }

    @Test fun keepsTheOriginalBoundsOfWideAndTallLogosWithOffWhiteCorners() {
        for ((width, height) in listOf(48 to 16, 16 to 48, 24 to 24)) {
            val pixels = IntArray(width * height) { i ->
                if (i % width in 2 until width - 2 && i / width in 2 until height - 2) blue
                else 0xfffffcf4.toInt()
            }
            val before = pixels.map { it == blue }
            assertTrue(GuideLogoMatte.clearWhiteBorder(pixels, width, height))
            assertEquals(before, pixels.map { it != 0 })
        }
    }
}
