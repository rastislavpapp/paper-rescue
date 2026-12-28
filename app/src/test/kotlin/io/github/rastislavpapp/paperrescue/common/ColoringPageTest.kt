/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.scale
import io.github.rastislavpapp.paperrescue.coloringpage.LIGHTEST_INK
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `the first preview is the image itself, and later ones are sketches`() {
        val reports = mutableListOf<PageProgress>()

        toColoringPage(image(Color.RED) { drawCircle(350f, 350f, 200f, fill(Color.BLUE)) }) { reports += it }

        assertEquals(Color.RED, reports.first().preview!![0, 0])
        assertEquals(Color.WHITE, reports.last().preview!![0, 0])
        assertEquals(5, reports.map { it.preview }.distinct().size)
    }

    @Test
    fun `a color area keeps only its border, even if the brightness is the same`() {
        val green = Color.rgb(0, 130, 0)
        val redAsBrightAsGreen = Color.rgb(255, 0, 0)

        val page = toColoringPage(image(green) { drawCircle(350f, 350f, 200f, fill(redAsBrightAsGreen)) })

        assertTrue(page.linesAcrossMiddle() >= 2)
        assertEquals(Color.WHITE, page[page.width / 2, page.height / 2])
    }

    @Test
    fun `a thin drawn outline becomes one line`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(350f, 350f, 200f, fill(Color.rgb(245, 210, 45)))
                drawCircle(350f, 350f, 200f, outline(Color.BLACK, 2f))
            }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a soft border gets a line too`() {
        val soft = image(Color.rgb(135, 185, 245)) { drawCircle(350f, 350f, 200f, fill(Color.rgb(250, 170, 220))) }
            .scale(200, 200).scale(700, 700)

        assertTrue(toColoringPage(soft).linesAcrossMiddle() >= 2)
    }

    @Test
    fun `a large black area stays white inside`() {
        val page = toColoringPage(image(Color.WHITE) { drawCircle(350f, 350f, 100f, fill(Color.BLACK)) })

        assertEquals(2, page.linesAcrossMiddle())
        assertEquals(Color.WHITE, page[page.width / 2, page.height / 2])
    }

    @Test
    fun `a small black area, such as a pupil, does not vanish`() {
        val page = toColoringPage(image(Color.WHITE) { drawCircle(350f, 350f, 6f, fill(Color.BLACK)) })

        assertTrue(page.linesAcrossMiddle() >= 1)
    }

    @Test
    fun `a pupil becomes solid black`() {
        val page = toColoringPage(image(Color.WHITE) { drawCircle(350f, 350f, 15f, fill(Color.BLACK)) })

        assertEquals(Color.BLACK, page[page.width / 2, page.height / 2])
        assertEquals(1, page.linesAcrossMiddle())
    }

    @Test
    fun `a pupil that runs into a dark lid becomes solid like the other one`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(310f, 350f, 14f, fill(Color.BLACK))
                drawCircle(390f, 350f, 14f, fill(Color.BLACK))
                drawRect(365f, 334f, 425f, 342f, fill(Color.BLACK))
            }
        )

        assertTrue(page.isSolidAt(310, 350))
        assertTrue(page.isSolidAt(390, 350))
    }

    @Test
    fun `a pupil with a highlight at its rim becomes solid, but not the highlight`() {
        val page = toColoringPage(
            image(Color.rgb(90, 150, 200)) {
                drawCircle(350f, 350f, 16f, fill(Color.rgb(20, 20, 20)))
                drawCircle(358f, 342f, 6f, fill(Color.WHITE))
            }
        )

        assertTrue(page.isSolidAt(345, 355))
        assertEquals(Color.WHITE, page[3 * 358, 3 * 342])
    }

    @Test
    fun `two dark areas with a light gap from below, such as trousers, do not become solid`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawRoundRect(330f, 330f, 370f, 372f, 8f, 8f, fill(Color.rgb(20, 20, 20)))
                drawRect(348f, 345f, 352f, 372f, fill(Color.WHITE))
            }
        )

        assertTrue(!page.isSolidAt(339, 350))
        assertTrue(!page.isSolidAt(361, 350))
    }

    @Test
    fun `a spot too pale for a pupil becomes solid only if there are two alike`() {
        val pale = fill(Color.rgb(34, 34, 34))
        val one = toColoringPage(image(Color.WHITE) { drawCircle(310f, 350f, 14f, pale) })
        val two = toColoringPage(
            image(Color.WHITE) {
                drawCircle(310f, 350f, 14f, pale)
                drawCircle(390f, 350f, 14f, pale)
            }
        )

        assertTrue(!one.isSolidAt(310, 350))
        assertTrue(two.isSolidAt(310, 350))
        assertTrue(two.isSolidAt(390, 350))
    }

    @Test
    fun `a dark spot beside two pupils, such as an ear, does not become solid with them`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(310f, 350f, 14f, fill(Color.BLACK))
                drawCircle(370f, 350f, 14f, fill(Color.BLACK))
                drawCircle(430f, 350f, 14f, fill(Color.rgb(45, 45, 45)))
            }
        )

        assertTrue(page.isSolidAt(310, 350))
        assertTrue(page.isSolidAt(370, 350))
        assertTrue(!page.isSolidAt(430, 350))
    }

    @Test
    fun `a dark area without light around it, such as a fold in dark clothes, does not become solid`() {
        val page = toColoringPage(image(Color.rgb(70, 60, 60)) { drawCircle(350f, 350f, 15f, fill(Color.rgb(15, 15, 15))) })

        assertEquals(Color.WHITE, page[page.width / 2, page.height / 2])
    }

    @Test
    fun `a dark triangle, such as the gap between an arm and a body, does not become solid`() {
        val gap = Path().apply {
            moveTo(330f, 335f)
            lineTo(370f, 335f)
            lineTo(350f, 375f)
            close()
        }
        val page = toColoringPage(image(Color.WHITE) { drawPath(gap, fill(Color.rgb(20, 20, 20))) })

        assertEquals(Color.WHITE, page[page.width / 2, page.height / 2])
    }

    @Test
    fun `a broad drawn outline becomes one line, not one on each side`() {
        val page = toColoringPage(
            image(Color.rgb(135, 185, 245)) {
                drawCircle(350f, 350f, 200f, fill(Color.rgb(255, 175, 220)))
                drawCircle(350f, 350f, 200f, outline(Color.rgb(225, 130, 185), 7f))
            }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a drawn outline keeps its width`() {
        for (width in listOf(5, 9, 14)) {
            val page = toColoringPage(
                image(Color.WHITE) {
                    drawCircle(350f, 350f, 200f, fill(Color.rgb(245, 210, 45)))
                    drawCircle(350f, 350f, 200f, outline(Color.BLACK, width.toFloat()))
                }
            )

            // The page is three times as large as the image, and the outline is crossed twice.
            val drawn = page.darkAcrossMiddle() / 2.0 / 3
            assertEquals(width.toDouble(), drawn, 0.5)
        }
    }

    @Test
    fun `a line that is no drawn outline gets the width of the outlines too`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(350f, 350f, 200f, outline(Color.BLACK, 1.5f))
                drawRect(300f, 300f, 400f, 400f, fill(Color.rgb(250, 170, 60)))
            }
        )

        val widths = page.lineWidthsAcrossMiddle()
        assertEquals(4, widths.size)
        assertTrue("$widths", widths.max() - widths.min() <= 1)
    }

    @Test
    fun `a broad outline does not get narrow behind places where its sides are hidden`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawCircle(350f, 350f, 300f, outline(Color.BLACK, 12f))
                drawLine(150f, 350f, 550f, 350f, outline(Color.BLACK, 12f))
                for (x in listOf(420f, 446f, 472f, 498f)) drawRect(x, 338f, x + 6, 362f, fill(Color.BLACK))
            }
        )

        assertTrue(page.isSolidAt(250, 350))
        assertTrue(page.isSolidAt(485, 350))
    }

    @Test
    fun `where drawn outlines cross, there is no blob`() {
        val page = toColoringPage(
            image(Color.WHITE) {
                drawLine(100f, 100f, 600f, 600f, outline(Color.BLACK, 6f))
                drawLine(100f, 600f, 600f, 100f, outline(Color.BLACK, 6f))
                drawLine(350f, 50f, 350f, 650f, outline(Color.BLACK, 6f))
            }
        )

        // 20 pixels below the crossing, the three lines are apart in the image.
        assertEquals(3, (1 until page.width).count { page.isDark(it, 3 * 370) && !page.isDark(it - 1, 3 * 370) })
    }

    @Test
    fun `a broad light outline becomes one line too`() {
        val page = toColoringPage(
            image(Color.rgb(135, 185, 245)) { drawCircle(350f, 350f, 200f, outline(Color.WHITE, 6f)) }
        )

        assertEquals(2, page.linesAcrossMiddle())
    }

    @Test
    fun `a long, very faint edge in a calm place, such as a wall in the dark, shows in gray`() {
        val page = toColoringPage(image(Color.rgb(60, 60, 70)) { drawRect(0f, 0f, 350f, 700f, fill(Color.rgb(72, 72, 82))) })

        assertTrue(page.darkestAcrossMiddle() in 40..200)
    }

    @Test
    fun `specks and grain leave no ink`() {
        val random = Random(1)
        val page = toColoringPage(
            image(Color.rgb(60, 110, 190)) {
                repeat(2000) {
                    val shade = random.nextInt(-8, 9)
                    val color = Color.rgb(60 + shade, 110 + shade, 190 + shade)
                    drawCircle(random.nextInt(700).toFloat(), random.nextInt(700).toFloat(), 1f, fill(color))
                }
            }
        )

        assertEquals(0, page.inkedPixels())
    }

    @Test
    fun `grain leaves no gaps in a long straight border`() {
        val random = Random(1)
        val strip = createBitmap(700, 100)
        Canvas(strip).apply {
            drawColor(Color.rgb(180, 180, 180))
            drawRect(0f, 50f, 700f, 100f, fill(Color.rgb(130, 130, 130)))
            repeat(8500) {
                val grain = fill(if (random.nextBoolean()) Color.WHITE else Color.BLACK).apply { alpha = 12 }
                drawCircle(random.nextInt(700).toFloat(), random.nextInt(100).toFloat(), 1f, grain)
            }
        }

        val page = toColoringPage(strip)

        val besideBorder = page.height / 2 - 8..page.height / 2 + 8
        assertEquals(0, (100 until page.width - 100).count { x -> besideBorder.none { y -> page.isDark(x, y) } })
    }

    @Test
    fun `fine lines close together stay apart`() {
        val stripes = createBitmap(2100, 60)
        Canvas(stripes).apply {
            drawColor(Color.rgb(200, 200, 200))
            for (left in 900 until 940 step 4) {
                drawRect(left.toFloat(), 0f, left + 2f, 60f, fill(Color.rgb(150, 150, 150)))
            }
        }

        assertEquals(10, toColoringPage(stripes).linesAcrossMiddle())
    }

    @Test
    fun `a faint line is gray, a strong one black`() {
        val background = Color.rgb(200, 200, 200)
        val faint = toColoringPage(image(background) { drawCircle(350f, 350f, 200f, outline(Color.rgb(170, 170, 170), 2f)) })
        val strong = toColoringPage(image(background) { drawCircle(350f, 350f, 200f, outline(Color.BLACK, 2f)) })

        assertTrue(faint.darkestAcrossMiddle() in 40..160)
        assertEquals(0, strong.darkestAcrossMiddle())
    }

    @Test
    fun `a small faint mark in a calm place, such as an eyebrow, stays`() {
        val page = toColoringPage(
            image(Color.rgb(140, 135, 140)) { drawRect(346f, 349f, 354f, 351f, fill(Color.rgb(120, 115, 120))) }
        )

        assertTrue(page.inkedPixels() > 0)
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

    private fun Bitmap.inkedPixels(): Int = (0 until height).sumOf { y -> (0 until width).count { x -> isDark(x, y) } }

    /** How many separate lines there are from left to right, halfway down. */
    private fun Bitmap.linesAcrossMiddle(): Int =
        (1 until width).count { isDark(it, height / 2) && !isDark(it - 1, height / 2) }

    private fun Bitmap.lineWidthsAcrossMiddle(): List<Int> =
        (0 until width).joinToString("") { if (isDark(it, height / 2)) "x" else " " }.split(" ")
            .filter { it.isNotEmpty() }.map { it.length }

    private fun Bitmap.darkAcrossMiddle(): Int = (0 until width).count { isDark(it, height / 2) }

    /** Whether the page is black around a point of the original, which is a third of its size. */
    private fun Bitmap.isSolidAt(x: Int, y: Int): Boolean =
        (-3..3).all { dy -> (-3..3).all { dx -> this[3 * x + dx, 3 * y + dy] == Color.BLACK } }

    private fun Bitmap.darkestAcrossMiddle(): Int = (0 until width).minOf { Color.red(this[it, height / 2]) }

    private fun Bitmap.isDark(x: Int, y: Int) = Color.red(this[x, y]) < LIGHTEST_INK
}
