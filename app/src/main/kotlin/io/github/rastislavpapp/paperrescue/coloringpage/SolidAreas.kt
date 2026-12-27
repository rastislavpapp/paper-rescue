/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// These numbers come from measuring the 600 larger dark areas in twenty images, of 255 where they are brightness.
private const val DARK_BELOW = 60f
private const val AVERAGE_BELOW = 34.0

/** Narrower dark parts are lines, or bridges between areas that are better judged one by one. */
private const val HALF_NARROWEST = 3

/** In pixels, without the narrow parts. The largest is a share of the image. */
private const val SMALLEST = 20
private const val LARGEST_SHARE = 0.0035

/** A bright spot inside an area, up to this share of the largest one, is a highlight in an eye. It stays white. */
private const val HIGHLIGHT_SHARE = 0.12

/** An ellipse fills the ellipse that is spread out like it completely. A ragged or bent shape fills less. */
private const val LEAST_FILLED = 0.88

/** A larger area can be measured better, so it has to be closer to an ellipse. That tells an eye from an ear or a gap. */
private const val LARGE = 700
private const val LARGE_LEAST_FILLED = 0.95
private const val LONGEST_FOR_ITS_WIDTH = 2.2

/** From this share of the rim it has to get this bright within [OUTSIDE] pixels, and [NOT_DARK] within [BORDER]. */
private const val LIGHT_ABOVE = 90f
private const val NOT_DARK = 60f
private const val BORDER = 5
private const val OUTSIDE = 10
private const val DIRECTIONS = 48
private const val LIGHT_SHARE = 0.7

/** A shape drawn in pure black is hardly ever a shadow, so only this share of its rim has to be beside light. */
private const val BLACK_BELOW = 10.0
private const val BLACK_FILLED = 0.95

/** Eyes come in pairs. Beside a sure area, one of similar size needs less to count too. */
private const val EASIER_AVERAGE_BELOW = 50.0
private const val EASIER_FILLED = 0.8
private const val EASIER_LARGE_FILLED = 0.88
private const val EASIER_LENGTH = 2.6
private const val EASIER_LIGHT_SHARE = 0.4
private const val MOST_SIZE_DIFFERENCE = 2.5
private const val PAIR_DISTANCE = 8

/**
 * Finds the few areas that become solid black: pupils, noses, open mouths. Any other dark area, such as a shadow,
 * dark clothes or hair, keeps only its lines, so that it can be colored.
 *
 * A solid area is
 * - small, and close to an ellipse, rather than long or ragged,
 * - almost black, while most shadows are only dark,
 * - next to something light nearly all around, such as the white of an eye, with a sharp border.
 */
internal fun solidAreas(pixels: IntArray, width: Int, height: Int): Mask {
    val brightness = Layer(width, height) { brightnessOf(pixels[it]) }.blurred(1.5)
    val dark = Mask(width, height) { brightness[it] < DARK_BELOW }
    val largest = LARGEST_SHARE * width * height
    val areas = dark.withoutNarrowParts().withHolesFilled((HIGHLIGHT_SHARE * largest).toInt())

    val found = mutableListOf<Candidate?>()
    areas.forEachBlob { blob -> found.add(candidateIn(blob, areas, dark, brightness, largest)) }
    val sure = found.filterNotNull().filter { it.isSure }
    var next = 0
    val solid = areas.keepBlobs { found[next++].let { area -> area != null && (area.isSure || sure.any(area::isPairWith)) } }
    // Gives back the narrow ends, such as the corner of a mouth.
    return solid.grown(2 * HALF_NARROWEST) and dark
}

/** An area that may be solid if it [isSure], or if it makes a pair with one that is. */
private class Candidate(val spread: Spread, val size: Int, val isSure: Boolean) {
    fun isPairWith(other: Candidate): Boolean =
        size < MOST_SIZE_DIFFERENCE * other.size && other.size < MOST_SIZE_DIFFERENCE * size &&
            spread.distanceTo(other.spread) < PAIR_DISTANCE * sqrt(other.size.toDouble())
}

private fun candidateIn(area: Blob, areas: Mask, dark: Mask, brightness: Layer, largest: Double): Candidate? {
    if (area.size < SMALLEST || area.size > largest) return null
    val average = area.averageOf(brightness, dark)
    if (average >= EASIER_AVERAGE_BELOW) return null
    val spread = Spread(area, brightness.width)
    val filled = spread.filledShare(area.size)
    val isLarge = area.size >= LARGE
    if (filled < (if (isLarge) EASIER_LARGE_FILLED else EASIER_FILLED) || spread.length > EASIER_LENGTH) return null
    val light = spread.lightShare(areas, brightness)
    if (light < EASIER_LIGHT_SHARE) return null
    val isDarkInLight = average < AVERAGE_BELOW && filled >= (if (isLarge) LARGE_LEAST_FILLED else LEAST_FILLED) && light >= LIGHT_SHARE
    val isPureBlack = average < BLACK_BELOW && filled >= BLACK_FILLED
    return Candidate(spread, area.size, isSure = spread.length <= LONGEST_FOR_ITS_WIDTH && (isDarkInLight || isPureBlack))
}

private fun brightnessOf(color: Int): Float =
    0.299f * (color shr 16 and 0xff) + 0.587f * (color shr 8 and 0xff) + 0.114f * (color and 0xff)

private fun Mask.withoutNarrowParts(): Mask =
    this and inverted().grown(HALF_NARROWEST).inverted().grown(HALF_NARROWEST)

private fun Blob.averageOf(layer: Layer, where: Mask): Double {
    var sum = 0.0
    forEach { if (where[it]) sum += layer[it] }
    return sum / count { where[it] }
}

/** Where the middle of an area is, and how far its pixels are spread around it. */
private class Spread(area: Blob, private val width: Int) {
    private val middleX: Double
    private val middleY: Double
    private val longest: Double
    private val shortest: Double

    init {
        var x = 0.0
        var y = 0.0
        area.forEach {
            x += it % width
            y += it / width
        }
        middleX = x / area.size
        middleY = y / area.size

        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        area.forEach {
            val dx = it % width - middleX
            val dy = it / width - middleY
            xx += dx * dx
            yy += dy * dy
            xy += dx * dy
        }
        val average = (xx + yy) / 2 / area.size
        val difference = hypot((xx - yy) / 2, xy) / area.size
        // Half the length and width of the ellipse whose pixels are spread like that.
        longest = 2 * sqrt(average + difference)
        shortest = 2 * sqrt(max(average - difference, 0.1))
    }

    fun distanceTo(other: Spread): Double = hypot(middleX - other.middleX, middleY - other.middleY)

    fun filledShare(size: Int): Double = size / (PI * longest * shortest)

    /** How many times as long as wide. */
    val length: Double get() = longest / shortest

    /** In how many of all directions it is light right behind the area. Highlights inside it do not count. */
    fun lightShare(areas: Mask, brightness: Layer): Double = (0 until DIRECTIONS).count { k ->
        val angle = 2 * PI * k / DIRECTIONS
        fun x(distance: Int) = (middleX + distance * cos(angle)).roundToInt()
        fun y(distance: Int) = (middleY + distance * sin(angle)).roundToInt()
        val rim = (0..(1.3 * longest).toInt()).lastOrNull { areas.at(x(it), y(it)) } ?: 0
        brightness.at(x(rim + BORDER), y(rim + BORDER)) > NOT_DARK &&
            (rim + BORDER..rim + OUTSIDE).any { brightness.at(x(it), y(it)) > LIGHT_ABOVE }
    }.toDouble() / DIRECTIONS
}
