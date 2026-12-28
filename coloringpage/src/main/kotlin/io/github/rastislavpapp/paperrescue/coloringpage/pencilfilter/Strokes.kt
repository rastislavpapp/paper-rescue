/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lines without a width of their own: only the pixels along their [middles] are known. Drawing them gives them all the
 * same width, as if one pen had drawn them. The [middles] can be smaller than the page: [scale] is their share of its
 * size.
 */
internal class Strokes(private val middles: Mask, private val scale: Float) {
    private val steps = IntArray(middles.width * middles.height)
    private val reached = mutableListOf<Int>()

    /**
     * Draws the lines onto the [page], [penWidth] pixels wide.
     *
     * It draws a disc around each pixel of the middles, and together the discs are a line. The middles are a little
     * jagged, and a broad line would show that on both sides. So the center of a disc is the average place of the pixels
     * nearby on the line, and the broader the line, the more of them count.
     */
    fun drawOn(page: Layer, penWidth: Float) {
        val radius = penWidth / 2
        val smoothing = max(2, (radius * scale).roundToInt())
        for (i in middles.indices) {
            if (!middles[i]) continue
            val nearby = nearby(i, smoothing)
            val x = (nearby.sumOf { it % middles.width }.toFloat() / nearby.size + 0.5f) / scale - 0.5f
            val y = (nearby.sumOf { it / middles.width }.toFloat() / nearby.size + 0.5f) / scale - 0.5f
            page.drawDisc(x, y, radius)
        }
    }

    private fun Layer.drawDisc(x: Float, y: Float, radius: Float) {
        val reach = radius + 1
        for (yy in max(0, (y - reach).toInt())..min(height - 1, (y + reach).toInt())) {
            for (xx in max(0, (x - reach).toInt())..min(width - 1, (x + reach).toInt())) {
                val i = yy * width + xx
                this[i] = max(this[i], (radius + 0.5f - hypot(xx - x, yy - y)).coerceIn(0f, 1f))
            }
        }
    }

    /** The pixels at most [reach] steps along the line from pixel [i], and that one. Only valid until the next call. */
    private fun nearby(i: Int, reach: Int): List<Int> {
        for (old in reached) steps[old] = 0
        reached.clear()
        reached += i
        steps[i] = 1
        var done = 0
        while (done < reached.size) {
            val at = reached[done++]
            if (steps[at] > reach) break
            middles.forEachNeighbor(at) { near ->
                if (middles[near] && steps[near] == 0) {
                    steps[near] = steps[at] + 1
                    reached += near
                }
            }
        }
        return reached
    }
}
