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

/** Removes side twigs of up to [longest] pixels that thinning leaves behind. Expects lines one pixel wide. */
internal fun Mask.withoutTwigs(longest: Int): Mask {
    val lines = copy()
    for (i in indices) {
        if (!lines[i] || lines.neighbors(i).size != 1) continue

        val twig = mutableListOf(i)
        var reachesLine = false
        while (twig.size <= longest) {
            val next = lines.neighbors(twig.last()).filter { it !in twig }
            if (next.isEmpty()) break
            if (next.size > 1) {
                reachesLine = true
                break
            }
            twig += next.single()
        }
        // The last pixel belongs to the line the twig grows from.
        if (reachesLine) for (k in 0 until twig.size - 1) lines[twig[k]] = false
    }
    return lines
}

private fun Mask.neighbors(i: Int): List<Int> =
    intArrayOf(-width, 1, width, -1, -width + 1, width + 1, width - 1, -width - 1)
        .map { i + it }
        .filter { this[it] }
