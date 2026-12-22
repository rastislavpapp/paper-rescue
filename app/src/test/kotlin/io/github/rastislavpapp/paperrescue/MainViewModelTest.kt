/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MainViewModelTest {

    private val images = FakeImages.install()
    private val gallery = FakeGallery.install()
    private val model = MainViewModel(ApplicationProvider.getApplicationContext())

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
    fun `saving twice in a row saves one copy`() {
        model.save(redImage())
        model.save(redImage())
        waitUntil { !model.busy }

        assertEquals(1, gallery.saved)
        assertEquals(R.string.saved, model.message)
    }

    @Test
    fun `a failed save shows a message and can be tried again`() {
        gallery.refuses = true
        model.save(redImage())
        waitUntil { !model.busy }
        assertEquals(R.string.save_failed, model.message)

        gallery.refuses = false
        model.save(redImage())
        waitUntil { !model.busy }
        assertEquals(R.string.saved, model.message)
    }

    @Test
    fun `an abandoned image that fails late does not replace the next one`() {
        val abandoned = images.addSlowAndBroken("abandoned")
        model.open(abandoned.uri)
        abandoned.awaitOpened()
        model.backToStart()

        model.open(images.add("next", redImage()))
        waitUntil { model.screen is Screen.Result }
        abandoned.finish()
        letBackgroundWorkFinish()

        assertTrue("${model.screen}", model.screen is Screen.Result)
        assertNull(model.message)
    }

    private fun redImage(): Bitmap = createBitmap(4, 4).apply { eraseColor(Color.RED) }

    /** Runs the main thread until [condition] holds, as background work reports back to it. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out on ${model.screen}, message ${model.message}" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** For checking that something does not happen, which leaves nothing to wait for. */
    private fun letBackgroundWorkFinish() {
        repeat(50) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }
}
