/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import java.io.File

internal const val CASTLE = "castle.png"
internal const val CASTLE_PAGE = "castle-coloring-page.png"
internal const val OLAF = "olaf.png"
internal const val OLAF_PAGE = "olaf-coloring-page.png"

/** Drives the app through [MainViewModel], with fakes for the other apps and the image folder. */
abstract class AppTest {

    protected val images = FakeImages.install()
    protected val folder = FakeImageFolder.install()
    private val app = ApplicationProvider.getApplicationContext<PaperRescueApp>()
    protected val model = MainViewModel.of(app)

    /** FileProvider remembers the cache folder of the first test that shares, but each test has its own. */
    @Before
    fun forgetSharedFolder() {
        val folders = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (folders.get(null) as MutableMap<*, *>).clear()
    }

    /** The view models of the open screens, as NavDisplay keeps them. */
    private val screenStores = mutableMapOf<Screen, ViewModelStore>()

    /** The image on screen, null while it is being prepared. */
    protected val imageOnScreen: Bitmap?
        get() {
            showScreens()
            val store = screenStores[model.screen] ?: return null
            return ViewModelProvider.create(store)[ImageViewModel::class].image
        }

    /** The photo on screen and the part of it chosen so far, null while the photo is being prepared. */
    protected val cropOnScreen: CropViewModel?
        get() {
            showScreens()
            val store = screenStores[model.screen] ?: return null
            return ViewModelProvider.create(store)[CropViewModel::class].takeIf { it.photo != null }
        }

    /** The shared image on screen, as the screen hands it over for keeping. */
    protected fun sharedImage() = ImagesToAdd.SharedImage(model.screen as Screen.Shared)

    /** The new coloring page on screen, as the screen hands it over for keeping. */
    protected fun newColoringPage() = ImagesToAdd.NewColoringPage(model.screen as Screen.Result, imageOnScreen!!)

    /** The image on screen, as the screen hands it over for adding to a collection. */
    protected fun imagesToAdd(): ImagesToAdd = when (val screen = model.screen) {
        is Screen.Kept -> ImagesToAdd.InFolder(listOf(screen.name))
        is Screen.Result -> model.keptAs(screen)?.let { ImagesToAdd.InFolder(listOf(it)) } ?: newColoringPage()
        is Screen.Shared -> model.keptAs(screen)?.let { ImagesToAdd.InFolder(listOf(it)) } ?: sharedImage()
        else -> error("No image on $screen")
    }

    /** Does what NavDisplay does: gives the screen on top its view model, and clears those of closed screens. */
    private fun showScreens() {
        (screenStores.keys - model.screens.toSet()).forEach { screenStores.remove(it)!!.clear() }
        val screen = model.screen
        if (screen in screenStores) return
        val store = ViewModelStore()
        if (screen is Screen.Crop) {
            ViewModelProvider.create(store, model.cropFactory(screen))[CropViewModel::class]
        } else {
            val factory = model.imageFactory(screen) ?: return
            ViewModelProvider.create(store, factory)[ImageViewModel::class]
        }
        screenStores[screen] = store
    }

    protected fun convert(image: Uri) {
        model.open(image)
        waitUntil { imageOnScreen != null }
    }

    /** Another app shares [image] to this one. */
    protected fun receive(image: Uri) {
        model.openSharedImage(image)
        waitUntil { imageOnScreen != null }
    }

    protected fun pickFolder() {
        model.folderPickerOpened()
        model.folderPicked(folder.address)
        waitUntil { !model.busy }
    }

    /** The app's own copies of the images the user opened. */
    protected fun cachedCopies() = File(app.cacheDir, "originals").list()!!.toList()

    /** For tests that are not about choosing the folder. */
    protected fun useFolder() = pickFolder()

    /** Thin, because converting enlarges it to 2100 pixels wide: a square one would take seconds in every test. */
    protected fun redImage(): Bitmap = createBitmap(100, 1).apply { eraseColor(Color.RED) }

    /** Another image than [redImage], also as a coloring page. */
    protected fun tallerImage(): Bitmap = createBitmap(100, 2).apply { eraseColor(Color.RED) }

    /** Runs the main thread until [condition] holds, as background work reports back to it. */
    protected fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out on ${model.screen}, message ${model.message}" }
            showScreens()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** For checking that something does not happen, which leaves nothing to wait for. */
    protected fun letBackgroundWorkFinish() {
        repeat(50) {
            showScreens()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** For changes that go to the image folder. */
    protected fun doAndWait(action: () -> Unit) {
        action()
        waitUntil { !model.busy }
    }

    protected fun keepIn(newCollection: String, image: String) {
        convert(images.add(image, redImage()))
        doAndWait { model.addToNewCollection(newCollection, imagesToAdd()) }
    }

    protected fun openCollections() {
        doAndWait { model.openCollections() }
        assertEquals(Screen.Collections, model.screen)
    }

    /** What happens when the user comes back from another app. */
    protected fun refresh() {
        if (model.screen == Screen.Start || model.screen is Screen.NewImage) openCollections()
        val before = model.contents
        model.refresh()
        waitUntil { model.contents !== before }
        letBackgroundWorkFinish()
    }

    protected fun collections() = model.contents.collections.associate { it.name to it.images }
    protected fun idOf(collection: String) = model.contents.collections.first { it.name == collection }.id

    protected fun coverOf(collection: String): String? =
        model.contents.coverOf(model.contents.collection(idOf(collection))!!)?.name

    /**
     * Fills the folder with small images, and [collections] by name. [originals] maps coloring pages to their
     * originals, and [covers] the names of collections to the covers set. The user has "Collections" open.
     */
    protected fun useFolderWith(
        vararg collections: Pair<String, List<String>>,
        others: List<String> = emptyList(),
        originals: Map<String, String> = emptyMap(),
        covers: Map<String, String> = emptyMap()
    ) {
        (collections.flatMap { it.second } + others + originals.keys + originals.values).distinct().forEach { folder.gain(it, redImage()) }
        val list = collections.joinToString { (name, images) ->
            val cover = covers[name]?.let { """, "cover": "$it"""" }.orEmpty()
            """{ "id": "$name", "name": "$name", "images": [${images.joinToString { "\"$it\"" }}]$cover }"""
        }
        val pairs = originals.entries.joinToString { (page, original) -> """"$page": "$original"""" }
        folder.gain(
            "collections.json",
            """{ "version": 1, "originals": { $pairs }, "collections": [$list] }""".toByteArray()
        )
        useFolder()
        openCollections()
    }
}
