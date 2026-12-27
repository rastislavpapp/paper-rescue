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
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/** Drives the app through [MainViewModel], with fakes for the other apps and the image folder. */
abstract class AppTest {

    protected val images = FakeImages.install()
    protected val folder = FakeImageFolder.install()
    private val app = ApplicationProvider.getApplicationContext<PaperRescueApp>()
    protected val model = MainViewModel.of(app)

    /** The view models of the open screens, as NavDisplay keeps them. */
    private val screenStores = mutableMapOf<Screen, ViewModelStore>()

    /** The image on screen, null while it is being prepared. */
    protected val imageOnScreen: Bitmap?
        get() {
            showScreens()
            val store = screenStores[model.screen] ?: return null
            return ViewModelProvider.create(store)[ImageViewModel::class].image
        }

    /** The new coloring page on screen, as the screen hands it over for keeping. */
    protected fun newColoringPage() = ImageToAdd.NewColoringPage(model.screen as Screen.Result, imageOnScreen!!)

    /** The image on screen, as the screen hands it over for adding to a collection. */
    protected fun imageToAdd(): ImageToAdd = when (val screen = model.screen) {
        is Screen.Kept -> ImageToAdd.InFolder(screen.name)
        is Screen.Result -> model.keptAs(screen)?.let(ImageToAdd::InFolder) ?: newColoringPage()
        else -> error("No image on $screen")
    }

    /** Does what NavDisplay does: gives the screen on top its view model, and clears those of closed screens. */
    private fun showScreens() {
        (screenStores.keys - model.screens.toSet()).forEach { screenStores.remove(it)!!.clear() }
        val screen = model.screen
        val factory = model.imageFactory(screen) ?: return
        screenStores.getOrPut(screen) {
            ViewModelStore().also { ViewModelProvider.create(it, factory)[ImageViewModel::class] }
        }
    }

    protected fun convert(image: Uri) {
        model.open(image)
        waitUntil { imageOnScreen != null }
    }

    protected fun pickFolder() {
        model.folderPickerOpened()
        model.folderPicked(folder.address)
        waitUntil { !model.busy }
    }

    /** For tests that are not about choosing the folder. */
    protected fun useFolder() = pickFolder()

    /** Thin, because converting enlarges it to 2100 pixels wide: a square one would take seconds in every test. */
    protected fun redImage(): Bitmap = createBitmap(100, 1).apply { eraseColor(Color.RED) }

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
}
