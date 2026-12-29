/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.net.Uri
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val LIST = "collections.json"

/** An image that is in the image folder already is not stored there again. */
@RunWith(RobolectricTestRunner::class)
class StoredOnceTest : AppTest() {

    @Test
    fun `saving the same coloring page again stores nothing, and says so`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        saveColoringPageOf(castle)
        assertEquals(R.string.saved, model.message?.text)

        saveColoringPageOf(castle)

        assertEquals(setOf(CASTLE, CASTLE_PAGE, LIST), folder.names)
        assertEquals(R.string.already_saved, model.message?.text)
    }

    @Test
    fun `a coloring page of an image in the folder uses that image as its original, whatever its name is`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        folder.gain("holiday.png", images.bytes(castle))

        saveColoringPageOf(castle)

        assertEquals(setOf("holiday.png", "holiday-coloring-page.png", LIST), folder.names)
        assertEquals("holiday.png", model.contents.image("holiday-coloring-page.png")!!.original)
        assertEquals(R.string.saved, model.message?.text)
    }

    @Test
    fun `a new coloring page of an original gets a number if the original has one already`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        folder.gain(CASTLE, images.bytes(castle))
        folder.gain(CASTLE_PAGE, "drawn by an older version of the app".toByteArray())

        saveColoringPageOf(castle)

        assertEquals(setOf(CASTLE, CASTLE_PAGE, "castle-2-coloring-page.png", LIST), folder.names)
        assertEquals(CASTLE, model.contents.image("castle-2-coloring-page.png")!!.original)
    }

    @Test
    fun `an image of the same size with different content is another image`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        val similar = images.bytes(castle).also { it[it.size - 1]++ }
        folder.gain(CASTLE, similar)

        saveColoringPageOf(castle)

        assertArrayEquals(similar, folder.bytes(CASTLE))
        assertArrayEquals(images.bytes(castle), folder.bytes("castle-2.png"))
    }

    @Test
    fun `an image in the trash of another app does not count, as it will be gone`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        folder.gain(".trashed-1799999999-$CASTLE", images.bytes(castle))

        saveColoringPageOf(castle)

        assertTrue("${folder.names}", CASTLE in folder.names)
    }

    @Test
    fun `two originals that give the same coloring page both stay, and the page belongs to the last one`() {
        useFolder()
        val castle = images.add(CASTLE, redImage())
        saveColoringPageOf(castle)

        // The same pixels, but not the same file. Android does this when it takes the location out of a photo.
        saveColoringPageOf(images.add(OLAF, images.bytes(castle) + 0))

        assertEquals(setOf(CASTLE, OLAF, CASTLE_PAGE, LIST), folder.names)
        assertEquals(OLAF, model.contents.image(CASTLE_PAGE)!!.original)
        assertTrue(model.contents.image(CASTLE)!!.isOriginal)
        assertEquals(R.string.saved, model.message?.text)
    }

    private fun saveColoringPageOf(image: Uri) {
        convert(image)
        doAndWait { model.save(newColoringPage()) }
    }
}
