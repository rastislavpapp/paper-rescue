/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.max
import kotlin.math.min

/** A pixel this much darker than its surroundings, of 255, gets ink. Less brings fainter lines, and more noise. */
private const val DARK_ENOUGH = 3f

/** It also has to be this share as dark as the darkest pixel beside it. That keeps strong lines thin. */
private const val SHARE_OF_DARKEST = 0.4f
private const val BESIDE = 3

/** How far above the limit the ink is fully black, as a share of the limit. Makes smooth edges. */
private const val FADE = 0.5f

/** A line this dark is fully black. Fainter ones are gray, down to [LIGHTEST] at the limit, so that they stand back. */
private const val BLACK = 8f
private const val LIGHTEST = 0.4f

/** A line gets one shade from side to side: that of its darkest pixels this near, evened out as far. */
private const val SHADE_REACH = 3

/** A piece needs this much ink, in pixels, where dark ones count up to [MOST_WEIGHT] times. Less is a speck. */
private const val LEAST_INK = 112f
private const val MOST_WEIGHT = 3f

/** A piece also has to be this dark somewhere, or have this much ink: a faint line stays only if it is long. */
private const val STRONG = 6f
private const val LONG = 562f

/** In a calm place a piece needs only this share of all that, as it is more likely an eyebrow than a speck. */
private const val CALM_NEEDS = 0.1f
private const val CALM_NEEDS_STRENGTH = 0.5f

/**
 * In a busy one a faint piece needs up to this many times as much, as it is more likely a leaf or a blade of grass.
 * One this dark needs no more than elsewhere: a small face in a crowd is made of short lines too.
 */
private const val BUSY_NEEDS = 4f
private const val CLEARLY_STRONG = 10f

/**
 * Decides what is drawn: how much ink each pixel of an image gets, from 0 for white to 1 for black.
 *
 * Pixels clearly darker than their surroundings get some ([darknessOf]), but specks and short faint lines are left out.
 * Two things are drawn in another way. An outline that somebody drew with a broad pen would get a line on each side,
 * so it gets one along its middle ([drawnOutlines]). Pupils and noses are filled in ([solidAreas]).
 */
internal fun inkOf(pixels: IntArray, width: Int, height: Int): Layer {
    val outlines = drawnOutlines(pixels, width, height)
    val solid = solidAreas(pixels, width, height)
    val ink = linesBeside(outlines, solid.grown(4), pixels, width, height)
    val middles = outlines.middles(ink)
    Layer(width, height) { if (solid[it]) 1f else 0f }.forEachBlurredRow(1.2) { y, soft ->
        for (x in 0 until width) {
            val i = y * width + x
            ink[i] = max(max(ink[i], middles[i]), soft[x])
        }
    }
    return ink
}

/** The lines that the filter finds, except along the [outlines], unless a solid area is there. */
private fun linesBeside(outlines: DrawnOutlines, inOrBesideSolid: Mask, pixels: IntArray, width: Int, height: Int): Layer {
    val measured = darknessOf(pixels, width, height)
    val besideOutline = outlines.near(width, height)
    measured.dark.change { if (besideOutline[it] && !inOrBesideSolid[it]) 0f else measured.dark[it] }
    return linesFrom(measured).withoutPiecesWithin(outlines.around(width, height) and inOrBesideSolid.inverted())
}

private fun Layer.withoutPiecesWithin(area: Mask): Layer {
    val kept = Mask(width, height) { this[it] > 0 }.keepBlobs { piece -> piece.count { !area[it] } > 0 }
    change { if (kept[it]) this[it] else 0f }
    return this
}

/** Inks what is dark enough. Specks and short faint lines get nothing. */
private fun linesFrom(measured: Darkness): Layer {
    val darkness = measured.dark
    val ink = darkEnough(darkness)
    val lines = Mask(ink.width, ink.height) { ink[it] > 0 }.keepBlobs { isLine(it, ink, measured) }
    darkness.highestWithin(SHADE_REACH).forEachBlurredRow(SHADE_REACH.toDouble()) { y, shades ->
        for (x in 0 until ink.width) {
            val i = y * ink.width + x
            ink[i] = if (lines[i]) ink[i] * shade(shades[x]) else 0f
        }
    }
    return ink
}

private fun darkEnough(darkness: Layer): Layer {
    val darkest = darkness.highestWithin(BESIDE)
    return Layer(darkness.width, darkness.height) {
        val limit = max(DARK_ENOUGH, SHARE_OF_DARKEST * darkest[it])
        ((darkness[it] / limit - 1) / FADE).coerceIn(0f, 1f)
    }
}

private fun shade(darkness: Float): Float =
    LIGHTEST + (1 - LIGHTEST) * ((darkness - DARK_ENOUGH) / (BLACK - DARK_ENOUGH)).coerceIn(0f, 1f)

private fun isLine(piece: Blob, ink: Layer, darkness: Darkness): Boolean {
    var amount = 0f
    var strongest = 0f
    var calm = 0f
    piece.forEach {
        amount += ink[it] * min(MOST_WEIGHT, darkness.dark[it] / DARK_ENOUGH)
        strongest = max(strongest, darkness.dark[it])
        calm += darkness.calm[it]
    }
    val weakness = ((CLEARLY_STRONG - strongest) / (CLEARLY_STRONG - DARK_ENOUGH)).coerceIn(0f, 1f)
    val busyNeeds = 1 + (BUSY_NEEDS - 1) * weakness
    val needs = busyNeeds + (CALM_NEEDS - busyNeeds) * calm / piece.size
    return amount >= LONG * needs ||
        (amount >= LEAST_INK * needs && strongest >= STRONG * needs.coerceIn(CALM_NEEDS_STRENGTH, 1f))
}
