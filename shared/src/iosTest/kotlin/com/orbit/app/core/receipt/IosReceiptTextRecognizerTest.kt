package com.orbit.app.core.receipt

import com.orbit.app.domain.model.RecognisedLine
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Vision itself reads nothing in the standalone simulator the tests run in, so this checks how its answer becomes a
 * [RecognisedLine]: the same pixels, y down, and clockwise angle as ML Kit's.
 */
class IosReceiptTextRecognizerTest {
    @Test
    fun aLineBecomesPixelsWithYDown() {
        val line = recognisedLine("TOTAL 12,40", VisionBox(0.1, 0.2, 0.5, 0.1), 0.1 to 0.3, 0.6 to 0.3, 800.0, 400.0)

        assertEquals(RecognisedLine("TOTAL 12,40", 80f, 280f, 480f, 320f, 0f), line)
    }

    @Test
    fun aLineThatFallsToTheRightTurnsClockwise() {
        // In pixels the top edge runs 400 right and 200 down: atan(1/2).
        val line = recognisedLine("x", VisionBox(0.0, 0.0, 1.0, 1.0), 0.0 to 1.0, 0.5 to 0.5, 800.0, 400.0)

        assertEquals(26.565f, line.angle, absoluteTolerance = 0.01f)
    }
}
