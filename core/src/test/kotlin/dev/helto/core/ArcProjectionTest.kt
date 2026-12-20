package dev.helto.core

import org.junit.Assert.*
import org.junit.Test

class ArcProjectionTest {
    private val path = listOf(ArcPoint(0.0, 1.0), ArcPoint(.25, .25), ArcPoint(.5, 0.0),
        ArcPoint(.75, .25), ArcPoint(1.0, 1.0))
    private val hint = ArcHint(1200, path, aspectRatio = 2.0)

    @Test fun estimatedPointsStayInsideTheLetterboxedVideo() {
        val points = hint.projectedPath(400, 400, 1200, playing = false)
        assertEquals(ArcPoint(0.0, 300.0), points.first())
        assertEquals(ArcPoint(200.0, 100.0), points[2])
        assertEquals(ArcPoint(400.0, 300.0), points.last())
        val portrait = hint.copy(aspectRatio = .5).projectedPath(600, 300, 1200, false)
        assertEquals(ArcPoint(225.0, 300.0), portrait.first())
        assertEquals(ArcPoint(375.0, 300.0), portrait.last())
    }

    @Test fun movingAwayPlayingOrMissingLayoutHidesTheEstimate() {
        assertTrue(hint.projectedPath(320, 240, 1201, false).isEmpty())
        assertTrue(hint.projectedPath(320, 240, 1200, true).isEmpty())
        assertTrue(hint.projectedPath(0, 0, 1200, false).isEmpty())
    }
}
