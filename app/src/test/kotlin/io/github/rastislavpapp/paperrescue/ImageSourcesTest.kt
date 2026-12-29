/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import io.github.rastislavpapp.paperrescue.cropping.Corner
import io.github.rastislavpapp.paperrescue.cropping.Corners
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

private const val LIST = "collections.json"
private val CASTLES = mapOf(CASTLE_PAGE to CASTLE)

/** Where the image for a coloring page can come from. */
@RunWith(RobolectricTestRunner::class)
class ImageSourcesTest : AppTest() {

    // The sheet

    @Test
    fun `the sheet stays open when the photo picker is cancelled, and closes once it gives an image`() {
        model.showImageSources()
        assertTrue(model.imageSourcesShown)

        // The photo picker does not call the model when it is cancelled.
        convert(images.add(CASTLE, redImage()))
        assertFalse(model.imageSourcesShown)
        model.back()

        assertEquals(Screen.Start, model.screen)
        assertFalse(model.imageSourcesShown)
    }

    @Test
    fun `the sheet offers the collections once a folder has been picked, even if it cannot be reached`() {
        assertFalse(model.folderWasPicked)
        useFolder()
        folder.unreachable = true

        assertTrue(model.folderWasPicked)
    }

    // Collections

    @Test
    fun `an image chosen from any grid is converted, and Back returns to that grid to choose another`() {
        useFolderWith("Frozen" to listOf(CASTLE), originals = CASTLES)
        model.back()
        val grids = mapOf(
            Screen.AllImages to model::openAllImages,
            Screen.Originals to model::openOriginals,
            Screen.Collection("Frozen") to { model.openCollection("Frozen") }
        )
        for ((grid, open) in grids) {
            chooseFromCollections()
            open()

            makeColoringPageOf(CASTLE)
            assertTrue(model.screen is Screen.Result)
            model.back()

            assertEquals(listOf(Screen.Start, Screen.Collections, grid), model.screens)
            assertTrue(model.choosingImage)
            model.back()
            model.back()
            model.hideImageSources()
        }
    }

    @Test
    fun `Back from the collections returns to the sheet`() {
        useFolder()
        chooseFromCollections()
        assertFalse(model.imageSourcesShown)

        model.back()

        assertEquals(Screen.Start, model.screen)
        assertTrue(model.imageSourcesShown)
    }

    @Test
    fun `from the sidebar, collections open to look at images, not to choose one`() {
        useFolder()
        chooseFromCollections()
        model.back()
        model.hideImageSources()

        openCollections()

        assertFalse(model.choosingImage)
    }

    @Test
    fun `closing the sheet while the folder is read opens no collections`() {
        useFolder()
        model.showImageSources()

        folder.withoutAnswering {
            model.chooseFromCollections()
            model.hideImageSources()
        }
        waitUntil { !model.busy }

        assertEquals(listOf(Screen.Start), model.screens)
    }

    @Test
    fun `if the folder cannot be reached, the user picks it again and goes on choosing`() {
        useFolder()
        model.showImageSources()
        folder.unreachable = true

        doAndWait { model.chooseFromCollections() }
        assertTrue(model.folderNeeded)
        assertTrue(model.imageSourcesShown)
        folder.unreachable = false
        pickFolder()

        assertEquals(Screen.Collections, model.screen)
        assertTrue(model.choosingImage)
    }

    @Test
    fun `a chosen image that cannot be opened leads back to the grid with a message`() {
        useFolder()
        folder.gain(CASTLE, "no image".toByteArray())
        chooseFromCollections()
        model.openAllImages()

        model.makeColoringPage(CASTLE)
        waitUntil { model.screen == Screen.AllImages }

        assertEquals(R.string.open_failed, model.message?.text)
        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `a second tap before the coloring page appears does nothing`() {
        useFolderWith(others = listOf(CASTLE, OLAF))
        model.makeColoringPage(CASTLE)
        val screens = model.screens

        model.makeColoringPage(OLAF)

        assertEquals(screens, model.screens)
    }

    // The button on an opened image

    @Test
    fun `the button is on images and originals, but not on coloring pages`() {
        useFolderWith(others = listOf(OLAF), originals = CASTLES)

        assertTrue(model.offersColoringPage(OLAF))
        assertTrue(model.offersColoringPage(CASTLE))
        assertFalse(model.offersColoringPage(CASTLE_PAGE))
    }

    @Test
    fun `the button is also on a coloring page whose original is gone, as nothing tells it apart`() {
        useFolderWith(originals = CASTLES)
        folder.lose(CASTLE)
        refresh()

        assertTrue(model.offersColoringPage(CASTLE_PAGE))
    }

    @Test
    fun `Back from the coloring page returns to the opened image`() {
        useFolderWith(others = listOf(CASTLE))
        model.openAllImages()
        model.openKept(CASTLE)
        val before = model.screens

        makeColoringPageOf(CASTLE)
        model.back()

        assertEquals(before, model.screens)
    }

    // The camera

    @Test
    fun `a photo is converted, and is in the image folder only once its coloring page is saved`() {
        useFolder()
        model.showImageSources()
        val photo = takePhoto(redImage())
        assertFalse(model.imageSourcesShown)
        crop(Corners.WHOLE)
        assertEquals(emptySet<String>(), folder.names)

        doAndWait { model.save(newColoringPage()) }

        assertEquals(setOf("image.png", "image-coloring-page.png", LIST), folder.names)
        assertArrayEquals(photo, folder.bytes("image.png"))
        model.back()
        model.back()
        assertEquals(listOf(Screen.Start), model.screens)
        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `only the chosen part of a photo is converted, but the whole photo is kept as the original`() {
        useFolder()
        val photo = takePhoto(createBitmap(100, 4).apply { eraseColor(Color.RED) })
        crop(corners(right = 0.5f, bottom = 0.25f))

        // The part is 50 x 1 pixels, and the photo 100 x 4.
        val page = imageOnScreen!!
        assertEquals(50f, page.width.toFloat() / page.height, 1f)
        doAndWait { model.save(newColoringPage()) }
        assertArrayEquals(photo, folder.bytes("image.png"))
    }

    @Test
    fun `Back from the coloring page returns to the photo, to crop it differently`() {
        takePhoto(redImage())
        val cropping = model.screens
        crop(corners(right = 0.5f))

        model.back()
        assertEquals(cropping, model.screens)
        crop(corners(right = 0.6f))

        assertEquals(cropping, model.screens.dropLast(1))
        assertEquals(1, cachedCopies().size)
    }

    @Test
    fun `a second tap on Continue does nothing`() {
        takePhoto(redImage())
        val photo = model.screen as Screen.Crop
        model.makeColoringPage(photo, corners(right = 0.5f))
        val screens = model.screens

        model.makeColoringPage(photo, Corners.WHOLE)

        assertEquals(screens, model.screens)
    }

    @Test
    fun `leaving a photo without using it deletes it`() {
        takePhoto(redImage())
        waitUntil { cropOnScreen != null }

        model.back()

        assertEquals(listOf(Screen.Start), model.screens)
        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `a TV in the photo is suggested as the part to use`() {
        val tv = Rect(100, 80, 260, 170)
        val frame = Rect(tv).apply { inset(-6, -6) }
        takePhoto(createBitmap(400, 300).apply {
            eraseColor(Color.GRAY)
            Canvas(this).run {
                drawRect(frame, Paint().apply { color = Color.BLACK })
                drawRect(tv, Paint().apply { color = Color.YELLOW })
            }
        })
        waitUntil { cropOnScreen != null }

        // How exactly it fits is not what this is about.
        assertEquals(tv.width() * tv.height() / (400f * 300f), cropOnScreen!!.corners.area, 0.02f)
    }

    @Test
    fun `without a TV in the photo, the whole photo is suggested`() {
        takePhoto(createBitmap(400, 300).apply { eraseColor(Color.GRAY) })
        waitUntil { cropOnScreen != null }

        assertEquals(Corners.WHOLE, cropOnScreen!!.corners)
    }

    @Test
    fun `the chosen part is still there after Back from the coloring page`() {
        takePhoto(redImage())
        waitUntil { cropOnScreen != null }
        cropOnScreen!!.choose(corners(right = 0.5f))
        crop(cropOnScreen!!.corners)

        model.back()

        assertEquals(corners(right = 0.5f), cropOnScreen!!.corners)
    }

    @Test
    fun `cancelling the camera returns to the sheet and leaves no file behind`() {
        model.showImageSources()
        model.takePhoto { write(it, redImage()) }

        model.photoTaken(false)

        assertTrue(model.imageSourcesShown)
        assertNull(model.message)
        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `a second tap on the camera does not open it again, and the photo is not lost`() {
        model.showImageSources()
        var opened = 0
        repeat(2) {
            model.takePhoto {
                opened++
                write(it, redImage())
            }
        }

        model.photoTaken(true)
        waitUntil { cropOnScreen != null }

        assertEquals(1, opened)
    }

    @Test
    fun `a phone without a camera app gets a message, and the sheet stays open`() {
        model.showImageSources()

        model.takePhoto { throw ActivityNotFoundException() }

        assertEquals(R.string.no_camera, model.message?.text)
        assertTrue(model.imageSourcesShown)
        assertEquals(0, cachedCopies().size)
    }

    @Test
    fun `a camera that stores nothing leads to the start with a message`() {
        model.showImageSources()
        model.takePhoto {}

        model.photoTaken(true)
        waitUntil { model.screen == Screen.Start }

        assertEquals(R.string.open_failed, model.message?.text)
    }

    @Test
    fun `a photo taken before Android closed the app is lost, and the app is on the start screen`() {
        // A new model knows nothing about the photo.
        model.photoTaken(true)

        assertEquals(listOf(Screen.Start), model.screens)
        assertNull(model.message)
    }

    @Test
    fun `the camera app is given access to write the photo`() {
        val context = ApplicationProvider.getApplicationContext<PaperRescueApp>()
        val file = Uri.parse("content://test.images/photo")

        val intent = TakePhoto().createIntent(context, file)

        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, intent.action)
        assertEquals(file, intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT, Uri::class.java))
        assertEquals(file, intent.clipData!!.getItemAt(0).uri)
        assertEquals(Intent.FLAG_GRANT_WRITE_URI_PERMISSION, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    // Saving

    @Test
    fun `saving a coloring page of an image in the folder does not store that image again`() {
        useFolder()
        folder.gain("holiday.png", redImage())
        val before = folder.bytes("holiday.png")
        chooseFromCollections()
        makeColoringPageOf("holiday.png")

        doAndWait { model.save(newColoringPage()) }

        assertEquals(setOf("holiday.png", "holiday-coloring-page.png", LIST), folder.names)
        assertArrayEquals(before, folder.bytes("holiday.png"))
        assertEquals("holiday.png", model.contents.image("holiday-coloring-page.png")!!.original)
        assertEquals(R.string.saved, model.message?.text)
    }

    @Test
    fun `converting an original again and saving the same result says that it is saved already`() {
        useFolder()
        keepIn("Frozen", CASTLE)
        model.back()
        chooseFromCollections()
        makeColoringPageOf(CASTLE)

        doAndWait { model.save(newColoringPage()) }

        assertEquals(R.string.already_saved, model.message?.text)
        assertEquals(setOf(CASTLE, CASTLE_PAGE, LIST), folder.names)
    }

    @Test
    fun `a coloring page can be chosen, and becomes the original of the result`() {
        useFolderWith(originals = CASTLES)
        // Of another size than its original, so that the result is a new image.
        folder.gain(CASTLE_PAGE, tallerImage())
        model.back()
        chooseFromCollections()
        makeColoringPageOf(CASTLE_PAGE)

        doAndWait { model.save(newColoringPage()) }

        val result = model.keptAs(model.screen as Screen.Result)!!
        assertEquals(CASTLE_PAGE, model.contents.image(result)!!.original)
        assertEquals(setOf(CASTLE, CASTLE_PAGE), model.contents.originals.map { it.name }.toSet())
    }

    private fun chooseFromCollections() {
        model.showImageSources()
        doAndWait { model.chooseFromCollections() }
        assertEquals(Screen.Collections, model.screen)
        assertTrue(model.choosingImage)
    }

    /** The user takes a photo that looks like [image]. Returns the content of its file. */
    private fun takePhoto(image: Bitmap): ByteArray {
        lateinit var photo: ByteArray
        model.takePhoto { photo = write(it, image) }
        model.photoTaken(true)
        return photo
    }

    /** The user chooses the part of the photo between [corners], and the coloring page appears. */
    private fun crop(corners: Corners) {
        waitUntil { cropOnScreen != null }
        model.makeColoringPage(model.screen as Screen.Crop, corners)
        waitUntil { imageOnScreen != null }
    }

    /** From the top left corner of the photo to [right] and [bottom], as shares of its width and height. */
    private fun corners(right: Float = 1f, bottom: Float = 1f) =
        Corners(listOf(Corner(0f, 0f), Corner(right, 0f), Corner(right, bottom), Corner(0f, bottom)))

    /** What the camera app does with the address it is given. */
    private fun write(address: Uri, image: Bitmap): ByteArray {
        val resolver = ApplicationProvider.getApplicationContext<PaperRescueApp>().contentResolver
        val content = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        resolver.openOutputStream(address)!!.use { it.write(content) }
        return content
    }

    private fun makeColoringPageOf(image: String) {
        model.makeColoringPage(image)
        waitUntil { imageOnScreen != null }
    }
}
