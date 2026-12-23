/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineCleanupTest {

    @Test
    fun `a line without its twigs is one stroke`() {
        val lines = lines {
            for (x in 10..90) mark(x, 50)
            for (y in 42..49) mark(30, y)
            for (y in 51..58) mark(60, y)
        }

        val stroke = lines.strokes().single()

        // A fork may sit one pixel off the line.
        assertTrue(stroke.points.all { abs(it.y - 50.5) <= 1 })
        assertEquals(80.0, abs(stroke.points.last().x - stroke.points.first().x), 0.01)
    }

    @Test
    fun `a long side line is no twig`() {
        val lines = lines {
            for (x in 10..90) mark(x, 50)
            for (y in 20..49) mark(30, y)
        }

        assertEquals(3, lines.strokes().size)
    }

    @Test
    fun `where a line forks at its end, only the shorter side goes`() {
        val lines = lines {
            for (x in 10..60) mark(x, 50)
            for (k in 1..12) mark(60 + k, 50 - k)
            for (k in 1..6) mark(60 + k, 50 + k)
        }

        val stroke = lines.strokes().single()

        assertTrue(stroke.points.any { hypot(it.x - 72.5, it.y - 38.5) < 0.01 })
    }

    @Test
    fun `lines that are short together go`() {
        val lines = lines {
            for (x in 10..60) mark(x, 20)
            for (y in 21..45) mark(35, y)
            for (x in 10..40) mark(x, 80)
        }

        val strokes = lines.strokes()

        assertEquals(3, strokes.size)
        assertTrue(strokes.none { stroke -> stroke.points.any { it.y > 70 } })
    }

    @Test
    fun `a short line stays if its color change is strong, but not if it is tiny`() {
        val lines = lines {
            for (x in 10..40) mark(x, 20)
            for (x in 10..40) mark(x, 50)
            for (x in 60..70) mark(x, 20)
        }
        val strongAbove = Layer(100, 100) { if (it / 100 < 35) 60f else 30f }

        val strokes = lines.strokes(
            longestTwig = 14, shortestLine = 50, shortestStrongLine = 20, strongFrom = 45f, strength = strongAbove
        )

        val stroke = strokes.single()
        assertTrue(stroke.points.all { it.y < 35 && it.x < 50 })
    }

    @Test
    fun `weak lines go where they are crowded, but one alone, a strong one or a long one stays`() {
        val lines = Mask(400, 400).apply {
            // A crowd, with a strong line in it, and a long line beside it.
            for (row in 0..7) for (x in 40..110) mark(x, 40 + 5 * row)
            for (x in 40..300) mark(x, 80)
            // Far from the crowd.
            for (x in 250..320) mark(x, 300)
        }
        val strongRow = 60.5

        val strokes = lines.strokes(longestTwig = 14, shortestLine = 50, isWeak = { it.first().y != strongRow })

        assertEquals(listOf(strongRow, 80.5, 300.5), strokes.map { it.points.first().y }.sorted())
    }

    @Test
    fun `a ring stays closed when its twig goes`() {
        val lines = lines {
            for (k in 30..70) {
                mark(k, 30)
                mark(k, 70)
                mark(30, k)
                mark(70, k)
            }
            for (x in 71..78) mark(x, 50)
        }

        val stroke = lines.strokes().single()
        val curves = stroke.toCurves()

        assertTrue(stroke.closed)
        assertEquals(0.0, curves.first().start.distanceTo(curves.last().end), 0.01)
    }

    @Test
    fun `pixel steps become a few connected curves close to the pixels`() {
        val lines = lines { for (x in 5..94) mark(x, (50 + 12 * sin(x / 15.0)).roundToInt()) }

        val stroke = lines.strokes().single()
        val curves = stroke.toCurves()

        assertTrue("${curves.size} curves", curves.size <= 6)
        for ((a, b) in curves.zipWithNext()) assertEquals(0.0, a.end.distanceTo(b.start), 0.01)
        for (point in stroke.points) assertTrue(curves.distanceTo(point) < 2.5)
    }

    @Test
    fun `a sharp corner stays sharp`() {
        val lines = lines {
            for (x in 20..70) mark(x, 20)
            for (y in 21..70) mark(20, y)
        }

        val curves = lines.strokes().single().toCurves()

        assertTrue(curves.distanceTo(Point(20.5, 20.5)) < 1.0)
    }

    private fun List<Curve>.distanceTo(point: Point): Double =
        minOf { curve -> (0..100).minOf { curve.at(it / 100.0).distanceTo(point) } }

    private fun Mask.strokes() = strokes(longestTwig = 14, shortestLine = 50)

    private fun lines(draw: Mask.() -> Unit) = Mask(100, 100).apply(draw)

    private fun Mask.mark(x: Int, y: Int) {
        this[y * width + x] = true
    }
}
