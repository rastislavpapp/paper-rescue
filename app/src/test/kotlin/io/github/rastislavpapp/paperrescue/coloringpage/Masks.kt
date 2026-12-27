/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.max
import kotlin.math.min

internal fun Mask.inverted() = Mask(width, height) { !this[it] }

internal infix fun Mask.and(other: Mask) = Mask(width, height) { this[it] && other[it] }

/** Marks everything up to about [radius] pixels away too. */
internal fun Mask.grown(radius: Int): Mask {
    val grown = copy()
    for (y in 0 until height) for (x in 0 until width) {
        if (!this[y * width + x] || isSurrounded(x, y)) continue
        for (yy in max(0, y - radius)..min(height - 1, y + radius)) {
            for (xx in max(0, x - radius)..min(width - 1, x + radius)) {
                val dx = xx - x
                val dy = yy - y
                if (dx * dx + dy * dy <= radius * radius + radius) grown[yy * width + xx] = true
            }
        }
    }
    return grown
}

private fun Mask.isSurrounded(x: Int, y: Int): Boolean {
    val i = y * width + x
    return x > 0 && y > 0 && x < width - 1 && y < height - 1 &&
        this[i - 1] && this[i + 1] && this[i - width] && this[i + width]
}
