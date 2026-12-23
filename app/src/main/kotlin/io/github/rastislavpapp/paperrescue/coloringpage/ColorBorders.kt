/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/** How sharply a color has to change to make a border. Lower finds more detail. */
internal const val BORDER_STRENGTH = 30f

/** A long border may be weaker, such as a chin against a chest of nearly the same color. */
private const val LONG_BORDER_STRENGTH = 20f
private const val LONG_BORDER = 80

/** Where a border is weaker than this, it is cut. */
private const val WEAKEST_STRETCH = 10f

/**
 * @property borders thin lines where the color clearly changes
 * @property faint every place where it changes at all, including [borders]
 * @property strength how sharply the color changes at each pixel
 * @property channels the red, green and blue the borders were found in, slightly blurred
 */
internal class ColorBorders(val borders: Mask, val faint: Mask, val strength: Layer, val channels: List<Layer>)

/**
 * Finds where the color changes sharply, even if the brightness does not, such as red on green.
 * This is Canny edge detection, using whichever of red, green and blue changes the most at each pixel.
 */
internal fun findColorBorders(pixels: IntArray, width: Int, height: Int): ColorBorders {
    val channels = listOf(16, 8, 0).map { shift ->
        Layer(width, height) { (pixels[it] shr shift and 0xFF).toFloat() }.blurred(1).blurred(1)
    }

    val strength = FloatArray(width * height)
    // One step along the direction of the change, as a distance between pixel indices.
    val across = IntArray(width * height)
    val steps = intArrayOf(1, width + 1, width, width - 1)
    for (y in 2 until height - 2) for (x in 2 until width - 2) {
        val i = y * width + x
        var strongest = -1.0
        var slopeX = 0.0
        var slopeY = 0.0
        for (channel in channels) {
            val dx = channel.slopeX(i).toDouble()
            val dy = channel.slopeY(i).toDouble()
            val squared = dx * dx + dy * dy
            if (squared > strongest) {
                strongest = squared
                slopeX = dx
                slopeY = dy
            }
        }
        strength[i] = sqrt(strongest).toFloat()
        across[i] = steps[(Math.round(atan2(slopeY, slopeX) / (PI / 4)).toInt() + 4) % 4]
    }

    // A border runs along the ridge, where the change is stronger than on either side.
    val faint = Mask(width, height)
    val clear = Mask(width, height)
    for (y in 2 until height - 2) for (x in 2 until width - 2) {
        val i = y * width + x
        val here = strength[i]
        if (here < BORDER_STRENGTH / 4 || here <= strength[i - across[i]] || here < strength[i + across[i]]) continue
        faint[i] = true
        clear[i] = here >= WEAKEST_STRETCH
    }
    // A weaker stretch counts only as part of a border that is strong somewhere.
    val borders = clear.keepBlobs { blob ->
        val needed = if (blob.size >= LONG_BORDER) LONG_BORDER_STRENGTH else BORDER_STRENGTH
        blob.any { strength[it] >= needed }
    }
    return ColorBorders(borders, faint, Layer(width, height, strength), channels)
}
