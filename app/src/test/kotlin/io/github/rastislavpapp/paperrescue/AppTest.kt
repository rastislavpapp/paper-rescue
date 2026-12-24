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
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/** Drives the app through [MainViewModel], with fakes for the other apps and the image folder. */
abstract class AppTest {

    protected val images = FakeImages.install()
    protected val folder = FakeImageFolder.install()
    protected val model = MainViewModel(ApplicationProvider.getApplicationContext())

    protected fun convert(image: Uri) {
        model.open(image)
        waitUntil { model.screen is Screen.Result }
    }

    protected fun pickFolder() {
        model.folderPickerOpened()
        model.folderPicked(folder.address)
        waitUntil { !model.busy }
    }

    /** For tests that are not about choosing the folder. */
    protected fun useFolder() = pickFolder()

    protected fun redImage(): Bitmap = createBitmap(4, 4).apply { eraseColor(Color.RED) }

    /** Runs the main thread until [condition] holds, as background work reports back to it. */
    protected fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out on ${model.screen}, message ${model.message}" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** For checking that something does not happen, which leaves nothing to wait for. */
    protected fun letBackgroundWorkFinish() {
        repeat(50) {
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
