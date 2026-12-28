/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.ColorImage
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import kotlin.math.max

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
internal fun solidAreas(colors: ColorImage): Mask {
    val image = ShadedImage(colors)
    val width = image.width
    val height = image.height
    val largest = SpotLimits.LARGEST_SHARE * width * height
    val spots = image.darkSpots(image.whole, SpotLimits.DARK_BELOW, SpotLimits.HALF_NARROWEST, largest)
    val sure = spots.filter { spot -> spot.isSure || spots.any(spot::isTwinOf) }
    val others = (spots + sure.filter { it.size >= SpotLimits.WORTH_A_LOOK }.flatMap { image.closerLook(it, largest) })
        .filter { spot -> sure.none(spot::isSameAs) }

    val solid = Mask(width, height)
    val shades = Mask(width, height)
    for (spot in sure + partnersOf(sure, others)) {
        spot.forEachPixel {
            solid[it] = true
            // A closer look can find a spot that is paler than the limit below.
            shades[it] = image.brightness[it] < SpotLimits.PALER_BELOW
        }
    }
    // Gives back the narrow ends, such as the corner of a mouth.
    val dark = Mask(width, height) { image.brightness[it] < SpotLimits.DARK_BELOW }
    return (solid.grown(2 * SpotLimits.HALF_NARROWEST) and dark) or shades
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
        if (difference >= (if (isBesideEye) SpotLimits.MOST_DIFFERENCE_TO_EYE else SpotLimits.MOST_DIFFERENCE)) continue
        if (paired.any { it.isSameAs(one) || it.isSameAs(other) }) continue
        paired += one
        paired += other
        // The sure spots come first in the list, so only the second one of a pair can be the one that needs a partner.
        if (pair.first < sure.size && pair.second >= sure.size) partners += other
    }
    return partners
}

/**
 * Finds spots around a sure one that a look at the whole image can miss, by trying three things:
 * - a darker limit for what counts as dark, which separates a pupil from a dark iris,
 * - a paler limit, which finds the pupil of a paler eye,
 * - cutting broader connections, which separates a pupil from a lid or a nose that it touches.
 *
 * The same spot can be in the result several times, a little different each time.
 */
private fun ShadedImage.closerLook(sure: DarkSpot, largest: Double): List<DarkSpot> {
    val largestHere = max(largest, SpotLimits.LARGER_PARTNER * sure.size)
    val largestShiny = if (sure.isShiny) max(largest, SpotLimits.LARGER_SHINY_PARTNER * sure.size) else largestHere
    val limits =
        listOfNotNull(SpotLimits.PALER_BELOW.takeIf { sure.isShiny }, SpotLimits.DARK_BELOW, SpotLimits.DARKER_BELOW)
    val halves = listOf(SpotLimits.HALF_NARROWEST, (sure.radius / 3).toInt(), (sure.radius / 2).toInt())
        .filter { it >= SpotLimits.HALF_NARROWEST }.distinct()
    val box = boxAround(sure)
    val holes = (SpotLimits.HOLE_SHARE * sure.size).toInt()
    return limits.flatMap { limit ->
        halves.flatMap { half -> darkSpots(box, limit, half, largestShiny, holes) }
    }.filter { it.size <= largestHere || it.isShiny }
}
