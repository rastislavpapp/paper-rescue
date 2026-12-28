/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MainViewModelTest : AppTest() {

    @Test
    fun `opening an image shows progress, then the result`() {
        model.open(images.add("image", redImage()))

        assertTrue(model.screen is Screen.Result)
        assertNull(imageOnScreen)
        waitUntil { imageOnScreen != null }
        assertNull(model.message)
    }

    @Test
    fun `an image that cannot be opened leads back to the start with a message`() {
        model.open(images.addBroken("broken"))
        waitUntil { model.screen == Screen.Start }

        assertEquals(R.string.open_failed, model.message?.text)
    }

    @Test
    fun `a shared image is opened only once, so a rotation does not bring it back`() {
        val shared = images.add("shared", redImage())
        model.openSharedImage(shared)
        waitUntil { imageOnScreen != null }
        val result = model.screen

        model.openSharedImage(shared)

        assertSame(result, model.screen)
        assertTrue(model.openedByShare)
    }

    @Test
    fun `Back from a shared image leaves the app, so the start screen is not on its way`() {
        model.openSharedImage(images.add("shared", redImage()))

        assertEquals(listOf(model.screen), model.backStack)
    }

    @Test
    fun `two results of the same image are different screens`() {
        val image = images.add("image", redImage())
        model.open(image)
        val first = model.screen
        model.open(image)

        assertNotEquals(first, model.screen)
        assertNotEquals(first.toString(), model.screen.toString())
        assertFalse(first.toString().contains("@"))
    }

    @Test
    fun `a shared image that cannot be opened is no longer what Back leaves`() {
        model.openSharedImage(images.addBroken("broken"))
        waitUntil { model.screen == Screen.Start }

        assertFalse(model.openedByShare)
    }

    @Test
    fun `sharing without an image shows a message`() {
        model.openSharedImage(null)

        assertEquals(Screen.Start, model.screen)
        assertEquals(R.string.open_failed, model.message?.text)
        assertFalse(model.openedByShare)
    }

    @Test
    fun `the first save asks for a folder, then keeps the coloring page and an exact copy of the original`() {
        val castle = images.add("castle.png", redImage())
        convert(castle)

        model.save(newColoringPage())
        waitUntil { model.folderNeeded }
        pickFolder()

        assertEquals(R.string.saved, model.message?.text)
        assertEquals(setOf("castle.png", "castle-coloring-page.png", "collections.json"), folder.names)
        assertArrayEquals(images.bytes(castle), folder.bytes("castle.png"))
    }

    @Test
    fun `without a folder nothing is kept, and the next save asks again`() {
        convert(images.add("castle.png", redImage()))
        model.save(newColoringPage())
        waitUntil { model.folderNeeded }
        model.folderPickerOpened()

        model.folderPicked(null)
        assertFalse(model.folderNeeded)
        assertNull(model.message)

        model.save(newColoringPage())
        waitUntil { model.folderNeeded }
        assertEquals(emptySet<String>(), folder.names)
    }

    @Test
    fun `a saved result stays on screen as the kept image, and saving it again keeps it once`() {
        useFolder()
        convert(images.add("castle.png", redImage()))
        val result = model.screen as Screen.Result
        val coloringPage = newColoringPage()

        model.save(coloringPage)
        doAndWait { model.save(coloringPage) }
        doAndWait { model.save(coloringPage) }

        assertSame(result, model.screen)
        assertEquals("castle-coloring-page.png", model.keptAs(result))
        assertSame(coloringPage.image, imageOnScreen)
        assertEquals(setOf("castle.png", "castle-coloring-page.png", "collections.json"), folder.names)
        assertEquals(R.string.saved, model.message?.text)
    }

    @Test
    fun `a failed save leaves nothing behind, shows a message and can be tried again`() {
        useFolder()
        convert(images.add("castle.png", redImage()))

        folder.failsToRenameTo = "castle-coloring-page.png"
        doAndWait { model.save(newColoringPage()) }
        assertEquals(R.string.save_failed, model.message?.text)
        assertEquals(emptySet<String>(), folder.names)

        folder.failsToRenameTo = null
        doAndWait { model.save(newColoringPage()) }
        assertEquals(R.string.saved, model.message?.text)
    }

    @Test
    fun `if one name is taken, both files get the same number`() {
        useFolder()
        folder.gain("Castle-Coloring-Page.png", redImage())
        convert(images.add("castle.jpg", redImage()))

        doAndWait { model.save(newColoringPage()) }

        assertTrue("${folder.names}", folder.names.containsAll(setOf("castle-2.jpg", "castle-2-coloring-page.png")))
    }

    @Test
    fun `an original without a usable name still gets one that other apps see as an image`() {
        useFolder()
        convert(images.add("a: b", redImage()))

        doAndWait { model.save(newColoringPage()) }

        assertTrue("${folder.names}", folder.names.containsAll(setOf("a_ b.png", "a_ b-coloring-page.png")))
    }

    @Test
    fun `the cached copy of the original goes away with the result`() {
        convert(images.add("castle.png", redImage()))
        assertEquals(1, cachedCopies().size)

        model.back()

        assertEquals(0, cachedCopies().size)
    }

    private fun cachedCopies() =
        File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "originals").list()!!.toList()

    @Test
    fun `Back while the original is still being copied leaves no copy behind`() {
        val slow = images.addSlow("castle.png", redImage())
        model.open(slow.uri)
        assertNull(imageOnScreen)
        slow.awaitOpened()

        model.back()
        slow.finish()
        letBackgroundWorkFinish()

        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `an abandoned image that fails late does not replace the next one`() {
        val abandoned = images.addSlowAndBroken("abandoned")
        model.open(abandoned.uri)
        assertNull(imageOnScreen)
        abandoned.awaitOpened()
        model.back()

        model.open(images.add("next", redImage()))
        waitUntil { imageOnScreen != null }
        abandoned.finish()
        letBackgroundWorkFinish()

        assertTrue("${model.screen}", model.screen is Screen.Result && imageOnScreen != null)
        assertNull(model.message)
    }
}
