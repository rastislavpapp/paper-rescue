/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val A = "a.png"
private const val B = "b.png"
private const val C = "c.png"
private val CASTLES = mapOf(CASTLE_PAGE to CASTLE)

/** What the user does with several images at once, or with an opened one. */
@RunWith(RobolectricTestRunner::class)
class CollectionActionsTest : AppTest() {

    // Selecting

    @Test
    fun `Select starts with nothing selected, and select all takes the images on screen`() {
        useFolderWith("Frozen" to listOf(B, A), others = listOf(C))
        model.openCollection("Frozen")
        assertNull(model.selectionOn(model.screen))

        model.startSelecting()
        assertEquals(emptySet<String>(), model.selectionOn(model.screen))
        model.selectAll()

        assertEquals(listOf(B, A), model.selected)
    }

    @Test
    fun `leaving the screen ends the selection`() {
        useFolderWith("Frozen" to listOf(A))
        model.openCollection("Frozen")
        select(A)

        model.back()
        model.openCollection("Frozen")

        assertNull(model.selectionOn(model.screen))
    }

    @Test
    fun `an image deleted elsewhere is no longer selected, also when it comes back`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openAllImages()
        select(A, B)
        folder.lose(A)
        refresh()
        folder.gain(A, redImage())
        refresh()

        assertEquals(listOf(B), model.selected)
    }

    // Adding

    @Test
    fun `selected images join the end in the order on screen, whatever order they were tapped in`() {
        useFolderWith("Frozen" to listOf(C, B, A), "Cars" to listOf("car.png"))
        model.openCollection("Frozen")
        select(A, C)

        doAndWait { model.addTo("Cars", selection()) }

        assertEquals(listOf("car.png", C, A), collections()["Cars"])
        assertEquals(Message(R.string.added_count, 2), model.message)
        assertNull(model.selectionOn(model.screen))
    }

    @Test
    fun `images already in the collection are skipped, and the message counts them`() {
        useFolderWith("Frozen" to listOf(A, B, C), "Cars" to listOf(B))
        model.openCollection("Frozen")
        model.selectAll()

        doAndWait { model.addTo("Cars", selection()) }

        assertEquals(listOf(B, A, C), collections()["Cars"])
        assertEquals(Message(R.string.added_some, 2, 1), model.message)
    }

    @Test
    fun `selected images can be added to a new collection`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        model.selectAll()

        doAndWait { model.addToNewCollection("Cars", selection()) }

        assertEquals(mapOf("Cars" to listOf(A, B), "Frozen" to listOf(A, B)), collections())
    }

    @Test
    fun `the collection the user is in is not offered, also for an image opened from it`() {
        useFolderWith("Frozen" to listOf(A), "Cars" to emptyList())
        assertEquals(listOf("Frozen", "Cars"), model.offeredCollections.map { it.name })

        model.openCollection("Frozen")
        assertEquals(listOf("Cars"), model.offeredCollections.map { it.name })
        model.openKept(A)
        assertEquals(listOf("Cars"), model.offeredCollections.map { it.name })
    }

    @Test
    fun `images that could not be added stay selected`() {
        useFolderWith("Frozen" to listOf(A), "Cars" to emptyList())
        model.openCollection("Frozen")
        select(A)
        folder.refusesWrites = true

        doAndWait { model.addTo("Cars", selection()) }

        assertEquals(Message(R.string.add_failed), model.message)
        assertEquals(listOf(A), model.selected)
    }

    @Test
    fun `ending the selection before the app asks for a collection means it does not ask`() {
        useFolderWith("Frozen" to listOf(A), "Cars" to emptyList())
        model.openCollection("Frozen")
        select(A)

        doAndWait {
            folder.withoutAnswering {
                model.chooseCollection(model.selected)
                model.endSelection()
            }
        }

        assertNull(model.choosing)
    }

    @Test
    fun `the app asks for a collection for the selected images, to add or to move them`() {
        useFolderWith("Frozen" to listOf(A), "Cars" to emptyList())
        model.openCollection("Frozen")
        select(A)

        doAndWait { model.chooseCollection(model.selected) }
        assertEquals(Choosing(listOf(A)), model.choosing)
        model.cancelChoosing()
        doAndWait { model.chooseCollectionToMoveTo(model.selected) }
        assertEquals(Choosing(listOf(A), movedFrom = "Frozen"), model.choosing)
    }

    @Test
    fun `the menu of one image asks for a collection for that image, without selecting it`() {
        useFolderWith("Frozen" to listOf(A, B), "Cars" to emptyList())
        model.openCollection("Frozen")

        doAndWait { model.chooseCollection(listOf(B)) }

        assertEquals(Choosing(listOf(B)), model.choosing)
        assertNull(model.selectionOn(model.screen))
    }

    @Test
    fun `the app does not ask for a collection for an image that is gone`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        folder.lose(A)

        doAndWait { model.chooseCollection(listOf(A)) }

        assertNull(model.choosing)
    }

    // Moving

    @Test
    fun `moving adds the images there and removes them here`() {
        useFolderWith("Frozen" to listOf(A, B, C), "Cars" to listOf(B))
        model.openCollection("Frozen")
        select(A, B)

        doAndWait { model.addTo("Cars", selection(movedFrom = "Frozen")) }

        assertEquals(mapOf("Cars" to listOf(B, A), "Frozen" to listOf(C)), collections())
        assertEquals(Message(R.string.moved), model.message)
        assertNull(model.selectionOn(model.screen))
    }

    @Test
    fun `images can be moved to a new collection`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        select(A)

        doAndWait { model.addToNewCollection("Cars", selection(movedFrom = "Frozen")) }

        assertEquals(mapOf("Cars" to listOf(A), "Frozen" to listOf(B)), collections())
    }

    @Test
    fun `a move that fails changes neither collection`() {
        useFolderWith("Frozen" to listOf(A), "Cars" to emptyList())
        folder.refusesWrites = true

        doAndWait { model.addTo("Cars", ImagesToAdd.InFolder(listOf(A), movedFrom = "Frozen")) }
        folder.refusesWrites = false
        refresh()

        assertEquals(mapOf("Frozen" to listOf(A), "Cars" to emptyList()), collections())
    }

    @Test
    fun `a moved cover is replaced by the first image left`() {
        useFolderWith("Frozen" to listOf(A, B), "Cars" to listOf(C))
        doAndWait { model.setCover("Frozen", B) }

        doAndWait { model.addTo("Cars", ImagesToAdd.InFolder(listOf(B), movedFrom = "Frozen")) }

        assertEquals(A, coverOf("Frozen"))
        assertEquals(C, coverOf("Cars"))
    }

    // Removing

    @Test
    fun `removing ends the selection and says so`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        select(A)

        doAndWait { model.removeFromCollection("Frozen", model.selected.toSet()) }

        assertEquals(listOf(B), collections()["Frozen"])
        assertEquals(Message(R.string.removed), model.message)
        assertNull(model.selectionOn(model.screen))
        assertTrue(A in folder.names)
    }

    @Test
    fun `removing an opened image leads back to its collection`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        model.openKept(A)
        assertEquals("Frozen", model.collectionOnScreen?.id)

        doAndWait { model.removeFromCollection("Frozen", setOf(A)) }

        assertEquals(Screen.Collection("Frozen"), model.screen)
    }

    @Test
    fun `an image opened from all images is in no collection as far as its screen knows`() {
        useFolderWith("Frozen" to listOf(A))
        model.openAllImages()
        model.openKept(A)

        assertNull(model.collectionOnScreen)
    }

    // Deleting

    @Test
    fun `deleting inside a collection deletes the files and ends the selection`() {
        useFolderWith("Frozen" to listOf(A, B), "Cars" to listOf(A))
        model.openCollection("Frozen")
        select(A)

        model.askToDelete(model.selected.toSet())
        assertEquals(listOf("Frozen", "Cars"), model.deletion!!.collections)
        doAndWait { model.confirmDeletion() }

        assertEquals(mapOf("Frozen" to listOf(B), "Cars" to emptyList()), collections())
        assertEquals(setOf(B, "collections.json"), folder.names)
        assertNull(model.selectionOn(model.screen))
    }

    @Test
    fun `originals stay unless the user wants them deleted too, and then the question names their collections`() {
        useFolderWith("Frozen" to listOf(CASTLE_PAGE), "Castles" to listOf(CASTLE), originals = CASTLES)
        model.openCollection("Frozen")

        model.askToDelete(setOf(CASTLE_PAGE))
        assertTrue(model.deletion!!.originals.isNotEmpty())
        assertFalse(model.deletion!!.withOriginals)
        assertEquals(listOf("Frozen"), model.deletion!!.collections)

        model.includeOriginals(true)
        assertEquals(listOf("Frozen", "Castles"), model.deletion!!.collections)
        doAndWait { model.confirmDeletion() }

        assertEquals(setOf("collections.json"), folder.names)
    }

    @Test
    fun `an original can be left out again before deleting`() {
        useFolderWith("Frozen" to listOf(CASTLE_PAGE), originals = CASTLES)
        model.askToDelete(setOf(CASTLE_PAGE))
        model.includeOriginals(true)
        model.includeOriginals(false)

        doAndWait { model.confirmDeletion() }

        assertEquals(setOf(CASTLE, "collections.json"), folder.names)
    }

    @Test
    fun `originals are offered only for coloring pages whose original is not selected itself`() {
        useFolderWith(others = listOf(A), originals = CASTLES)

        model.askToDelete(setOf(A, CASTLE))
        assertEquals("an original does not offer its page", emptySet<String>(), model.deletion!!.originals)
        model.askToDelete(setOf(CASTLE, CASTLE_PAGE))
        assertEquals(emptySet<String>(), model.deletion!!.originals)
    }

    @Test
    fun `an original stays while a coloring page that is not deleted uses it, and is not offered`() {
        useFolderWith(originals = CASTLES + (A to CASTLE) + (OLAF_PAGE to OLAF))

        model.askToDelete(setOf(CASTLE_PAGE))
        assertEquals(emptySet<String>(), model.deletion!!.originals)
        model.askToDelete(setOf(CASTLE_PAGE, OLAF_PAGE))
        assertEquals(setOf(OLAF), model.deletion!!.originals)
        model.includeOriginals(true)
        doAndWait { model.confirmDeletion() }

        assertEquals(setOf(CASTLE, A, "collections.json"), folder.names)
        assertEquals(CASTLE, model.contents.image(A)!!.original)
    }

    @Test
    fun `an original stays if a new coloring page of it appears while the question is open`() {
        useFolderWith(originals = CASTLES)
        model.askToDelete(setOf(CASTLE_PAGE))
        model.includeOriginals(true)
        folder.gain(A, redImage())
        val pairs = """"$CASTLE_PAGE": "$CASTLE", "$A": "$CASTLE""""
        folder.gain("collections.json", """{ "version": 1, "originals": { $pairs }, "collections": [] }""".toByteArray())
        refresh()

        doAndWait { model.confirmDeletion() }

        assertEquals(setOf(CASTLE, A, "collections.json"), folder.names)
    }

    @Test
    fun `an original goes with the last of its coloring pages`() {
        useFolderWith(originals = CASTLES + (A to CASTLE))

        model.askToDelete(setOf(CASTLE_PAGE, A))
        model.includeOriginals(true)
        doAndWait { model.confirmDeletion() }

        assertEquals(setOf("collections.json"), folder.names)
    }

    @Test
    fun `images that could not be deleted stay selected, the others are gone`() {
        useFolderWith("Frozen" to listOf(A, B, C))
        model.openCollection("Frozen")
        select(A, B)
        folder.refusesToDelete = setOf(B)

        model.askToDelete(model.selected.toSet())
        doAndWait { model.confirmDeletion() }

        assertEquals(Message(R.string.delete_failed), model.message)
        assertEquals(listOf(B), model.selected)
        assertEquals(listOf(B, C), collections()["Frozen"])
    }

    @Test
    fun `deleting an opened image leads back to the grid`() {
        useFolderWith("Frozen" to listOf(A, B))
        model.openCollection("Frozen")
        model.openKept(A)

        model.askToDelete(setOf(A))
        doAndWait { model.confirmDeletion() }

        assertEquals(Screen.Collection("Frozen"), model.screen)
    }

    @Test
    fun `an opened coloring page closes even if its original could not be deleted`() {
        useFolderWith("Frozen" to listOf(CASTLE_PAGE), originals = CASTLES)
        model.openCollection("Frozen")
        model.openKept(CASTLE_PAGE)
        folder.refusesToDelete = setOf(CASTLE)

        model.askToDelete(setOf(CASTLE_PAGE))
        model.includeOriginals(true)
        doAndWait { model.confirmDeletion() }

        assertEquals(Message(R.string.delete_failed), model.message)
        assertEquals(Screen.Collection("Frozen"), model.screen)
    }

    @Test
    fun `deleting an original opened from its coloring page leads back to the grid`() {
        useFolderWith(originals = CASTLES)
        model.openAllImages()
        model.openKept(CASTLE_PAGE)
        model.openKept(CASTLE)

        model.askToDelete(setOf(CASTLE))
        doAndWait { model.confirmDeletion() }

        assertEquals(Screen.AllImages, model.screen)
    }

    @Test
    fun `deleting an image that is still loading leads back to the grid, without a message`() {
        useFolderWith(originals = CASTLES)
        model.openAllImages()
        model.openKept(CASTLE_PAGE)
        model.openKept(CASTLE)
        val loadingFailed = CountDownLatch(1)
        folder.afterDeleting = { loadingFailed.await(10, TimeUnit.SECONDS) }
        model.messageShown()

        model.askToDelete(setOf(CASTLE))
        model.confirmDeletion()
        waitUntil { CASTLE !in folder.names }
        letBackgroundWorkFinish()
        loadingFailed.countDown()
        waitUntil { !model.busy }

        assertEquals(Screen.AllImages, model.screen)
        assertNull(model.message)
    }

    @Test
    fun `an image that cannot be opened closes with a message, also if that shows during other work`() {
        useFolderWith("Frozen" to listOf(A, B))
        folder.gain(A, "not an image".toByteArray())
        model.openCollection("Frozen")
        model.openKept(A)
        val loadingFailed = CountDownLatch(1)
        folder.afterDeleting = { loadingFailed.await(10, TimeUnit.SECONDS) }

        model.askToDelete(setOf(B))
        model.confirmDeletion()
        waitUntil { B !in folder.names }
        letBackgroundWorkFinish()
        loadingFailed.countDown()
        waitUntil { !model.busy && model.screen == Screen.Collection("Frozen") }

        assertEquals(R.string.open_failed, model.message?.text)
    }

    // Sharing

    @Test
    fun `sharing several images shares exact copies under their own names, and keeps them selected`() {
        useFolderWith("Frozen" to listOf(B, A))
        folder.gain(A, createBitmap(3, 2))
        model.openCollection("Frozen")
        model.selectAll()

        doAndWait { model.shareKept(model.selected) }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val send = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertEquals("image/png", send.type)
        val shared = send.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(listOf(B, A), shared.map { it.lastPathSegment })
        listOf(B, A).zip(shared).forEach { (name, uri) ->
            assertArrayEquals(folder.bytes(name), app.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        }
        assertEquals(shared, List(send.clipData!!.itemCount) { send.clipData!!.getItemAt(it).uri })
        assertEquals(listOf(B, A), model.selected)
    }

    private fun select(vararg names: String) {
        model.startSelecting()
        names.forEach(model::toggle)
    }

    private fun selection(movedFrom: String? = null) = ImagesToAdd.InFolder(model.selected, movedFrom)
}
