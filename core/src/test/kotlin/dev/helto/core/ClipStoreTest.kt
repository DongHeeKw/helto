package dev.helto.core

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClipStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun originalIsPrivateUntilPublishedWithItsHashAndCanBeDeleted() {
        val store = ClipStore(folder.root)
        val clip = store.create(Origin.CAMERA)
        clip.video.writeText("abc")
        clip.samples.writeText("sample")
        assertTrue(store.list().isEmpty())
        val saved = store.publish(clip)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", saved.source.sha256)
        assertEquals("abc", saved.video.readText())
        assertEquals(saved, store.list().single())
        assertTrue(store.delete(saved))
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun processRestartRetainsInterruptedOriginalButDiscardsPartialImports() {
        val store = ClipStore(folder.root)
        store.create(Origin.GALLERY).video.writeText("partial")
        store.create(Origin.CAMERA).video.writeText("interrupted")
        val reopened = ClipStore(folder.root)
        reopened.recover()
        reopened.recover()
        val recovered = reopened.list().single()
        assertTrue(recovered.source.interrupted)
        assertEquals("interrupted", recovered.video.readText())
        assertEquals(1, folder.root.listFiles()!!.size)
    }

    @Test fun emptyMediaIsNeverPublished() {
        val store = ClipStore(folder.root)
        val clip = store.create(Origin.CAMERA)
        clip.video.createNewFile()
        assertThrows(IllegalArgumentException::class.java) { store.publish(clip) }
        store.recover()
        assertTrue(store.list().isEmpty())
    }
}
