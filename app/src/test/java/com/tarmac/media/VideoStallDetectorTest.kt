package com.tarmac.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStallDetectorTest {
    private val detector = VideoStallDetector()

    @Test fun healthyStreamAndStaticDesktopDoNotReset() {
        repeat(3600) {
            assertFalse(detector.input(it * 17L))
            detector.output()
        }
        assertFalse(detector.input(95_000L))
        repeat(60) { assertFalse(detector.input(95_000L + it * 17L)) }
    }

    @Test fun stalledDecoderIsDetectedEvenWhenItsQueueIsFull() {
        repeat(150) { assertFalse(detector.input(it * 20L)) }
        assertTrue(detector.input(3000L))
        detector.output()
        assertFalse(detector.input(3020L))
    }

    @Test fun gapDuringBacklogRestartsObservation() {
        repeat(140) { assertFalse(detector.input(it * 20L)) }
        assertFalse(detector.input(35_000L))
        repeat(40) { assertFalse(detector.input(35_020L + it * 20L)) }
    }
}
