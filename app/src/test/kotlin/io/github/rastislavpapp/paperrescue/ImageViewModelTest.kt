/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.graphics.Bitmap
import android.os.Looper
import androidx.core.graphics.createBitmap
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep
import io.github.rastislavpapp.paperrescue.common.PageProgress
import io.github.rastislavpapp.paperrescue.common.toColoringPage
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ImageViewModelTest {

    private val image: Bitmap = createBitmap(4, 4)
    private val store = ViewModelStore()
    private var failures = 0

    @Test
    fun `the image is prepared in the background, then shown`() {
        val finish = CountDownLatch(1)
        var preparedOn: Thread? = null
        val model = create {
            preparedOn = Thread.currentThread()
            finish.await(10, TimeUnit.SECONDS)
            image
        }
        assertNull(model.image)

        finish.countDown()
        runMainThreadUntil { model.image != null }

        assertSame(image, model.image)
        assertFalse(preparedOn == Looper.getMainLooper().thread)
        assertEquals(0, failures)
    }

    @Test
    fun `an image that cannot be prepared is reported, once`() {
        val model = create { throw IOException("Broken") }

        runMainThreadUntil { failures > 0 }
        runMainThread()

        assertEquals(1, failures)
        assertNull(model.image)
    }

    @Test
    fun `closing the screen stops the work, so its image and failure go nowhere`() {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val model = create {
            started.countDown()
            finish.await(10, TimeUnit.SECONDS)
            throw IOException("Too late")
        }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        store.clear()
        finish.countDown()
        runMainThread()

        assertNull(model.image)
        assertEquals(0, failures)
    }

    @Test
    fun `after closing the screen, the work stops at its next report, which is not a failure`() {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val ended = CountDownLatch(1)
        var stoppedBy: Throwable? = null
        val model = create { report ->
            started.countDown()
            finish.await(10, TimeUnit.SECONDS)
            try {
                report(PageProgress())
            } catch (e: Throwable) {
                stoppedBy = e
                throw e
            } finally {
                ended.countDown()
            }
            image
        }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        store.clear()
        finish.countDown()
        assertTrue(ended.await(10, TimeUnit.SECONDS))
        runMainThread()

        assertTrue(stoppedBy is CancellationException)
        assertNull(model.progress)
        assertNull(model.image)
        assertEquals(0, failures)
    }

    @Test
    fun `closing the screen stops a conversion that works on several threads, which is not a failure`() {
        val smoothing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val ended = CountDownLatch(1)
        var stoppedBy: Throwable? = null
        val model = create { report ->
            try {
                toColoringPage(createBitmap(2100, 500)) { progress ->
                    report(progress)
                    if (progress.step == ConversionStep.SMOOTHING && progress.round == 1) {
                        smoothing.countDown()
                        finish.await(10, TimeUnit.SECONDS)
                    }
                }
            } catch (e: Throwable) {
                stoppedBy = e
                throw e
            } finally {
                ended.countDown()
            }
        }
        assertTrue(smoothing.await(30, TimeUnit.SECONDS))

        store.clear()
        finish.countDown()
        assertTrue(ended.await(30, TimeUnit.SECONDS))
        runMainThread()

        assertTrue(stoppedBy is CancellationException)
        assertEquals(ConversionStep.SMOOTHING, model.progress?.step)
        assertEquals(1, model.progress?.round)
        assertNull(model.image)
        assertEquals(0, failures)
    }

    @Test
    fun `progress shows while the image is prepared, and is gone after`() {
        val finish = CountDownLatch(1)
        val progress = PageProgress()
        val model = create { report ->
            report(progress)
            finish.await(10, TimeUnit.SECONDS)
            image
        }

        runMainThreadUntil { model.progress != null }
        assertSame(progress, model.progress)
        assertNull(model.image)

        finish.countDown()
        runMainThreadUntil { model.image != null }
        assertNull(model.progress)
    }

    private fun create(prepare: (report: (PageProgress) -> Unit) -> Bitmap): ImageViewModel {
        val factory = ImageViewModel.factory(onFailed = { failures++ }, prepare)
        return ViewModelProvider.create(store, factory)[ImageViewModel::class]
    }

    private fun runMainThreadUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** For checking that something does not happen, which leaves nothing to wait for. */
    private fun runMainThread() = repeat(50) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }
}
