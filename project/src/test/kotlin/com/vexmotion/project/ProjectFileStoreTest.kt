package com.vexmotion.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProjectFileStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun writeReadOverwriteLeavesNoTempFiles() {
        val dir = tmp.newFolder("p")
        val store = ProjectFileStore(dir)
        store.write(testDoc("A"))
        store.write(testDoc("B"))
        assertEquals("B", store.read("id-1").name)
        assertEquals(listOf("id-1"), store.listIds())
        assertTrue(dir.list()!!.none { it.endsWith(".tmp") })
    }

    @Test fun deleteRemovesFile() {
        val store = ProjectFileStore(tmp.newFolder("p"))
        store.write(testDoc())
        assertTrue(store.delete("id-1"))
        assertTrue(store.listIds().isEmpty())
    }

    @Test fun cleanTempRemovesInterruptedWrites() {
        val dir = tmp.newFolder("p")
        val store = ProjectFileStore(dir)
        java.io.File(dir, "id-9.vex.tmp").writeText("setengah")
        store.cleanTemp()
        assertFalse(java.io.File(dir, "id-9.vex.tmp").exists())
    }

    @Test fun rejectsUnsafeId() {
        val store = ProjectFileStore(tmp.newFolder("p"))
        assertTrue(runCatching { store.read("../rahasia") }.exceptionOrNull() is IllegalArgumentException)
    }
}

class ProjectFileStoreMediaTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun deleteAlsoRemovesMediaFolder() {
        val store = ProjectFileStore(tmp.newFolder("p"))
        store.write(testDoc())
        val m = store.mediaDir("id-1").apply { mkdirs() }
        java.io.File(m, "a.mp4").writeText("x")
        store.delete("id-1")
        assertFalse(m.exists())
    }

    @Test fun mediaFolderIsNotListedAsProject() {
        val store = ProjectFileStore(tmp.newFolder("p"))
        store.write(testDoc())
        store.mediaDir("id-1").mkdirs()
        assertEquals(listOf("id-1"), store.listIds())
    }
}
