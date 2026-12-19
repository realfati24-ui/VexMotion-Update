package com.vexmotion.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectNamesTest {
    @Test fun blankBecomesDefault() = assertEquals(ProjectNames.DEFAULT, ProjectNames.sanitize("   "))
    @Test fun trimsAndCollapsesSpaces() = assertEquals("Video baru", ProjectNames.sanitize("  Video    baru "))
    @Test fun truncatesToMax() = assertEquals(ProjectNames.MAX, ProjectNames.sanitize("x".repeat(200)).length)
    @Test fun copyNameKeepsSuffixWithinLimit() {
        val n = ProjectNames.copyName("y".repeat(100))
        assertTrue(n.endsWith(" (salinan)"))
        assertTrue(n.length <= ProjectNames.MAX)
    }
}
