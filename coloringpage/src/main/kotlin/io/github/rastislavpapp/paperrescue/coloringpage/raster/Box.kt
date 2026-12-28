/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

import kotlin.math.max
import kotlin.math.min

/**
 * A rectangular part of an image, from the column [left] and the row [top] up to, but not including, the column [right]
 * and the row [bottom]. Its pixels have numbers of their own, row by row, starting with 0 in its top left corner.
 */
internal class Box(val left: Int, val top: Int, private val right: Int, private val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun x(i: Int): Int = left + i % width
    fun y(i: Int): Int = top + i / width
    fun indexOf(x: Int, y: Int): Int = (y - top) * width + x - left

    /** The smallest box around an [area] of this one, and [margin] more on each side. */
    fun around(area: Blob, margin: Int): Box {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = 0
        var bottom = 0
        area.forEach {
            left = min(left, x(it))
            top = min(top, y(it))
            right = max(right, x(it))
            bottom = max(bottom, y(it))
        }
        return Box(left - margin, top - margin, right + margin + 1, bottom + margin + 1)
    }
}
