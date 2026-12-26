/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.abs
import kotlin.math.cos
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
        for (point in stroke.points) assertTrue(curves.distanceTo(point) < 4)
    }

    @Test
    fun `small bumps in a long line are evened out`() {
        val lines = lines { for (x in 5..94) mark(x, 50 + (1.5 * sin(x / 2.0)).roundToInt()) }

        val curves = lines.strokes().single().toCurves()

        val heights = curves.flatMap { curve -> (0..20).map { curve.at(it / 20.0) } }
            .filter { it.x in 15.0..85.0 }.map { it.y }
        assertTrue("${heights.min()} to ${heights.max()}", heights.max() - heights.min() < 1.0)
    }

    @Test
    fun `a small ring keeps its size`() {
        val lines = lines {
            for (y in 0..99) for (x in 0..99) if (hypot(x - 50.0, y - 50.0) in 9.5..10.5) mark(x, y)
        }.thinned()

        val curves = lines.strokes().single().toCurves()

        for (onRing in listOf(Point(60.5, 50.5), Point(50.5, 60.5), Point(40.5, 50.5), Point(50.5, 40.5))) {
            assertTrue(curves.distanceTo(onRing) < 1.0)
        }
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

    @Test
    fun `of two lines side by side, only the longer one stays`() {
        val lines = lines {
            for (x in 5..94) mark(x, 50)
            for (x in 10..80) mark(x, 56)
        }

        val stroke = lines.strokes().withoutDoubles(100, 100).single()

        assertTrue(stroke.points.all { it.y == 50.5 })
    }

    @Test
    fun `lines with room for a pencil between them both stay`() {
        val lines = lines {
            for (x in 5..94) mark(x, 50)
            for (x in 10..80) mark(x, 62)
        }

        assertEquals(2, lines.strokes().withoutDoubles(100, 100).size)
    }

    @Test
    fun `lines that cross both stay whole`() {
        val across = Stroke((5..94).map { Point(it + 0.5, 50.5) }, closed = false)
        val down = Stroke((10..80).map { Point(50.5, it + 0.5) }, closed = false)

        val strokes = listOf(across, down).withoutDoubles(100, 100)

        assertEquals(listOf(90, 71), strokes.map { it.points.size })
    }

    @Test
    fun `where a line leaves the one beside it, its rest starts from that one`() {
        val long = Stroke((5..94).map { Point(it + 0.5, 50.5) }, closed = false)
        val leaving = Stroke((10..50).map { Point(it + 0.5, 56.5) } + (57..90).map { Point(50.5, it + 0.5) }, closed = false)

        val rest = listOf(long, leaving).withoutDoubles(100, 100).last()

        assertEquals(50.5, rest.points.first().y, 0.01)
        assertEquals(90.5, rest.points.last().y, 0.01)
    }

    @Test
    fun `the two sides of one narrow ring both stay`() {
        val ring = lines {
            for (x in 20..80) {
                mark(x, 50)
                mark(x, 56)
            }
            for (y in 51..55) {
                mark(20, y)
                mark(80, y)
            }
        }

        val stroke = ring.strokes().withoutDoubles(100, 100).single()

        assertTrue(stroke.closed)
    }

    @Test
    fun `a pupil close inside an iris stays`() {
        val rings = lines {
            for (y in 0..99) for (x in 0..99) {
                val away = hypot(x - 50.0, y - 50.0)
                if (away in 9.5..10.5 || away in 15.5..16.5) mark(x, y)
            }
        }.thinned()

        assertEquals(2, rings.strokes().withoutDoubles(100, 100).size)
    }

    @Test
    fun `a line cut in two by a gap becomes one`() {
        val stroke = listOf(row(5..40, 50.5), row(55..94, 50.5)).joined(widestGap = 20.0).single()

        assertEquals(listOf(5.5, 94.5), listOf(stroke.points.first().x, stroke.points.last().x).sorted())
    }

    @Test
    fun `lines beside each other or too far apart are not joined`() {
        assertEquals(2, listOf(row(5..40, 50.5), row(45..94, 62.5)).joined(widestGap = 20.0).size)
        assertEquals(2, listOf(row(5..40, 50.5), row(65..94, 50.5)).joined(widestGap = 20.0).size)
    }

    @Test
    fun `lines on both sides of another one are not joined through it`() {
        val strokes = listOf(row(5..40, 50.5), row(55..94, 50.5), column(47.5, 10..90))

        assertEquals(3, strokes.joined(widestGap = 20.0).size)
    }

    @Test
    fun `at a fork, the line that goes straight on becomes one`() {
        val strokes = listOf(row(5..50, 50.5), row(50..94, 50.5), column(50.5, 50..90)).joined(widestGap = 0.0)

        assertEquals(listOf(41, 90), strokes.map { it.points.size }.sorted())
    }

    @Test
    fun `an arc whose ends nearly meet becomes a ring`() {
        val arc = Stroke((10..350).map { Math.toRadians(it.toDouble()) }.map { Point(50 + 30 * cos(it), 50 + 30 * sin(it)) }, false)

        assertTrue(listOf(arc).joined(widestGap = 20.0).single().closed)
    }

    @Test
    fun `a loose end reaches the line just ahead of it, but not one far away`() {
        val wall = column(60.5, 5..95)

        fun endOf(line: Stroke) = listOf(line, wall).reachingLines(widestGap = 14.0).first().points.last().x

        assertEquals(60.5, endOf(row(5..50, 50.5)), 1.5)
        assertEquals(40.5, endOf(row(5..40, 50.5)), 0.01)
    }

    @Test
    fun `an end stays on a line that smoothing moves`() {
        val wavy = Stroke((5..195).map { Point(it + 0.5, 50.5 + 4 * sin(it / 5.0)) }, closed = false)
        val top = wavy.points.maxBy { it.y }
        val side = Stroke((0..50).map { Point(top.x, top.y + it) }, closed = false)

        val curves = listOf(wavy, side).toCurves()

        // The curve is measured at points up to 2 pixels apart.
        val away = curves[0].distanceTo(curves[1].first().start)
        assertTrue("$away away", away < 1.0)
    }

    private fun row(xs: IntRange, y: Double) = Stroke(xs.map { Point(it + 0.5, y) }, closed = false)

    private fun column(x: Double, ys: IntRange) = Stroke(ys.map { Point(x, it + 0.5) }, closed = false)

    private fun List<Curve>.distanceTo(point: Point): Double =
        minOf { curve -> (0..100).minOf { curve.at(it / 100.0).distanceTo(point) } }

    private fun Mask.strokes() = strokes(longestTwig = 14, shortestLine = 50)

    private fun lines(draw: Mask.() -> Unit) = Mask(100, 100).apply(draw)

    private fun Mask.mark(x: Int, y: Int) {
        this[y * width + x] = true
    }
}
