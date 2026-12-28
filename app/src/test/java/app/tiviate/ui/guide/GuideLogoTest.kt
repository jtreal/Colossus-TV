package app.tiviate.ui.guide

import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class GuideLogoTest {
    @Test fun wideTvAndSmallPreviewLeaveSpaceForTheSynopsis() {
        for (height in listOf(104, 178, 260)) {
            val slot = requireNotNull(guideLogoWidth(572.dp, height.dp, tablet = false))
            assertTrue(slot <= height.dp && slot <= 184.dp)
            assertTrue(572.dp - slot - 20.dp >= 240.dp)
            assertTrue(slot * .82f > 56.dp)
            assertTrue(slot * .82f * 1.2f <= slot)
        }
    }

    @Test fun narrowGuidesAndTabletsKeepTheirOriginalCompactHeader() {
        assertNull(guideLogoWidth(360.dp, 178.dp, tablet = false))
        assertNull(guideLogoWidth(650.dp, 178.dp, tablet = true))
        assertNull(guideLogoWidth(650.dp, 0.dp, tablet = false))
    }
}
