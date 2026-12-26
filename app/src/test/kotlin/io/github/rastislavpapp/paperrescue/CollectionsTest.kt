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
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

private const val CASTLE = "castle.png"
private const val CASTLE_PAGE = "castle-coloring-page.png"
private const val OLAF_PAGE = "olaf-coloring-page.png"

/** Exactly as the app wrote it with org.json, before it used kotlinx.serialization. */
private const val LIST_FROM_ORG_JSON = """{
  "version": 1,
  "originals": {
    "castle-coloring-page.png": "castle.png"
  },
  "pastOriginals": [
    "olaf.png"
  ],
  "collections": [
    {
      "id": "5f0c1a52-7f0e-4c4e-9b1d-0d2f6a1f8a01",
      "name": "Ledové \"království\" 1\/2 \\ ❄️",
      "images": [
        "castle-coloring-page.png",
        "castle.png"
      ]
    },
    {
      "id": "5f0c1a52-7f0e-4c4e-9b1d-0d2f6a1f8a02",
      "name": "Cars",
      "images": []
    }
  ]
}"""

@RunWith(RobolectricTestRunner::class)
class CollectionsTest : AppTest() {

    // Adding

    @Test
    fun `adding to a new collection without a folder asks for one, then goes on`() {
        convert(images.add(CASTLE, redImage()))

        model.chooseCollection()
        waitUntil { model.folderNeeded }
        assertFalse(model.choosingCollection)
        pickFolder()
        assertTrue(model.choosingCollection)
        doAndWait { model.addToNewCollection(" Frozen ", imageToAdd()) }

        assertFalse(model.choosingCollection)
        assertEquals(R.string.added, model.message)
        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertTrue("${folder.names}", CASTLE in folder.names)
    }

    @Test
    fun `save, then adding to several collections, keeps one file`() {
        useFolder()
        convert(images.add(CASTLE, redImage()))

        doAndWait { model.save(newColoringPage()) }
        doAndWait { model.addToNewCollection("Frozen", imageToAdd()) }
        doAndWait { model.addToNewCollection("Castles", imageToAdd()) }
        doAndWait { model.addTo(idOf("Frozen"), imageToAdd()) }

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE), "Castles" to listOf(CASTLE_PAGE)), collections())
        assertEquals(setOf(CASTLE, CASTLE_PAGE, "collections.json"), folder.names)
    }

    @Test
    fun `the last used collection comes first, and images stay in the order added`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        keepIn("Cars", "car.png")
        assertEquals(listOf("Cars", "Frozen"), collections().keys.toList())

        convert(images.add("olaf.png", redImage()))
        doAndWait { model.addTo(idOf("Frozen"), imageToAdd()) }

        assertEquals(listOf("Frozen", "Cars"), collections().keys.toList())
        assertEquals(listOf(CASTLE_PAGE, OLAF_PAGE), collections()["Frozen"])
    }

    @Test
    fun `keeping the same file after opening it again makes new images`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        convert(images.add(CASTLE, redImage()))
        doAndWait { model.addTo(idOf("Frozen"), imageToAdd()) }

        assertEquals(listOf(CASTLE_PAGE, "castle-2-coloring-page.png"), collections()["Frozen"])
    }

    @Test
    fun `an image that cannot be kept shows a message and is in no collection`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.refusesWrites = true

        convert(images.add("olaf.png", redImage()))
        doAndWait { model.addTo(idOf("Frozen"), imageToAdd()) }

        assertEquals(R.string.add_failed, model.message)
        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertFalse(OLAF_PAGE in folder.names)
    }

    @Test
    fun `leaving right after adding still adds`() {
        useFolder()
        convert(images.add(CASTLE, redImage()))

        model.addToNewCollection("Frozen", imageToAdd())
        model.back()
        waitUntil { !model.busy }

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertArrayEquals(images.bytes(images.add(CASTLE, redImage())), folder.bytes(CASTLE))
    }

    // Collections

    @Test
    fun `a collection can be created, renamed and deleted, but not without a name`() {
        useFolder()
        keepIn("Frozen", CASTLE)

        doAndWait { model.createCollection("  ") }
        doAndWait { model.renameCollection(idOf("Frozen"), " ") }
        assertEquals(setOf("Frozen"), collections().keys)

        doAndWait { model.createCollection("Cars") }
        doAndWait { model.renameCollection(idOf("Frozen"), "Snow") }
        assertEquals(mapOf("Cars" to emptyList(), "Snow" to listOf(CASTLE_PAGE)), collections())

        doAndWait { model.deleteCollection(idOf("Snow")) }
        assertEquals(setOf("Cars"), collections().keys)
        assertTrue(CASTLE_PAGE in folder.names)
    }

    @Test
    fun `two collections with one name stay apart`() {
        useFolder()
        doAndWait { model.createCollection("Frozen") }
        val first = idOf("Frozen")
        doAndWait { model.createCollection("Frozen") }

        doAndWait { model.renameCollection(first, "Cars") }

        assertEquals(setOf("Frozen", "Cars"), collections().keys)
    }

    @Test
    fun `deleting the open collection leads back to the list`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        openCollections()
        model.openCollection(idOf("Frozen"))
        assertEquals(Screen.Collection(idOf("Frozen")), model.screen)

        doAndWait { model.deleteCollection(idOf("Frozen")) }

        assertEquals(Screen.Collections, model.screen)
    }

    @Test
    fun `removing from a collection leaves the image and the other collections`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        doAndWait { model.addToNewCollection("Castles", imageToAdd()) }

        doAndWait { model.removeFromCollection(idOf("Frozen"), setOf(CASTLE_PAGE)) }

        assertEquals(mapOf("Castles" to listOf(CASTLE_PAGE), "Frozen" to emptyList()), collections())
        assertTrue(CASTLE_PAGE in folder.names)
    }

    // Kept images

    @Test
    fun `all images shows everything in the folder, with originals labeled`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.gain("holiday.jpg", redImage())
        folder.gain("notes.txt", "Buy crayons".toByteArray())

        openCollections()

        assertEquals(mapOf(CASTLE to true, CASTLE_PAGE to false, "holiday.jpg" to false), allImages())
    }

    @Test
    fun `the original of a kept coloring page can be opened and added to a collection`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        openCollections()
        model.openKept(CASTLE_PAGE)
        waitUntil { imageOnScreen != null }

        model.openKept(model.contents.image(CASTLE_PAGE)!!.original!!)
        assertEquals(CASTLE, (model.screen as Screen.Kept).name)
        doAndWait { model.addTo(idOf("Frozen"), imageToAdd()) }

        assertEquals(listOf(CASTLE_PAGE, CASTLE), collections()["Frozen"])
        model.back()
        assertEquals(CASTLE_PAGE, (model.screen as Screen.Kept).name)
    }

    @Test
    fun `a kept image that cannot be opened closes, with a message`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.back()
        openCollections()
        folder.lose(CASTLE_PAGE)

        model.openKept(CASTLE_PAGE)
        waitUntil { model.screen == Screen.Collections }

        assertEquals(R.string.open_failed, model.message)
    }

    @Test
    fun `opening an image that is open already goes back to it`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.back()
        openCollections()
        model.openKept(CASTLE_PAGE)
        model.openKept(CASTLE)

        model.openKept(CASTLE_PAGE)

        assertEquals(listOf(Screen.Start, Screen.Collections, Screen.Kept(CASTLE_PAGE)), model.screens)
    }

    @Test
    fun `sharing a kept image shares an exact copy under its own name`() {
        useFolder()
        keepIn("Frozen", CASTLE)

        doAndWait { model.shareKept(CASTLE) }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val shareSheet = shadowOf(app).nextStartedActivity
        val shared = shareSheet.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
            .getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(CASTLE, shared.lastPathSegment)
        val sharedBytes = app.contentResolver.openInputStream(shared)!!.use { it.readBytes() }
        assertArrayEquals(folder.bytes(CASTLE), sharedBytes)
    }

    @Test
    fun `deleting asks first and says which collections are affected`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        doAndWait { model.addToNewCollection("Castles", imageToAdd()) }
        doAndWait { model.createCollection("Cars") }

        model.askToDelete(setOf(CASTLE_PAGE))
        assertEquals(listOf("Castles", "Frozen"), model.deletion!!.collections)
        model.cancelDeletion()
        assertNull(model.deletion)
        assertTrue(CASTLE_PAGE in folder.names)

        model.askToDelete(setOf(CASTLE_PAGE))
        doAndWait { model.confirmDeletion() }

        assertNull(model.deletion)
        assertEquals(setOf(CASTLE, "collections.json"), folder.names)
        assertEquals(setOf(emptyList<String>()), collections().values.toSet())
    }

    @Test
    fun `a confirmed deletion does not go on in a folder picked afterwards`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        openCollections()
        model.askToDelete(setOf(CASTLE_PAGE))
        folder.unreachable = true
        doAndWait { model.confirmDeletion() }
        assertTrue(model.folderNeeded)

        // As far as the app knows, this could be another folder with the same names in it.
        folder.unreachable = false
        pickFolder()

        assertTrue(CASTLE_PAGE in folder.names)
        assertEquals(Screen.Collections, model.screen)
    }

    @Test
    fun `an original keeps its label when its coloring page is deleted`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.askToDelete(setOf(CASTLE_PAGE))
        doAndWait { model.confirmDeletion() }
        openCollections()

        assertEquals(mapOf(CASTLE to true), allImages())
    }

    @Test
    fun `an image in the trash of another app is not shown`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.rename(CASTLE_PAGE, ".trashed-1799999999-$CASTLE_PAGE")
        openCollections()

        assertEquals(setOf(CASTLE), allImages().keys)
    }

    @Test
    fun `deleting an original leaves its coloring page`() {
        useFolder()
        keepIn("Frozen", CASTLE)

        model.askToDelete(setOf(CASTLE))
        doAndWait { model.confirmDeletion() }

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertNull(model.contents.image(CASTLE_PAGE)!!.original)
    }

    @Test
    fun `images that cannot be deleted show a message and stay in their collections`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.refusesWrites = true

        model.askToDelete(setOf(CASTLE_PAGE))
        doAndWait { model.confirmDeletion() }

        assertEquals(R.string.delete_failed, model.message)
        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
    }

    // Changes made outside the app

    @Test
    fun `an image deleted elsewhere leaves its collections for good, without a warning`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.messageShown()
        folder.lose(CASTLE_PAGE)
        openCollections()

        assertEquals(mapOf("Frozen" to emptyList<String>()), collections())
        assertNull(model.message)

        folder.gain(CASTLE_PAGE, redImage())
        refresh()
        assertEquals("a new file with an old name", mapOf("Frozen" to emptyList<String>()), collections())
    }

    @Test
    fun `an image renamed elsewhere counts as a new one`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.rename(CASTLE_PAGE, "palace.png")
        openCollections()

        assertEquals(mapOf("Frozen" to emptyList<String>()), collections())
        assertNull(model.contents.image("palace.png")!!.original)
    }

    @Test
    fun `an open image that is deleted elsewhere closes when the user comes back`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.back()
        openCollections()
        model.openKept(CASTLE_PAGE)
        folder.lose(CASTLE_PAGE)

        refresh()

        assertEquals(Screen.Collections, model.screen)
    }

    // The folder

    @Test
    fun `an unreachable folder changes no collection, and the app asks for a folder`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.unreachable = true

        doAndWait { model.openCollections() }
        assertTrue(model.folderNeeded)
        assertEquals(CASTLE_PAGE, model.keptAs(model.screen as Screen.Result))

        folder.unreachable = false
        pickFolder()
        assertEquals(Screen.Collections, model.screen)
        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
    }

    @Test
    fun `a folder that wrongly looks empty changes no collection`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        val list = folder.bytes("collections.json")
        folder.looksEmpty = true
        openCollections()
        doAndWait { model.createCollection("Cars") }
        assertEquals(R.string.change_failed, model.message)

        folder.looksEmpty = false
        refresh()

        assertArrayEquals(list, folder.bytes("collections.json"))
        assertEquals(setOf(CASTLE, CASTLE_PAGE, "collections.json"), folder.names)
        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
    }

    @Test
    fun `a folder lost while looking at it leads back to the start, without asking over and over`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.back()
        openCollections()
        folder.unreachable = true

        model.refresh()
        waitUntil { model.screen == Screen.Start }

        assertEquals(R.string.folder_unreachable, model.message)
        assertFalse(model.folderNeeded)
    }

    @Test
    fun `picking a folder that cannot be used shows a message instead of asking again`() {
        folder.unreachable = true
        doAndWait { model.openCollections() }
        pickFolder()

        assertFalse(model.folderNeeded)
        assertEquals(R.string.folder_unreachable, model.message)
        assertEquals(Screen.Start, model.screen)
    }

    @Test
    fun `picking a moved folder again brings everything back`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.move()

        doAndWait { model.openCollections() }
        assertTrue(model.folderNeeded)
        pickFolder()

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertEquals(CASTLE, model.contents.image(CASTLE_PAGE)!!.original)
    }

    @Test
    fun `after a reinstall, picking the old folder brings images and collections back`() {
        folder.gain(CASTLE, redImage())
        folder.gain(CASTLE_PAGE, redImage())
        folder.gain(
            "collections.json",
            """
            {
              "version": 1,
              "originals": { "castle-coloring-page.png": "castle.png" },
              "collections": [
                { "id": "1", "name": "Frozen", "images": ["castle-coloring-page.png", "castle.png"] },
                { "id": "2", "name": "Cars", "images": [] }
              ]
            }
            """.toByteArray()
        )

        doAndWait { model.openCollections() }
        assertTrue(model.folderNeeded)
        pickFolder()

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE, CASTLE), "Cars" to emptyList()), collections())
        assertEquals(mapOf(CASTLE to true, CASTLE_PAGE to false), allImages())
    }

    @Test
    fun `a folder picked after Android closed the app is used, and the user is told to start again`() {
        // A new model knows nothing about what the folder was for.
        pickFolder()
        assertEquals(R.string.folder_picked_late, model.message)

        openCollections()
    }

    @Test
    fun `a new folder is suggested only while there is none`() {
        assertTrue(model.suggestNewFolder)
        useFolder()
        folder.unreachable = true
        doAndWait { model.openCollections() }

        assertTrue(model.folderNeeded)
        assertFalse(model.suggestNewFolder)
    }

    // The list

    @Test
    fun `a list written with org json is read in full`() {
        useFolderWithListFromOrgJson()

        openCollections()

        assertEquals(
            mapOf("Ledové \"království\" 1/2 \\ ❄️" to listOf(CASTLE_PAGE, CASTLE), "Cars" to emptyList()),
            collections()
        )
        assertEquals(mapOf(CASTLE to true, CASTLE_PAGE to false, "olaf.png" to true), allImages())
    }

    @Test
    fun `changing a list written with org json keeps its format`() {
        useFolderWithListFromOrgJson()
        openCollections()

        doAndWait { model.renameCollection(idOf("Cars"), "Trucks") }

        assertEquals(
            Json.parseToJsonElement(LIST_FROM_ORG_JSON.replace("Cars", "Trucks")),
            Json.parseToJsonElement(folder.bytes("collections.json").decodeToString())
        )
    }

    @Test
    fun `an image listed twice in a collection is shown once`() {
        checkFrozenHoldsCastle(
            """
            {
              "version": 1,
              "originals": {},
              "collections": [{ "id": "1", "name": "Frozen", "images": ["castle.png", "castle.png"] }]
            }
            """
        )
    }

    @Test
    fun `unknown fields in the list do no harm`() {
        checkFrozenHoldsCastle(
            """
            {
              "version": 1,
              "note": "mine",
              "originals": {},
              "collections": [{ "id": "1", "name": "Frozen", "color": "blue", "images": ["castle.png"] }]
            }
            """
        )
    }

    @Test
    fun `a list from a newer version of the app is set aside`() {
        checkSetAside("""{ "version": 2, "originals": {}, "collections": [] }""")
    }

    @Test
    fun `a list without its collections is set aside`() {
        checkSetAside("""{ "version": 1, "originals": {} }""")
    }

    @Test
    fun `a damaged list is set aside and the app starts with no collections`() {
        folder.gain("collections.json", "{ \"version\": 1, \"coll".toByteArray())
        folder.gain(CASTLE_PAGE, redImage())
        useFolder()

        openCollections()

        assertEquals(emptyMap<String, List<String>>(), collections())
        assertEquals(mapOf(CASTLE_PAGE to false), allImages())
        assertEquals(setOf("collections-damaged.json", CASTLE_PAGE), folder.names)
    }

    @Test
    fun `a crash between deleting the old list and naming the new one loses nothing`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.failsToRenameTo = "collections.json"
        doAndWait { model.createCollection("Cars") }
        assertFalse("collections.json" in folder.names)

        folder.failsToRenameTo = null
        refresh()

        assertEquals(setOf("Cars", "Frozen"), collections().keys)
        assertEquals(setOf(CASTLE, CASTLE_PAGE, "collections.json"), folder.names)
    }

    @Test
    fun `half-written files from a crash are not used, and go away`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        folder.gain("collections.json.tmp", "{ \"vers".toByteArray())
        folder.gain("paper-rescue-1234.tmp", byteArrayOf(1, 2, 3))

        openCollections()

        assertEquals(mapOf("Frozen" to listOf(CASTLE_PAGE)), collections())
        assertEquals(setOf(CASTLE, CASTLE_PAGE, "collections.json"), folder.names)
    }

    private fun useFolderWithListFromOrgJson() {
        listOf(CASTLE, CASTLE_PAGE, "olaf.png").forEach { folder.gain(it, redImage()) }
        folder.gain("collections.json", LIST_FROM_ORG_JSON.toByteArray())
        useFolder()
    }

    private fun checkFrozenHoldsCastle(list: String) {
        folder.gain(CASTLE, redImage())
        folder.gain("collections.json", list.toByteArray())
        useFolder()

        openCollections()

        assertEquals(mapOf("Frozen" to listOf(CASTLE)), collections())
    }

    private fun checkSetAside(list: String) {
        folder.gain("collections.json", list.toByteArray())
        useFolder()

        openCollections()

        assertEquals(emptyMap<String, List<String>>(), collections())
        assertEquals(setOf("collections-damaged.json"), folder.names)
        assertEquals(list, folder.bytes("collections-damaged.json").decodeToString())
    }

    private fun keepIn(newCollection: String, image: String) {
        convert(images.add(image, redImage()))
        doAndWait { model.addToNewCollection(newCollection, imageToAdd()) }
    }

    private fun openCollections() {
        doAndWait { model.openCollections() }
        assertEquals(Screen.Collections, model.screen)
    }

    /** What happens when the user comes back from another app. */
    private fun refresh() {
        if (model.screen != Screen.Collections && model.screen !is Screen.Kept) openCollections()
        val before = model.contents
        model.refresh()
        waitUntil { model.contents !== before }
        letBackgroundWorkFinish()
    }

    private fun collections() = model.contents.collections.associate { it.name to it.images }
    private fun idOf(collection: String) = model.contents.collections.first { it.name == collection }.id

    /** Each image, and whether it is labeled as an original. */
    private fun allImages() = model.contents.images.associate { it.name to it.isOriginal }
}
