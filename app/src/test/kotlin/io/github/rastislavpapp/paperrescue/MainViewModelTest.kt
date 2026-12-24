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

        assertEquals(Screen.Converting, model.screen)
        waitUntil { model.screen is Screen.Result }
        assertNull(model.message)
    }

    @Test
    fun `an image that cannot be opened leads back to the start with a message`() {
        model.open(images.addBroken("broken"))
        waitUntil { model.screen == Screen.Start }

        assertEquals(R.string.open_failed, model.message)
    }

    @Test
    fun `a shared image is opened only once, so a rotation does not bring it back`() {
        val shared = images.add("shared", redImage())
        model.openSharedImage(shared)
        waitUntil { model.screen is Screen.Result }
        val result = model.screen

        model.openSharedImage(shared)

        assertSame(result, model.screen)
        assertTrue(model.openedByShare)
    }

    @Test
    fun `sharing without an image shows a message`() {
        model.openSharedImage(null)

        assertEquals(Screen.Start, model.screen)
        assertEquals(R.string.open_failed, model.message)
    }

    @Test
    fun `the first save asks for a folder, then keeps the coloring page and an exact copy of the original`() {
        val castle = images.add("castle.png", redImage())
        convert(castle)

        model.save()
        waitUntil { model.folderNeeded }
        pickFolder()

        assertEquals(R.string.saved, model.message)
        assertEquals(setOf("castle.png", "castle-coloring-page.png", "collections.json"), folder.names)
        assertArrayEquals(images.bytes(castle), folder.bytes("castle.png"))
    }

    @Test
    fun `without a folder nothing is kept, and the next save asks again`() {
        convert(images.add("castle.png", redImage()))
        model.save()
        waitUntil { model.folderNeeded }
        model.folderPickerOpened()

        model.folderPicked(null)
        assertFalse(model.folderNeeded)
        assertNull(model.message)

        model.save()
        waitUntil { model.folderNeeded }
        assertEquals(emptySet<String>(), folder.names)
    }

    @Test
    fun `saving the same result again keeps it once`() {
        useFolder()
        convert(images.add("castle.png", redImage()))

        model.save()
        doAndWait { model.save() }
        doAndWait { model.save() }

        assertEquals(setOf("castle.png", "castle-coloring-page.png", "collections.json"), folder.names)
        assertEquals(R.string.saved, model.message)
    }

    @Test
    fun `a failed save leaves nothing behind, shows a message and can be tried again`() {
        useFolder()
        convert(images.add("castle.png", redImage()))

        folder.failsToRenameTo = "castle-coloring-page.png"
        doAndWait { model.save() }
        assertEquals(R.string.save_failed, model.message)
        assertEquals(emptySet<String>(), folder.names)

        folder.failsToRenameTo = null
        doAndWait { model.save() }
        assertEquals(R.string.saved, model.message)
    }

    @Test
    fun `if one name is taken, both files get the same number`() {
        useFolder()
        folder.gain("Castle-Coloring-Page.png", redImage())
        convert(images.add("castle.jpg", redImage()))

        doAndWait { model.save() }

        assertTrue("${folder.names}", folder.names.containsAll(setOf("castle-2.jpg", "castle-2-coloring-page.png")))
    }

    @Test
    fun `an original without a usable name still gets one that other apps see as an image`() {
        useFolder()
        convert(images.add("a: b", redImage()))

        doAndWait { model.save() }

        assertTrue("${folder.names}", folder.names.containsAll(setOf("a_ b.png", "a_ b-coloring-page.png")))
    }

    @Test
    fun `the cached copy of the original goes away with the result`() {
        convert(images.add("castle.png", redImage()))
        val copies = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "originals")
        assertEquals(1, copies.list()!!.size)

        model.back()

        assertEquals(0, copies.list()!!.size)
    }

    @Test
    fun `an abandoned image that fails late does not replace the next one`() {
        val abandoned = images.addSlowAndBroken("abandoned")
        model.open(abandoned.uri)
        abandoned.awaitOpened()
        model.back()

        model.open(images.add("next", redImage()))
        waitUntil { model.screen is Screen.Result }
        abandoned.finish()
        letBackgroundWorkFinish()

        assertTrue("${model.screen}", model.screen is Screen.Result)
        assertNull(model.message)
    }
}
