/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Shape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What counts as a difference of 1 between partners, of 255. */
private const val AVERAGE_STEP = 25
private const val AROUND_STEP = 80
private const val TINT_STEP = 25

/** What the other differences between partners weigh. */
private const val SHAPE_WEIGHT = 3
private const val DISTANCE_WEIGHT = 1.5

/**
 * A dark area that may be a pupil, a nose or an open mouth. It is filled in with black if it [isSure], if another spot
 * is nearly equal to it ([isTwinOf]), or if it is the partner of such a spot, as the second eye of a face.
 *
 * [average] is how bright it is, [light] on what share of its rim something light begins, and [colorAround] what color
 * that has. If it [isShiny], it is a pupil with a highlight at its rim. Then [size] and [shape] include the highlight,
 * but the highlight itself stays white.
 */
internal class DarkSpot(
    private val pixels: IntArray,
    val size: Int,
    val shape: Shape,
    private val average: Double,
    private val light: Double,
    private val colorAround: Rgb,
    val isSure: Boolean,
    val isShiny: Boolean,
) {
    private val filled = min(shape.filledShare(size), 1.0)
    val radius: Double get() = sqrt(size / PI)

    /** How many pixels to each side a closer look searches for a partner. */
    val searchReach: Int get() = (SpotLimits.PAIR_DISTANCE * sqrt(size.toDouble())).roundToInt()

    /** Whether it can hardly be anything but an eye, because of its highlight or the white around it. */
    val isClearlyEye: Boolean
        get() = isShiny || light > SpotLimits.WHITE_SHARE && colorAround.brightness > SpotLimits.WHITE_ABOVE

    private val isGoodTwin: Boolean
        get() = size >= SpotLimits.TWIN_SMALLEST && average < SpotLimits.TWIN_AVERAGE_BELOW &&
            filled >= SpotLimits.TWIN_FILLED && light >= SpotLimits.LIGHT_SHARE &&
            shape.lengthToWidth < when {
                size >= SpotLimits.LARGE -> SpotLimits.LARGE_TWIN_LENGTH
                shape.isUpright && colorAround.brightness > SpotLimits.WHITE_ABOVE -> SpotLimits.UPRIGHT_LENGTH
                else -> SpotLimits.LONGEST_FOR_ITS_WIDTH
            }

    inline fun forEachPixel(action: (Int) -> Unit) = pixels.forEach(action)

    /** Whether both are the same place in the image, found in different ways. */
    fun isSameAs(other: DarkSpot): Boolean = shape.distanceTo(other.shape) < max(radius, other.radius) || other === this

    /** Whether size and place allow both to be the eyes of one face: side by side, not one above the other. */
    fun mayBePartnerOf(other: DarkSpot): Boolean {
        val distance = shape.distanceTo(other.shape)
        return size < SpotLimits.MOST_SIZE_DIFFERENCE * other.size &&
            other.size < SpotLimits.MOST_SIZE_DIFFERENCE * size &&
            distance > SpotLimits.NEAREST_RADII * (radius + other.radius) && distance < farthest(other) &&
            abs(shape.middleY - other.shape.middleY) < abs(shape.middleX - other.shape.middleX)
    }

    /** Whether both are so good and so similar that they are sure together. */
    fun isTwinOf(other: DarkSpot): Boolean =
        isGoodTwin && other.isGoodTwin && mayBePartnerOf(other) && differenceTo(other) < SpotLimits.MOST_TWIN_DIFFERENCE

    /**
     * How little two spots look like the eyes of one face, from about 0 for a perfect pair. Counts how much they and
     * what is around them differ, how far apart they are, and how little even the worse one looks like a pupil.
     */
    fun differenceTo(other: DarkSpot): Double =
        abs(ln(size.toDouble() / other.size)) +
            abs(average - other.average) / AVERAGE_STEP +
            abs(shape.lengthToWidth - other.shape.lengthToWidth) / 2 +
            abs(colorAround.brightness - other.colorAround.brightness) / AROUND_STEP +
            colorAround.tintDifferenceTo(other.colorAround) / TINT_STEP +
            DISTANCE_WEIGHT * shape.distanceTo(other.shape) / farthest(other) +
            SHAPE_WEIGHT * (1 - min(filled, other.filled)) +
            (1 - min(light, other.light)) -
            (if (isShiny && other.isShiny) 1 else 0)

    private fun farthest(other: DarkSpot): Double =
        SpotLimits.PAIR_DISTANCE * max(SpotLimits.LEAST_WIDTH, sqrt(max(size, other.size).toDouble()))
}
