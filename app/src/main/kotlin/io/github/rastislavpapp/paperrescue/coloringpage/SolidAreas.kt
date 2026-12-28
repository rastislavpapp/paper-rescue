/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.max

/** In pixels, how large a spot can be, as a share of the image. */
private const val LARGEST_SHARE = 0.0035

/** A smaller spot is black from its lines alone, so it is not worth a closer look. */
private const val WORTH_A_LOOK = 150

/** Darker and paler limits for a closer look, of 255. The paler one is for the partner of a shiny eye. */
private const val DARKER_BELOW = 45f
private const val PALER_BELOW = 75f

/** How much larger than a sure spot its partner may be, when that is more than the image allows elsewhere. */
private const val LARGER_PARTNER = 1.5
private const val LARGER_SHINY_PARTNER = 4.0

/** In a closer look, a hole up to this share of the sure spot is a highlight. */
private const val HOLE_SHARE = 0.2

/** How different partners may be, by [DarkSpot.differenceTo]: next to what is clearly an eye, more. */
private const val MOST_DIFFERENCE = 3.6
private const val MOST_DIFFERENCE_TO_EYE = 4.4

/**
 * Finds the few areas that become solid black: pupils, noses, open mouths. Any other dark area, such as a shadow,
 * dark clothes or hair, keeps only its lines, so that it can be colored. Both eyes of a face should come out the same,
 * so a pupil becomes solid together with its partner.
 *
 * The first step is to find dark spots, and to be sure of some of them. A sure spot is
 * - small, and close to an ellipse, rather than long or ragged,
 * - almost black, while most shadows are only dark,
 * - next to something light nearly all around, such as the white of an eye, with a sharp border.
 *
 * A spot that narrowly fails one of these tests may still be an eye. If there is a second one beside it that looks
 * almost the same, both count as sure: two shadows rarely look that alike, but the two eyes of a face do.
 *
 * The second step is to look for the partner of each sure spot, which may be harder to recognize, for example because
 * it has run together with a dark lid. Both become solid. A sure spot without a partner does too: it may be a nose, or
 * an eye seen from the side.
 */
internal fun solidAreas(pixels: IntArray, width: Int, height: Int): Mask {
    val image = ShadedImage(pixels, width, height)
    val largest = LARGEST_SHARE * width * height
    val spots = image.darkSpots(image.whole, DARK_BELOW, HALF_NARROWEST, largest)
    val sure = spots.filter { spot -> spot.isSure || spots.any(spot::isTwinOf) }
    val others = (spots + sure.filter { it.size >= WORTH_A_LOOK }.flatMap { image.closerLook(it, largest) })
        .filter { spot -> sure.none(spot::isSameAs) }

    val solid = Mask(width, height)
    val shades = Mask(width, height)
    for (spot in sure + partnersOf(sure, others)) {
        spot.forEachPixel {
            solid[it] = true
            // A closer look can find a spot that is paler than the limit below.
            shades[it] = image.brightness[it] < PALER_BELOW
        }
    }
    // Gives back the narrow ends, such as the corner of a mouth.
    val dark = Mask(width, height) { image.brightness[it] < DARK_BELOW }
    return (solid.grown(2 * HALF_NARROWEST) and dark) or shades
}

/**
 * Pairs off all spots, the most similar first, and returns those of the [others] that ended up with a [sure] one.
 *
 * Each spot is in one pair at most. Otherwise a pupil would also pull in a nostril, or the eye of someone else.
 */
private fun partnersOf(sure: List<DarkSpot>, others: List<DarkSpot>): List<DarkSpot> {
    val all = sure + others
    val pairs = all.indices.flatMap { i ->
        (i + 1 until all.size).filter { all[i].mayBePartnerOf(all[it]) }
            .map { k -> Pair(i, k) to all[i].differenceTo(all[k]) }
    }
    val paired = mutableListOf<DarkSpot>()
    val partners = mutableListOf<DarkSpot>()
    for ([pair, difference] in pairs.sortedBy { it.second }) {
        val [one, other] = all[pair.first] to all[pair.second]
        val isBesideEye = pair.first < sure.size && one.isClearlyEye || pair.second < sure.size && other.isClearlyEye
        if (difference >= (if (isBesideEye) MOST_DIFFERENCE_TO_EYE else MOST_DIFFERENCE)) continue
        if (paired.any { it.isSameAs(one) || it.isSameAs(other) }) continue
        paired += one
        paired += other
        // The sure spots come first in the list, so only the second one of a pair can be the one that needs a partner.
        if (pair.first < sure.size && pair.second >= sure.size) partners += other
    }
    return partners
}

/**
 * Finds spots around a sure one that a look at the whole image can miss. A darker limit separates a pupil from a dark
 * iris, a paler one finds the pupil of a paler eye, and removing broader parts cuts it off from a lid or a nose. The
 * same spot can be in the result several times, a little different each time.
 */
private fun ShadedImage.closerLook(sure: DarkSpot, largest: Double): List<DarkSpot> {
    val largestHere = max(largest, LARGER_PARTNER * sure.size)
    val largestShiny = if (sure.isShiny) max(largest, LARGER_SHINY_PARTNER * sure.size) else largestHere
    val limits = if (sure.isShiny) listOf(PALER_BELOW, DARK_BELOW, DARKER_BELOW) else listOf(DARK_BELOW, DARKER_BELOW)
    val halves = listOf(HALF_NARROWEST, (sure.radius / 3).toInt(), (sure.radius / 2).toInt())
        .filter { it >= HALF_NARROWEST }.distinct()
    val box = boxAround(sure)
    return limits.flatMap { limit ->
        halves.flatMap { half -> darkSpots(box, limit, half, largestShiny, (HOLE_SHARE * sure.size).toInt()) }
    }.filter { it.size <= largestHere || it.isShiny }
}
