package com.vexmotion.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VexCodecTest {
    @Test fun roundTrip() {
        val doc = testDoc("Proyek Saya")
        assertEquals(doc, VexCodec.decode(VexCodec.encode(doc)))
    }

    @Test fun rejectsGarbage() {
        assertTrue(runCatching { VexCodec.decode("bukan json") }.exceptionOrNull() is InvalidVexFile)
        assertTrue(runCatching { VexCodec.decode("{}") }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun rejectsNewerVersion() {
        val text = VexCodec.encode(testDoc().copy(formatVersion = 99))
        assertTrue(runCatching { VexCodec.decode(text) }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun rejectsInvalidSettingsAndUnsafeId() {
        val bad1 = VexCodec.encode(testDoc().copy(width = 0))
        val bad2 = VexCodec.encode(testDoc(id = "../etc"))
        assertTrue(runCatching { VexCodec.decode(bad1) }.exceptionOrNull() is InvalidVexFile)
        assertTrue(runCatching { VexCodec.decode(bad2) }.exceptionOrNull() is InvalidVexFile)
    }

    @Test fun ignoresUnknownFields() {
        val text = VexCodec.encode(testDoc()).replaceFirst("{", "{\"fieldMasaDepan\": 123,")
        assertEquals(testDoc(), VexCodec.decode(text))
    }
}
