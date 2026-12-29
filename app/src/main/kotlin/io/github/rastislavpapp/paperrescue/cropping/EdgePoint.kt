/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

/** A point on a side of a shape. */
internal fun interface EdgePoint {
    /**
     * The brightness beside the point, this many pixels [inwards] from the line, or outwards if negative. Null outside
     * the image.
     */
    fun brightness(inwards: Float): Int?
}

/** The brightness of the darkest place at these distances. Null if one of them is outside the image. */
internal fun EdgePoint.darkest(inwards: List<Float>): Int? = inwards.minOf { brightness(it) ?: return null }
