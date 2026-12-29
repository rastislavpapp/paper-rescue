/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.util.Size
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val LIST = "collections.json"

/** What the user can do with an image that another app shared. */
@RunWith(RobolectricTestRunner::class)
class SharedImageTest : AppTest() {

    // Opening

    @Test
    fun `a shared image is shown as it is, and nothing is stored`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))

        assertTrue(model.screen is Screen.Shared)
        assertTrue(redImage().sameAs(imageOnScreen))
        assertNull(model.keptAs(model.screen as Screen.Shared))
        assertEquals(emptySet<String>(), folder.names)
    }

    @Test
    fun `a rotation does not open the shared image again`() {
        val castle = images.add(CASTLE, redImage())
        receive(castle)
        val shared = model.screen
        makeColoringPage()
        val coloringPage = model.screen

        model.openSharedImage(castle)

        assertEquals(listOf(Screen.Start, shared, coloringPage), model.screens)
    }

    @Test
    fun `a shared image that cannot be opened leads to the start with a message`() {
        model.openSharedImage(images.addBroken("broken"))
        waitUntil { model.screen == Screen.Start }

        assertEquals(R.string.open_failed, model.message?.text)
        assertEquals(listOf(Screen.Start), model.backStack)
    }

    @Test
    fun `sharing without an image shows a message`() {
        model.openSharedImage(null)

        assertEquals(R.string.open_failed, model.message?.text)
        assertEquals(listOf(Screen.Start), model.backStack)
    }

    // Keeping

    @Test
    fun `saving asks for a folder, then stores an exact copy, which is no original yet`() {
        val castle = images.add(CASTLE, redImage())
        receive(castle)
        val shared = model.screen as Screen.Shared

        model.save(sharedImage())
        waitUntil { model.folderNeeded }
        pickFolder()

        assertEquals(setOf(CASTLE), folder.names)
        assertArrayEquals(images.bytes(castle), folder.bytes(CASTLE))
        assertFalse(model.contents.image(CASTLE)!!.isOriginal)
        assertEquals(R.string.saved, model.message?.text)
        assertSame(shared, model.screen)
        assertEquals(CASTLE, model.keptAs(shared))
    }

    @Test
    fun `an image that is in the folder under another name is not stored again`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        folder.gain("holiday.png", images.bytes(castle))
        receive(castle)

        doAndWait { model.save(sharedImage()) }

        assertEquals(setOf("holiday.png"), folder.names)
        assertEquals(R.string.already_saved, model.message?.text)
        assertEquals("holiday.png", model.keptAs(model.screen as Screen.Shared))
    }

    @Test
    fun `a taken name gets a number`() {
        useFolder()
        folder.gain(CASTLE, tallerImage())
        receive(images.add(CASTLE, redImage()))

        doAndWait { model.save(sharedImage()) }

        assertEquals(setOf(CASTLE, "castle-2.png"), folder.names)
    }

    @Test
    fun `adding to an existing and to a new collection stores one exact copy`() {
        useFolderWith("Cars" to listOf("car.png"))
        folder.gain("car.png", tallerImage())
        val castle = images.add(CASTLE, redImage())
        receive(castle)

        doAndWait { model.chooseCollection() }
        assertEquals(Choosing(images = null), model.choosing)
        doAndWait { model.addTo("Cars", imagesToAdd()) }
        assertEquals(R.string.added, model.message?.text)
        doAndWait { model.addToNewCollection("Frozen", imagesToAdd()) }

        assertEquals(mapOf("Frozen" to listOf(CASTLE), "Cars" to listOf("car.png", CASTLE)), collections())
        assertEquals(setOf("car.png", CASTLE, LIST), folder.names)
        assertArrayEquals(images.bytes(castle), folder.bytes(CASTLE))
        assertTrue(model.screen is Screen.Shared)
    }

    @Test
    fun `a failed save leaves nothing behind and can be tried again`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))

        folder.failsToRenameTo = CASTLE
        doAndWait { model.save(sharedImage()) }
        assertEquals(R.string.save_failed, model.message?.text)
        assertEquals(emptySet<String>(), folder.names)
        assertNull(model.keptAs(model.screen as Screen.Shared))

        folder.failsToRenameTo = null
        doAndWait { model.save(sharedImage()) }
        assertEquals(R.string.saved, model.message?.text)
    }

    @Test
    fun `a saved image that is deleted can be saved again`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        val shared = model.screen as Screen.Shared
        makeColoringPage()
        doAndWait { model.save(newColoringPage()) }
        model.openKept(CASTLE)

        model.askToDelete(setOf(CASTLE))
        doAndWait { model.confirmDeletion() }
        assertTrue(model.screen is Screen.Result)
        model.back()

        assertSame(shared, model.screen)
        assertNull(model.keptAs(shared))
    }

    @Test
    fun `a saved image that is deleted in another app can be saved again when the user comes back`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        doAndWait { model.save(sharedImage()) }
        folder.lose(CASTLE)

        model.refresh()
        waitUntil { model.keptAs(model.screen as Screen.Shared) == null }

        doAndWait { model.save(sharedImage()) }
        assertEquals(setOf(CASTLE), folder.names)
    }

    @Test
    fun `coming back to a saved image says nothing about a folder that cannot be read`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        doAndWait { model.save(sharedImage()) }
        model.messageShown()
        folder.unreachable = true

        model.refresh()
        letBackgroundWorkFinish()

        assertNull(model.message)
        assertEquals(CASTLE, model.keptAs(model.screen as Screen.Shared))
    }

    // Printing

    @Test
    fun `a shared image prints exactly as it is, without being stored`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        receive(castle)

        doAndWait { model.print(model.screen as Screen.Shared, "Shared image") }

        val document = model.documentToPrint!!
        assertEquals("Shared image", document.name)
        assertEquals(Size(100, 1), document.images.single().size)
        assertArrayEquals(images.bytes(castle), document.images.single().read())
        assertEquals(emptySet<String>(), folder.names)
    }

    // Coloring page

    @Test
    fun `Back from the coloring page returns to the shared image, and from there leaves the app`() {
        receive(images.add(CASTLE, redImage()))
        val shared = model.screen
        assertEquals(listOf(shared), model.backStack)

        makeColoringPage()
        assertEquals(listOf(shared, model.screen), model.backStack)
        model.back()

        assertEquals(listOf(shared), model.backStack)
    }

    @Test
    fun `saving the coloring page stores its original, so the shared image is saved too`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        receive(castle)
        makeColoringPage()

        doAndWait { model.save(newColoringPage()) }
        assertEquals(CASTLE_PAGE, model.keptAs(model.screen as Screen.Result))
        model.back()

        assertEquals(CASTLE, model.keptAs(model.screen as Screen.Shared))
        assertArrayEquals(images.bytes(castle), folder.bytes(CASTLE))
        assertEquals(CASTLE, model.contents.image(CASTLE_PAGE)!!.original)
    }

    @Test
    fun `a saved image becomes an original once a coloring page of it is saved`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        doAndWait { model.save(sharedImage()) }
        makeColoringPage()

        doAndWait { model.save(newColoringPage()) }

        assertTrue(model.contents.image(CASTLE)!!.isOriginal)
        assertEquals(setOf(CASTLE, CASTLE_PAGE, LIST), folder.names)
    }

    @Test
    fun `a coloring page can be made and saved again after going back, and is stored once`() {
        useFolder()
        receive(images.add(CASTLE, redImage()))
        repeat(2) {
            makeColoringPage()
            doAndWait { model.save(newColoringPage()) }
            model.back()
        }

        assertEquals(R.string.already_saved, model.message?.text)
        assertEquals(setOf(CASTLE, CASTLE_PAGE, LIST), folder.names)
    }

    @Test
    fun `the cached copy stays until the shared image closes too`() {
        receive(images.add(CASTLE, redImage()))
        makeColoringPage()

        model.back()
        assertEquals(1, cachedCopies().size)
        model.back()

        assertEquals(0, cachedCopies().size)
    }

    private fun makeColoringPage() {
        model.makeColoringPage(model.screen as Screen.Shared)
        waitUntil { imageOnScreen != null }
    }
}
