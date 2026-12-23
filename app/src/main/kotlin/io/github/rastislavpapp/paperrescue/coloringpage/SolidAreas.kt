/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI

// These numbers come from measuring every dark area in fourteen images, see docs/research/coloring-page-conversion.md.
private const val DARK_BELOW = 55f
private const val AVERAGE_BELOW = 40f
private const val LIGHT_ABOVE = 100f
private const val LARGEST_SHARE = 0.003

/** Narrower dark parts are lines, or bridges between areas that are better judged one by one. */
private const val HALF_NARROWEST = 4

/** A circle has 1. Long or ragged shapes have more. */
private const val LEAST_COMPACT = 3.2

private const val SHARP_SHARE = 0.6
private const val BESIDE_LIGHT_SHARE = 0.2

/**
 * Finds the few areas that stay solid black: pupils, noses, open mouths. Any other dark area, such as a shadow,
 * dark clothes or the gaps between leaves, keeps only its lines, so that it can be colored.
 *
 * A solid area is
 * - small, and compact rather than long or ragged,
 * - almost black, while most shadows are only dark,
 * - sharp along most of its rim, while shadows fade out,
 * - next to something light, such as the white of an eye. Gaps in a dark background are not.
 */
internal fun findSolidAreas(brightness: Layer, borders: Mask): Mask {
    val blurred = brightness.blurred(1)
    val dark = Mask(brightness.width, brightness.height) { blurred[it] < DARK_BELOW }
    val areas = dark.withoutNarrowParts()
    val rim = areas and areas.inverted().grown(1)
    val sharp = borders.grown(3)
    val besideLight = Mask(brightness.width, brightness.height) { blurred[it] > LIGHT_ABOVE }.grown(8)
    val largest = LARGEST_SHARE * brightness.width * brightness.height

    val solid = areas.keepBlobs { blob ->
        val rimSize = blob.count { rim[it] }
        blob.size < largest &&
            rimSize * rimSize / (4 * PI * blob.size) < LEAST_COMPACT &&
            blob.averageOf(blurred) < AVERAGE_BELOW &&
            blob.count { rim[it] && sharp[it] } >= SHARP_SHARE * rimSize &&
            blob.count { rim[it] && besideLight[it] } >= BESIDE_LIGHT_SHARE * rimSize
    }
    // Gives back the narrow ends, such as the tip of an eyebrow.
    return solid.grown(2 * HALF_NARROWEST) and dark
}

private fun Mask.withoutNarrowParts(): Mask =
    this and inverted().grown(HALF_NARROWEST).inverted().grown(HALF_NARROWEST)

private fun Blob.averageOf(layer: Layer): Double {
    var sum = 0.0
    forEach { sum += layer[it] }
    return sum / size
}
