/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ColoringPageTest {

    @Test
    fun `transparent areas become white`() {
        val page = toColoringPage(createBitmap(100, 50))

        assertEquals(0, page.linesAcrossMiddle())
        assertEquals(Color.WHITE, page[0, 0])
    }

    @Test
    fun `a color area keeps only its border, even if the brightness is the same`() {
        val green = Color.rgb(0, 130, 0)
        val redAsBrightAsGreen = Color.rgb(255, 0, 0)

        val page = toColoringPage(image(green) { drawCircle(350f, 350f, 200f, fill(redAsBrightAsGreen)) })

        assertEquals(2, page.linesAcrossMiddle())
        assertEquals(Color.WHITE, page[700, 700])
    }

    @Test
    fun `a drawn outline becomes one line, not one on each side`() {
        val pink = Color.rgb(255, 180, 220)
        val darkerPink = Color.rgb(225, 130, 185)

        val page = toColoringPage(
            image(Color.rgb(135, 185, 245)) {
                drawCircle(350f, 350f, 200f, fill(pink))
                drawCircle(350f, 350f, 200f, outline(darkerPink, 8f))
            }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a drawn outline that reaches the edge of the image still becomes one line`() {
        val yellow = Color.rgb(245, 210, 45)

        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(350f, 350f, 200f, fill(yellow))
                drawCircle(350f, 350f, 200f, outline(Color.BLACK, 6f))
                drawLine(350f, 0f, 350f, 150f, outline(Color.BLACK, 6f))
            }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a large area of nearly the same color as its surroundings gets a border`() {
        val pink = Color.rgb(255, 180, 220)
        val cheek = Color.rgb(255, 155, 220)

        val page = toColoringPage(image(pink) { drawCircle(350f, 350f, 100f, fill(cheek)) })

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a drawn outline that is weak on its inside still becomes one line`() {
        val pink = Color.rgb(255, 180, 220)
        val slightlyDarkerPink = Color.rgb(250, 154, 215)

        val page = toColoringPage(
            image(Color.rgb(135, 225, 245)) {
                drawCircle(350f, 350f, 200f, fill(pink))
                drawCircle(350f, 350f, 200f, outline(slightlyDarkerPink, 10f))
            }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a light shape as narrow as an outline keeps both borders`() {
        val page = toColoringPage(
            image(Color.rgb(135, 185, 245)) { drawRect(345f, 100f, 355f, 600f, fill(Color.rgb(250, 180, 220))) }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a small black area, such as a pupil, keeps only its border`() {
        val page = toColoringPage(image(Color.WHITE) { drawCircle(350f, 350f, 15f, fill(Color.BLACK)) })

        assertEquals(2, page.linesAcrossMiddle())
        assertEquals(Color.WHITE, page[700, 700])
    }

    @Test
    fun `an extremely narrow image does not fail`() {
        val page = toColoringPage(createBitmap(3000, 1))

        assertEquals(1, page.height)
    }

    private fun image(background: Int, draw: Canvas.() -> Unit): Bitmap =
        createBitmap(700, 700).also { Canvas(it).apply { drawColor(background) }.draw() }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun outline(color: Int, width: Float) = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    /** How many separate black lines there are from left to right, halfway down. */
    private fun Bitmap.linesAcrossMiddle(): Int =
        (1 until width).count { isDark(it, height / 2) && !isDark(it - 1, height / 2) }

    private fun Bitmap.isDark(x: Int, y: Int) = Color.red(this[x, y]) < 128
}
