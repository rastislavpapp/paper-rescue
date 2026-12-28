/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class ColoringPageConverterTest {
    private val converter = ColoringPageConverterFactory.create()
    private val width = converter.longSide

    @Test
    fun `a white image becomes a white page of the same size`() {
        val white = IntArray(width * 20) { WHITE }

        assertArrayEquals(white, converter.convert(white, width, 20))
    }

    @Test
    fun `transparency is ignored, and the page has none`() {
        val image = IntArray(width * 20) { if (it % width < width / 2) 0x00ffffff else 0x00000000 }

        val page = converter.convert(image, width, 20)

        assertTrue(page.all { it ushr 24 == 0xff })
        assertEquals(WHITE, page[10 * width])
        assertTrue(page.any { it != WHITE })
    }

    @Test
    fun `the image keeps its colors`() {
        val image = IntArray(width * 20) { if (it % width < width / 2) WHITE else 0xff0000ff.toInt() }
        val copy = image.copyOf()

        converter.convert(image, width, 20)

        assertArrayEquals(copy, image)
    }

    @Test
    fun `texture gets shading, pale enough to be colored over, and a plain area stays white`() {
        val height = 300
        // Grain on the left, a plain dark color on the right.
        val image = IntArray(width * height) { i ->
            val gray = if (i % width < width / 2 && (i * 7919L % 104729) % 2 == 0L) 160 else 100
            0xff shl 24 or (gray shl 16) or (gray shl 8) or gray
        }

        val page = converter.convert(image, width, height)

        fun grays(columns: IntRange) = (100 until 200).flatMap { y -> columns.map { x -> page[y * width + x] and 0xff } }
        val shaded = grays(200..800).filter { it > LIGHTEST_INK }
        assertTrue(shaded.average() < 250)
        assertTrue(shaded.min() >= 230)
        assertTrue(grays(1300..1900).all { it == 255 })
    }

    @Test
    fun `faint noise in a plain area leaves the page white`() {
        val height = 300
        val random = Random(1)
        val image = IntArray(width * height) { 0xff shl 24 or (120 + random.nextInt(-2, 3)) * 0x010101 }

        val page = converter.convert(image, width, height)

        assertTrue(page.all { it == WHITE })
    }

    @Test
    fun `an image of another size is refused`() {
        assertThrows(IllegalArgumentException::class.java) { converter.convert(IntArray(100 * 20), 100, 20) }
    }

    @Test
    fun `too few pixels for the size are refused`() {
        assertThrows(IllegalArgumentException::class.java) { converter.convert(IntArray(width), width, 20) }
    }

    @Test
    fun `every round of every step is reported, in order`() {
        val rounds = mutableListOf<Pair<ConversionStep, Int>>()

        converter.convert(IntArray(width * 20) { WHITE }, width, 20, object : ConversionProgress {
            override fun onRound(step: ConversionStep, round: Int) {
                rounds += step to round
            }
        })

        assertEquals(ConversionStep.entries.flatMap { step -> (1..step.rounds).map { step to it } }, rounds)
    }

    @Test
    fun `previews show the lines in a third of the size, even of a very thin image`() {
        for (height in listOf(1, 20)) {
            val previews = mutableListOf<ConversionPreview>()
            val image = IntArray(width * height) { if (it % width < width / 2) WHITE else 0xff000000.toInt() }

            converter.convert(image, width, height, object : ConversionProgress {
                override fun onPreview(preview: ConversionPreview) {
                    previews += preview
                }
            })

            assertEquals(4, previews.size)
            previews.forEach {
                assertEquals(listOf(700, (height + 2) / 3), listOf(it.width, it.height))
                assertEquals(it.width * it.height, it.pixels.size)
                assertEquals(WHITE, it.pixels[0])
                assertTrue(it.pixels.any { pixel -> pixel != WHITE })
            }
        }
    }

    @Test
    fun `an exception from a report stops the conversion for good and reaches the caller`() {
        val rounds = mutableListOf<Pair<ConversionStep, Int>>()

        assertThrows(Stop::class.java) {
            converter.convert(IntArray(width * 500) { WHITE }, width, 500, object : ConversionProgress {
                override fun onRound(step: ConversionStep, round: Int) {
                    rounds += step to round
                    if (step == ConversionStep.SMOOTHING && round == 2) throw Stop()
                }
            })
        }
        // Other threads could go on with their part of the image after the caller has its exception.
        assertTrue(ForkJoinPool.commonPool().awaitQuiescence(10, TimeUnit.SECONDS))

        assertEquals(ConversionStep.SMOOTHING to 2, rounds.last())
    }

    private class Stop : RuntimeException()

    private companion object {
        const val WHITE = -1
    }
}
