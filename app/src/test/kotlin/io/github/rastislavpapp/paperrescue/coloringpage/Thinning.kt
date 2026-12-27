/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

/** Reduces every shape to a line one pixel wide (Zhang-Suen thinning). Pixels on the image edge are dropped. */
internal fun Mask.thinned(): Mask {
    val thin = copy()
    for (x in 0 until width) {
        thin[x] = false
        thin[(height - 1) * width + x] = false
    }
    for (y in 0 until height) {
        thin[y * width] = false
        thin[y * width + width - 1] = false
    }

    var left = thin.indices.filter { thin[it] }.toIntArray()
    val peeled = IntArray(left.size)
    do {
        var changed = false
        for (firstPhase in listOf(true, false)) {
            var count = 0
            for (i in left) if (thin.canPeel(i, firstPhase)) peeled[count++] = i
            for (k in 0 until count) thin[peeled[k]] = false
            if (count > 0) {
                changed = true
                left = left.filter { thin[it] }.toIntArray()
            }
        }
    } while (changed)
    return thin
}

/** Whether a pixel is on the rim of a shape, and removing it neither splits nor shortens the shape. */
private fun Mask.canPeel(i: Int, firstPhase: Boolean): Boolean {
    val up = this[i - width]
    val upRight = this[i - width + 1]
    val right = this[i + 1]
    val downRight = this[i + width + 1]
    val down = this[i + width]
    val downLeft = this[i + width - 1]
    val left = this[i - 1]
    val upLeft = this[i - width - 1]

    val near = up.toInt() + upRight.toInt() + right.toInt() + downRight.toInt() +
        down.toInt() + downLeft.toInt() + left.toInt() + upLeft.toInt()
    if (near !in 2..6) return false

    // Going around the pixel, how many separate groups of marked pixels are there?
    val groups = (!up && upRight).toInt() + (!upRight && right).toInt() +
        (!right && downRight).toInt() + (!downRight && down).toInt() +
        (!down && downLeft).toInt() + (!downLeft && left).toInt() +
        (!left && upLeft).toInt() + (!upLeft && up).toInt()
    if (groups != 1) return false

    return if (firstPhase) !(right && down && (up || left)) else !(up && left && (right || down))
}

private fun Boolean.toInt() = if (this) 1 else 0

/** Removes the corner pixels of diagonal steps, which look like forks. Expects thinned lines. */
internal fun Mask.withoutStairs(): Mask {
    val lines = copy()
    repeat(4) {
        var changed = false
        for (i in indices) {
            if (!lines[i] || lines.neighbors(i).size < 3 || !lines.isSpare(i)) continue
            lines[i] = false
            changed = true
        }
        if (!changed) return lines
    }
    return lines
}

/** Whether the pixels around this one stay connected without it (its Yokoi number is 1). */
private fun Mask.isSpare(i: Int): Boolean {
    val around = intArrayOf(1, 1 - width, -width, -1 - width, -1, width - 1, width, width + 1)
    fun isEmpty(k: Int) = !this[i + around[k % 8]]
    return (0..6 step 2).count { isEmpty(it) && !(isEmpty(it + 1) && isEmpty(it + 2)) } == 1
}

internal fun Mask.neighbors(i: Int): List<Int> =
    intArrayOf(-width, 1, width, -1, -width + 1, width + 1, width - 1, -width - 1)
        .map { i + it }
        .filter { this[it] }
