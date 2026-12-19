package com.vexmotion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRateTest {
    @Test fun oneSecondAt24fpsIsFrame24() {
        assertEquals(24L, FrameRate.FPS_24.timeToFrame(TimeUs(1_000_000)))
        assertEquals(TimeUs(1_000_000), FrameRate.FPS_24.frameToTime(24))
    }

    @Test fun snapRoundsToNearestFrameAt30fps() {
        assertEquals(TimeUs(33_333), FrameRate.FPS_30.snap(TimeUs(40_000)))
        assertEquals(TimeUs(0), FrameRate.FPS_30.snap(TimeUs(10_000)))
    }

    @Test fun ntscRateIsExact() {
        val ntsc = FrameRate(30000, 1001)
        assertEquals(TimeUs(1_001_000), ntsc.frameToTime(30))
        assertEquals(30L, ntsc.timeToFrame(TimeUs(1_001_000)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroFrameRate() { FrameRate(0) }
}
