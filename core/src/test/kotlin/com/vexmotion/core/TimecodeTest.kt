package com.vexmotion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TimecodeTest {
    @Test fun framesWithinSecond() =
        assertEquals("00:01:12", formatTimecode(FrameRate.FPS_24.frameToTime(36), FrameRate.FPS_24))

    @Test fun minutesRollOver() =
        assertEquals("01:00:00", formatTimecode(TimeUs(60_000_000), FrameRate.FPS_30))

    @Test fun ntscUsesNominalRate() {
        val ntsc = FrameRate(30000, 1001)
        assertEquals("00:01:00", formatTimecode(ntsc.frameToTime(30), ntsc))
    }

    @Test fun negativeClampsToZero() =
        assertEquals("00:00:00", formatTimecode(TimeUs(-5), FrameRate.FPS_30))
}
