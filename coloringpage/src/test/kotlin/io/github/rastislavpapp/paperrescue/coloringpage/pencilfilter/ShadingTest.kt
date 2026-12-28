/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import org.junit.Assert.assertEquals
import org.junit.Test

class ShadingTest {
    private val dark = Layer(SIZE, SIZE) { 2 * FULLY_BLACK }

    @Test
    fun `lines stay exactly as they are, and only the rest gets shading`() {
        val lines = floatArrayOf(0f, 0.15f, 0.4f, 1f)
        val ink = Layer(SIZE, SIZE) { lines[it % lines.size] }

        shadingOf(dark).putUnder(ink)

        for (i in 0 until SIZE * SIZE) {
            val line = lines[i % lines.size]
            assertEquals(if (line == 0f) DARKEST_SHADING else line, ink[i], if (line == 0f) 0.0001f else 0f)
        }
    }

    @Test
    fun `the darker a place, the darker its shading, and noise gets none`() {
        val shades = listOf(1f, 3f, 6f, FULLY_BLACK).map { darkness -> shadingOf(Layer(SIZE, SIZE) { darkness })[MIDDLE] }

        assertEquals(0f, shades.first(), 0f)
        assertEquals(shades.distinct().sorted(), shades)
        assertEquals(DARKEST_SHADING, shades.last(), 0.0001f)
    }

    private companion object {
        const val SIZE = 60
        const val MIDDLE = SIZE / 2 * SIZE + SIZE / 2
    }
}
