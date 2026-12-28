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

    private companion object {
        const val WHITE = -1
    }
}
