/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val A = "a.png"
private val CASTLES = mapOf(CASTLE_PAGE to CASTLE)

/** The list of all originals, which the app fills by itself. */
@RunWith(RobolectricTestRunner::class)
class OriginalsTest : AppTest() {

    @Test
    fun `an image joins the originals once a coloring page of it is saved, not before`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        doAndWait { model.save(sharedImage()) }
        assertEquals(emptyList<String>(), originals())

        model.makeColoringPage(model.screen as Screen.Shared)
        waitUntil { imageOnScreen != null }
        doAndWait { model.save(newColoringPage()) }

        assertEquals(listOf(CASTLE), originals())
        val allImages = model.contents.images.map { it.name }.toSet()
        assertEquals(setOf(CASTLE, CASTLE_PAGE), allImages)
    }

    @Test
    fun `an original stays in the list when its coloring page is deleted`() {
        useFolderWith(originals = CASTLES)

        model.askToDelete(setOf(CASTLE_PAGE))
        doAndWait { model.confirmDeletion() }

        assertEquals(listOf(CASTLE), originals())
    }

    @Test
    fun `selecting takes only originals, and they can be added to any collection`() {
        useFolderWith("Frozen" to emptyList(), others = listOf(A), originals = CASTLES + (OLAF_PAGE to OLAF))
        model.openOriginals()
        model.startSelecting()
        model.toggle(A)
        model.selectAll()

        assertEquals(setOf(CASTLE, OLAF), model.selectionOn(Screen.Originals))
        assertEquals(listOf("Frozen"), model.offeredCollections.map { it.name })
        doAndWait { model.addTo("Frozen", ImagesToAdd.InFolder(model.selected)) }

        assertEquals(setOf(CASTLE, OLAF), collections()["Frozen"]!!.toSet())
        assertNull(model.selectionOn(Screen.Originals))
    }

    @Test
    fun `Back from an opened original returns to the list`() {
        useFolderWith(originals = CASTLES)
        model.openOriginals()
        model.openKept(CASTLE)

        assertNull(model.collectionOnScreen)
        model.back()

        assertEquals(Screen.Originals, model.screen)
    }

    @Test
    fun `the list closes when its last image is deleted, as it is hidden from then on`() {
        useFolderWith(originals = CASTLES + (OLAF_PAGE to OLAF))
        model.openOriginals()

        model.askToDelete(setOf(CASTLE))
        doAndWait { model.confirmDeletion() }
        assertEquals(Screen.Originals, model.screen)
        model.openKept(OLAF)
        model.askToDelete(setOf(OLAF))
        doAndWait { model.confirmDeletion() }

        assertEquals(emptyList<String>(), originals())
        assertEquals(Screen.Collections, model.screen)
    }

    private fun originals() = model.contents.originals.map { it.name }
}
