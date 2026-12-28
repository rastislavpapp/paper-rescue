/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.graphics.BitmapFactory
import android.util.Size
import androidx.core.graphics.createBitmap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val A = "a.png"
private const val B = "b.png"
private const val C = "c.png"

/** What reaches the print dialog when the user taps Print. */
@RunWith(RobolectricTestRunner::class)
class PrintingTest : AppTest() {

    @Test
    fun `a collection prints whole, in its order and under its name`() {
        useFolderWith("Frozen" to listOf(C, A, B), others = listOf("other.png"))
        model.openCollection("Frozen")

        doAndWait { model.printCollection("Frozen") }

        assertEquals("Frozen", model.documentToPrint!!.name)
        assertEquals(listOf(C, A, B), printed())
        assertArrayEquals(folder.bytes(C), model.documentToPrint!!.images.first().read())
    }

    @Test
    fun `selected images print in the order of the collection, and stay selected`() {
        useFolderWith("Frozen" to listOf(C, B, A))
        model.openCollection("Frozen")
        model.startSelecting()
        model.toggle(A)
        model.toggle(C)

        doAndWait { model.printKept(model.selected, "Frozen") }

        assertEquals(listOf(C, A), printed())
        assertEquals(setOf(A, C), model.selectionOn(model.screen))
    }

    @Test
    fun `the print dialog opens once`() {
        useFolderWith("Frozen" to listOf(A))
        doAndWait { model.printCollection("Frozen") }

        model.printDialogOpened()

        assertNull(model.documentToPrint)
    }

    @Test
    fun `later changes to the collection do not change the document`() {
        useFolderWith("Frozen" to listOf(A, B))
        doAndWait { model.printCollection("Frozen") }

        doAndWait { model.removeFromCollection("Frozen", setOf(A)) }

        assertEquals(listOf(A, B), printed())
    }

    @Test
    fun `images know their size, so that the paper can suit them`() {
        folder.gain("wide.png", createBitmap(40, 20))
        folder.gain("tall.png", createBitmap(20, 40))
        useFolder()
        openCollections()

        doAndWait { model.printKept(listOf("wide.png", "tall.png"), "Both") }

        assertEquals(listOf(Size(40, 20), Size(20, 40)), model.documentToPrint!!.images.map { it.size })
    }

    @Test
    fun `if some images cannot be read, the app says how many and prints the rest only if the user agrees`() {
        useFolderWith("Frozen" to listOf(A, B, C))
        folder.gain(A, "not an image".toByteArray())
        folder.lose(C)

        doAndWait { model.printCollection("Frozen") }
        assertNull(model.documentToPrint)
        assertEquals(2, model.incompleteDocument!!.unreadable)

        model.printTheRest()
        assertNull(model.incompleteDocument)
        assertEquals(listOf(B), printed())
    }

    @Test
    fun `the user can decide not to print the rest`() {
        useFolderWith("Frozen" to listOf(A, B))
        folder.lose(A)
        doAndWait { model.printCollection("Frozen") }

        model.cancelPrinting()

        assertNull(model.incompleteDocument)
        assertNull(model.documentToPrint)
    }

    @Test
    fun `if no image can be read, there is a message and no print dialog`() {
        useFolderWith("Frozen" to listOf(A, B))
        folder.lose(A)
        folder.lose(B)

        doAndWait { model.printCollection("Frozen") }

        assertEquals(R.string.print_none_readable, model.message?.text)
        assertNull(model.incompleteDocument)
        assertNull(model.documentToPrint)
    }

    @Test
    fun `an opened image that cannot be read shows a message, without a question`() {
        useFolderWith("Frozen" to listOf(A))
        model.openCollection("Frozen")
        model.openKept(A)
        waitUntil { imageOnScreen != null }
        folder.lose(A)

        doAndWait { model.printKept(listOf(A), A) }

        assertEquals(R.string.open_failed, model.message?.text)
        assertNull(model.documentToPrint)
    }

    @Test
    fun `leaving the screen while the images are checked opens no print dialog`() {
        useFolderWith("Frozen" to listOf(A))
        model.openCollection("Frozen")

        doAndWait {
            folder.withoutAnswering {
                model.printCollection("Frozen")
                model.back()
            }
        }

        assertNull(model.documentToPrint)
    }

    @Test
    fun `a coloring page that is not kept prints as it is on screen`() {
        convert(images.add("image", redImage()))
        val page = newColoringPage()

        model.print(page, "Coloring page")

        assertEquals("Coloring page", model.documentToPrint!!.name)
        val image = model.documentToPrint!!.images.single()
        val printed = image.read().let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        assertNotNull(printed)
        assertEquals(Size(page.image.width, page.image.height), image.size)
        assertEquals(page.image.width to page.image.height, printed.width to printed.height)
    }

    @Test
    fun `a new coloring page has no alpha channel, so that it prints without being compressed again`() {
        useFolder()
        keepIn("Frozen", CASTLE)

        val colorType = folder.bytes(CASTLE_PAGE)[25].toInt()

        val withAlpha = 4
        assertFalse("Color type $colorType", colorType and withAlpha != 0)
    }

    private fun printed() = model.documentToPrint!!.images.map { it.name }
}
