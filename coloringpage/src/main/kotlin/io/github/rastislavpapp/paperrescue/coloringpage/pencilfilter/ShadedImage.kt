/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Blob
import io.github.rastislavpapp.paperrescue.coloringpage.raster.BlobFinder
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Box
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Brightness
import io.github.rastislavpapp.paperrescue.coloringpage.raster.ColorImage
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Shape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * An eye has something light around it, such as its white or the skin. To check that, the brightness is read outward
 * from the rim of an area in [DIRECTIONS] directions. A direction counts as light if the image is brighter than
 * [NOT_DARK] after [BORDER] pixels, and brighter than [LIGHT_ABOVE] somewhere between there and [OUTSIDE] pixels.
 */
private const val LIGHT_ABOVE = 90f
private const val NOT_DARK = 60f
private const val BORDER = 5
private const val OUTSIDE = 10
private const val DIRECTIONS = 48

/** The colors of an image and, slightly blurred against grain, how bright they are. */
internal class ShadedImage(private val colors: ColorImage) {
    val width = colors.width
    val height = colors.height
    val brightness = Layer(width, height) {
        val color = colors[it]
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        Brightness.of(red.toFloat(), green.toFloat(), blue.toFloat())
    }.blurred(1.5)
    val whole = Box(0, 0, width, height)

    /** Where a closer look searches for a partner of the [spot]. A larger partner may also be farther away. */
    fun boxAround(spot: DarkSpot): Box {
        val reach = spot.searchReach
        val x = spot.shape.middleX.roundToInt()
        val y = spot.shape.middleY.roundToInt()
        return Box(max(0, x - reach), max(0, y - reach), min(width, x + reach), min(height, y + reach))
    }

    /**
     * Finds the dark spots in a part of the image: areas that could be a pupil, a nose or an open mouth, if something
     * else speaks for it too.
     *
     * An area is what is left of the pixels darker than [darkBelow] without the parts narrower than twice
     * [halfNarrowest]. Holes up to [holes] pixels are filled before, so that a highlight does not make a pupil narrow.
     */
    fun darkSpots(box: Box, darkBelow: Float, halfNarrowest: Int, largest: Double, holes: Int = 0): List<DarkSpot> {
        val dark = Mask(box.width, box.height) { brightness.at(box.x(it), box.y(it)) < darkBelow }
        val areas = (if (holes > 0) dark.withHolesFilled(holes) else dark)
            .withoutNarrowParts(halfNarrowest)
            .withHolesFilled((SpotLimits.HIGHLIGHT_SHARE * largest).toInt())
        val averageBelow =
            if (darkBelow > SpotLimits.DARK_BELOW) SpotLimits.PALER_AVERAGE_BELOW else SpotLimits.EASIER_AVERAGE_BELOW
        val spots = mutableListOf<DarkSpot>()
        areas.forEachBlob { area ->
            if (area.size >= SpotLimits.SMALLEST && area.size <= largest) {
                val average = averageOf(area, box, dark)
                if (average < averageBelow) {
                    val spot = shinySpotIn(area, box, areas, dark, average) ?: plainSpotIn(area, box, areas, average)
                    if (spot != null) spots += spot
                }
            }
        }
        return spots
    }

    /** How bright an area is without its highlights. */
    private fun averageOf(area: Blob, box: Box, dark: Mask): Double {
        var sum = 0.0
        area.forEach { if (dark[it]) sum += brightness.at(box.x(it), box.y(it)) }
        return sum / area.count { dark[it] }
    }

    private fun plainSpotIn(area: Blob, box: Box, areas: Mask, average: Double): DarkSpot? {
        val shape = Shape(area, box)
        val filled = shape.filledShare(area.size)
        val isLarge = area.size >= SpotLimits.LARGE
        if (filled < (if (isLarge) SpotLimits.EASIER_LARGE_FILLED else SpotLimits.EASIER_FILLED)) return null
        val longest = if (shape.isUpright) SpotLimits.UPRIGHT_LENGTH else SpotLimits.EASIER_LENGTH
        if (shape.lengthToWidth > longest) return null
        val rim = Rim(shape, box, areas)
        val light = lightShare(rim)
        if (light < SpotLimits.EASIER_LIGHT_SHARE) return null
        val isRound = filled >= (if (isLarge) SpotLimits.LARGE_LEAST_FILLED else SpotLimits.LEAST_FILLED)
        val isDarkInLight = average < SpotLimits.AVERAGE_BELOW && isRound && light >= SpotLimits.LIGHT_SHARE
        val isPureBlack = average < SpotLimits.BLACK_BELOW && filled >= SpotLimits.BLACK_FILLED
        val isSure = shape.lengthToWidth <= SpotLimits.LONGEST_FOR_ITS_WIDTH && (isDarkInLight || isPureBlack)
        return DarkSpot(pixelsOf(area, box), area.size, shape, average, light, colorAround(rim), isSure, isShiny = false)
    }

    /**
     * A spot that is a pupil with a highlight at its rim, or null if there is none.
     *
     * Such a highlight takes a bite out of the pupil, which is then too ragged to be a spot. So this closes the bite
     * and measures the shape as a whole. Few other dark areas have something small and bright in just that place.
     */
    private fun shinySpotIn(area: Blob, box: Box, areas: Mask, dark: Mask, average: Double): DarkSpot? {
        if (area.size < SpotLimits.SHINY_SMALLEST) return null
        val reach = (SpotLimits.HIGHLIGHT_REACH * sqrt(area.size / PI)).roundToInt()
        val near = box.around(area, reach + 1)
        val part = Mask(near.width, near.height)
        area.forEach { part[near.indexOf(box.x(it), box.y(it))] = true }
        val whole = part.withGapsClosed(reach)
        val pupil = BlobFinder(whole).next() ?: return null
        val shape = Shape(pupil, near)
        if (!hasHighlight(whole, near, shape) { dark.at(near.x(it) - box.left, near.y(it) - box.top) }) return null

        val leastFilled =
            if (average < SpotLimits.SHINY_DARK_BELOW) SpotLimits.SHINY_DARK_FILLED else SpotLimits.SHINY_FILLED
        if (shape.filledShare(pupil.size) < leastFilled) return null
        if (shape.lengthToWidth > SpotLimits.LONGEST_FOR_ITS_WIDTH) return null
        val rim = Rim(shape, box, areas)
        val light = lightShare(rim)
        if (light < SpotLimits.EASIER_LIGHT_SHARE) return null
        val isSure = light >= SpotLimits.LIGHT_SHARE && average < SpotLimits.SHINY_AVERAGE_BELOW
        return DarkSpot(pixelsOf(area, box), pupil.size, shape, average, light, colorAround(rim), isSure, isShiny = true)
    }

    /** Whether the light part of a pupil is a highlight: small, bright, not long like a gap, and not at the bottom. */
    private fun hasHighlight(whole: Mask, near: Box, shape: Shape, isDark: (Int) -> Boolean): Boolean {
        val bright = Mask(near.width, near.height) {
            whole[it] && brightness.at(near.x(it), near.y(it)) > SpotLimits.HIGHLIGHT_ABOVE
        }
        var size = 0
        var lightSize = 0
        var brightSize = 0
        var brightY = 0.0
        for (i in whole.indices) {
            if (!whole[i]) continue
            size++
            if (!isDark(i)) lightSize++
            if (bright[i]) {
                brightSize++
                brightY += near.y(i)
            }
        }
        if (brightSize < SpotLimits.HIGHLIGHT_BRIGHT_LEAST * size) return false
        if (lightSize < SpotLimits.HIGHLIGHT_LEAST * size || lightSize > SpotLimits.HIGHLIGHT_MOST * size) return false
        if (brightY / brightSize > shape.middleY + SpotLimits.HIGHLIGHT_LOWEST * sqrt(size / PI)) return false
        var largest = 0
        var length = 0.0
        bright.forEachBlob {
            if (it.size > largest) {
                largest = it.size
                length = Shape(it, near).lengthToWidth
            }
        }
        return length <= SpotLimits.HIGHLIGHT_LENGTH
    }

    private fun pixelsOf(area: Blob, box: Box) = IntArray(area.size) {
        val i = area.pixelAt(it)
        whole.indexOf(box.x(i), box.y(i))
    }

    /** In how many of all directions it is light right behind the area. Highlights inside it do not count. */
    private fun lightShare(rim: Rim): Double = (0 until DIRECTIONS).count { direction ->
        fun brightnessAt(distance: Int) = brightness.at(rim.x(direction, distance), rim.y(direction, distance))
        brightnessAt(BORDER) > NOT_DARK && (BORDER..OUTSIDE).any { brightnessAt(it) > LIGHT_ABOVE }
    }.toDouble() / DIRECTIONS

    /** The average of the lightest colors right behind the area, one from each direction. */
    private fun colorAround(rim: Rim): Rgb {
        var red = 0.0
        var green = 0.0
        var blue = 0.0
        for (direction in 0 until DIRECTIONS) {
            val lightest = (BORDER..OUTSIDE).maxBy { brightness.at(rim.x(direction, it), rim.y(direction, it)) }
            val x = rim.x(direction, lightest).coerceIn(0, width - 1)
            val y = rim.y(direction, lightest).coerceIn(0, height - 1)
            val color = colors[whole.indexOf(x, y)]
            red += color shr 16 and 0xff
            green += color shr 8 and 0xff
            blue += color and 0xff
        }
        return Rgb(red / DIRECTIONS, green / DIRECTIONS, blue / DIRECTIONS)
    }
}

/** Where an area ends in each of [DIRECTIONS], seen from its middle. */
private class Rim(private val shape: Shape, box: Box, areas: Mask) {
    private val distances = IntArray(DIRECTIONS) { direction ->
        (0..(1.3 * shape.halfLength).toInt()).lastOrNull {
            areas.at(xFromMiddle(direction, it) - box.left, yFromMiddle(direction, it) - box.top)
        } ?: 0
    }

    /** The point that lies [beyond] pixels behind the rim. */
    fun x(direction: Int, beyond: Int): Int = xFromMiddle(direction, distances[direction] + beyond)
    fun y(direction: Int, beyond: Int): Int = yFromMiddle(direction, distances[direction] + beyond)

    private fun xFromMiddle(direction: Int, distance: Int) =
        (shape.middleX + distance * cos(2 * PI * direction / DIRECTIONS)).roundToInt()

    private fun yFromMiddle(direction: Int, distance: Int) =
        (shape.middleY + distance * sin(2 * PI * direction / DIRECTIONS)).roundToInt()
}

private fun Mask.withoutNarrowParts(half: Int): Mask = this and inverted().grown(half).inverted().grown(half)
