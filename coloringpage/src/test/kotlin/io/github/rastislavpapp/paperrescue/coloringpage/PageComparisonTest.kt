/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageComparisonTest {

    @Test
    fun `a line that moved a little is no change`() {
        val changes = PageChanges(page { line(100, 100..300) }, page { line(102, 100..300) })

        assertEquals(0, changes.spots.size)
    }

    @Test
    fun `a lost line and a new line are two spots, the bigger first`() {
        val before = page { line(100, 100..140) }
        val after = page { line(700, 600..700) }

        val spots = PageChanges(before, after).spots

        assertEquals(2, spots.size)
        assertEquals(listOf(303, 0), listOf(spots[0].added, spots[0].removed))
        assertEquals(listOf(0, 123), listOf(spots[1].added, spots[1].removed))
        assertTrue(100 in spots[1].top until spots[1].top + SPOT_SIZE)
        assertTrue(120 in spots[1].left until spots[1].left + SPOT_SIZE)
    }

    @Test
    fun `lost ink is counted apart for each part of the page`() {
        val isInTop = { i: Int -> i / 800 < 400 }
        val changes = PageChanges(
            page { line(100, 0..799); line(200, 0..799); line(600, 0..799) },
            page { line(100, 0..799); line(600, 0..799) }
        )

        assertEquals(50.0, changes.within(isInTop)!!.lostPercent, 0.01)
        assertEquals(0.0, changes.within { !isInTop(it) }!!.lostPercent, 0.01)
    }

    @Test
    fun `a part without ink has no percentage`() {
        val changes = PageChanges(page { line(100, 0..799) }, page { })

        assertEquals(null, changes.within { it / 800 > 400 })
    }

    @Test
    fun `a gap adds two loose ends`() {
        val whole = PageNumbers(page { line(100, 0..799) })
        val broken = PageNumbers(page { line(100, 0..300); line(100, 340..799) })

        assertEquals(0, whole.looseEnds)
        assertEquals(2, broken.looseEnds)
        assertEquals(listOf(1, 2), listOf(whole.pieces, broken.pieces))
    }

    private fun page(draw: Mask.() -> Unit) = ComparedPage(Mask(800, 800).apply(draw))

    /** A level line, 3 px wide. */
    private fun Mask.line(y: Int, columns: IntRange) {
        for (yy in y - 1..y + 1) for (x in columns) this[yy * width + x] = true
    }
}
