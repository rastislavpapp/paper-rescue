/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarknessTest {
    private val middle = SIZE / 2 * SIZE + SIZE / 2

    @Test
    fun `a line alone stays as dark as it is`() {
        val alone = Layer(SIZE, SIZE) { if (it % SIZE == SIZE / 2) 10f else 0f }

        assertEquals(10f, alone.weakerInCrowds()[middle], 0.01f)
    }

    @Test
    fun `a line among many, such as a thread in a cloth, gets weaker`() {
        val many = Layer(SIZE, SIZE) { if (it % SIZE % 3 == SIZE / 2 % 3) 10f else 0f }

        assertTrue(many.weakerInCrowds()[middle] < 8f)
    }

    private companion object {
        const val SIZE = 600
    }
}
