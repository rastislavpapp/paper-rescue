/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Enlarged
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import kotlin.math.max

/** The most ink that shading gets, from 0 for white to 1 for black. More gives more depth, but dulls light pencils. */
internal const val DARKEST_SHADING = 0.096f

/** A pixel at most this much darker than its surroundings, of 255, gets no shading. It is more likely noise. */
private const val NOISE = 1f

/** Shading is kept in a third of the width and height of the page. It is smooth, so that only saves memory. */
private const val SHADING_SCALE = 1 / 3.0

/** How much the shading is blurred, in pixels of the page. That turns the single strokes of a texture into a tone. */
private const val SHADING_BLUR = 2.0

/**
 * Pale gray that lies under the lines of a page and gives it depth, as in a pencil drawing. For each pixel it says how
 * much ink that is, from 0 for none to [DARKEST_SHADING].
 */
internal class Shading(private val strength: Enlarged) {

    operator fun get(i: Int): Float = DARKEST_SHADING * strength[i]

    /** Adds the shading to a page with finished lines, its [ink]. What is darker than the shading stays as it is. */
    fun putUnder(ink: Layer) = ink.change { max(ink[it], this[it]) }
}

/**
 * Shades each pixel that is darker than its surroundings, as [darkness] says: the more, the darker the shading, up to
 * its darkest at [FULLY_BLACK].
 *
 * In a texture, such as fur or grass, these pixels are so close together that they become an even tone. A line by itself
 * only gets a pale fringe. Plain areas stay white, even dark ones, as nothing in them is darker than its surroundings.
 */
internal fun shadingOf(darkness: Layer): Shading {
    val small = darkness.highestWithin(1).scaled(SHADING_SCALE)
    small.change { ((small[it] - NOISE) / (FULLY_BLACK - NOISE)).coerceIn(0f, 1f) }
    small.blur(SHADING_BLUR * SHADING_SCALE)
    return Shading(Enlarged(small, darkness.width, darkness.height))
}
