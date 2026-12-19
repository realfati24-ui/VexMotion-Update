@file:OptIn(ExperimentalCoroutinesApi::class)

package com.vexmotion.project

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AutosaveManagerTest {
    @Test fun debounceSavesOnlyLatest() = runTest {
        val saved = mutableListOf<String>()
        val m = AutosaveManager(this, 2_000) { saved += it.name }
        m.submit(testDoc("a"))
        advanceTimeBy(1_000)
        m.submit(testDoc("b"))
        advanceTimeBy(1_999)
        assertEquals(emptyList<String>(), saved)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("b"), saved)
    }

    @Test fun flushSavesImmediatelyAndOnlyOnce() = runTest {
        val saved = mutableListOf<String>()
        val m = AutosaveManager(this, 2_000) { saved += it.name }
        m.submit(testDoc("x"))
        m.flush()
        assertEquals(listOf("x"), saved)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("x"), saved)
    }

    @Test fun flushWithoutPendingDoesNothing() = runTest {
        val saved = mutableListOf<String>()
        AutosaveManager(this, 2_000) { saved += it.name }.flush()
        assertEquals(emptyList<String>(), saved)
    }
}
