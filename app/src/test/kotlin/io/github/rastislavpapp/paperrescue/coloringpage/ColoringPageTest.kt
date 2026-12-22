/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.set
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ColoringPageTest {

    @Test
    fun `transparent areas become white and black lines stay black`() {
        val image = createBitmap(2, 1)
        image[0, 0] = Color.TRANSPARENT
        image[1, 0] = Color.BLACK

        val page = toColoringPage(image)

        assertEquals(Color.WHITE, page[0, 0])
        assertEquals(Color.BLACK, page[1, 0])
    }
}
