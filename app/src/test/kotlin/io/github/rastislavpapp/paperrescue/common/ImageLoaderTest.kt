/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import io.github.rastislavpapp.paperrescue.FakeImages
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ImageLoaderTest {

    private val images = FakeImages.install()

    @Test
    fun `a wide image shrinks to the longest side allowed, in proportion`() {
        assertEquals(50 to 25, sizeAfterLoading(width = 200, height = 100, maxSide = 50))
    }

    @Test
    fun `a tall image shrinks to the longest side allowed, in proportion`() {
        assertEquals(25 to 50, sizeAfterLoading(width = 100, height = 200, maxSide = 50))
    }

    @Test
    fun `a small image keeps its size`() {
        assertEquals(30 to 20, sizeAfterLoading(width = 30, height = 20, maxSide = 50))
    }

    @Test
    fun `a very thin image does not shrink to nothing`() {
        assertEquals(50 to 1, sizeAfterLoading(width = 1000, height = 2, maxSide = 50))
    }

    private fun sizeAfterLoading(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val uri = images.add("image", createBitmap(width, height))
        val loaded = ImageLoader.load(ApplicationProvider.getApplicationContext(), uri, maxSide)
        return loaded.width to loaded.height
    }
}
