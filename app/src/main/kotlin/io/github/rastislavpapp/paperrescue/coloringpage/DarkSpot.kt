/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// These numbers come from measuring the larger dark areas in twenty images, and the eyes in two hundred, of 255 where
// they are brightness.
internal const val DARK_BELOW = 60f
private const val AVERAGE_BELOW = 34.0

/** Narrower dark parts are lines, or bridges between areas that are better judged one by one. */
internal const val HALF_NARROWEST = 3

/** In pixels, without the narrow parts. */
private const val SMALLEST = 20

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

/** What an area needs at least to be a spot, which counts only beside a sure one. Cartoon eyes are often tall. */
private const val EASIER_AVERAGE_BELOW = 50.0
private const val PALER_AVERAGE_BELOW = 60.0
private const val EASIER_FILLED = 0.8
private const val EASIER_LARGE_FILLED = 0.88
private const val EASIER_LENGTH = 2.6
private const val UPRIGHT_LENGTH = 3.0
private const val EASIER_LIGHT_SHARE = 0.4

/** What a highlight at the rim is like. Sizes are shares of the pupil, distances shares of its radius. */
private const val SHINY_SMALLEST = 150
private const val HIGHLIGHT_ABOVE = 180f
private const val HIGHLIGHT_BRIGHT_LEAST = 0.003
private const val HIGHLIGHT_LEAST = 0.04
private const val HIGHLIGHT_MOST = 0.2
private const val HIGHLIGHT_REACH = 0.6
private const val HIGHLIGHT_LENGTH = 3.2
private const val HIGHLIGHT_LOWEST = 0.25

/** What the pupil is like with its highlight. A darker one may be less close to an ellipse. */
private const val SHINY_AVERAGE_BELOW = 40.0
private const val SHINY_FILLED = 0.92
private const val SHINY_DARK_BELOW = 20.0
private const val SHINY_DARK_FILLED = 0.8

/** What each of two nearly equal spots needs, so that both are sure. */
private const val TWIN_SMALLEST = 150
private const val TWIN_AVERAGE_BELOW = 37.0
private const val TWIN_FILLED = 0.94
private const val LARGE_TWIN_LENGTH = 2.3
private const val MOST_TWIN_DIFFERENCE = 1.6

/** As bright around as the white of an eye, on this share of the rim. */
private const val WHITE_ABOVE = 190.0
private const val WHITE_SHARE = 0.95

/** Partners are at most [PAIR_DISTANCE] times as far apart as they are wide, but tiny ones may be as far as larger. */
private const val PAIR_DISTANCE = 8
private const val LEAST_WIDTH = 16.0
private const val NEAREST_RADII = 1.3
private const val MOST_SIZE_DIFFERENCE = 4.0

/** What counts as a difference of 1 between partners, of 255. */
private const val AVERAGE_STEP = 25
private const val AROUND_STEP = 80
private const val TINT_STEP = 25

/** What the other differences between partners weigh. */
private const val SHAPE_WEIGHT = 3
private const val DISTANCE_WEIGHT = 1.5

/** The colors of an image and, slightly blurred against grain, how bright they are. */
internal class ShadedImage(val pixels: IntArray, val width: Int, val height: Int) {
    val brightness = Layer(width, height) { brightnessOf(pixels[it]) }.blurred(1.5)
    val whole = Box(0, 0, width, height)

    /** Everywhere a partner of the [spot] can be. */
    fun boxAround(spot: DarkSpot): Box {
        val reach = (PAIR_DISTANCE * sqrt(spot.size.toDouble())).roundToInt()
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
            .withHolesFilled((HIGHLIGHT_SHARE * largest).toInt())
        val averageBelow = if (darkBelow > DARK_BELOW) PALER_AVERAGE_BELOW else EASIER_AVERAGE_BELOW
        val spots = mutableListOf<DarkSpot>()
        areas.forEachBlob { area ->
            if (area.size >= SMALLEST && area.size <= largest) {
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
        val isLarge = area.size >= LARGE
        if (filled < (if (isLarge) EASIER_LARGE_FILLED else EASIER_FILLED)) return null
        if (shape.length > (if (shape.isUpright) UPRIGHT_LENGTH else EASIER_LENGTH)) return null
        val rim = Rim(shape, box, areas)
        val light = lightShare(rim)
        if (light < EASIER_LIGHT_SHARE) return null
        val isRound = filled >= (if (isLarge) LARGE_LEAST_FILLED else LEAST_FILLED)
        val isDarkInLight = average < AVERAGE_BELOW && isRound && light >= LIGHT_SHARE
        val isPureBlack = average < BLACK_BELOW && filled >= BLACK_FILLED
        val isSure = shape.length <= LONGEST_FOR_ITS_WIDTH && (isDarkInLight || isPureBlack)
        return DarkSpot(pixelsOf(area, box), area.size, shape, average, light, colorAround(rim), isSure, isShiny = false)
    }

    /**
     * A spot that is a pupil with a highlight at its rim, or null if there is none.
     *
     * Such a highlight takes a bite out of the pupil, which is then too ragged to be a spot. So this closes the bite
     * and measures the shape as a whole. Few other dark areas have something small and bright in just that place.
     */
    private fun shinySpotIn(area: Blob, box: Box, areas: Mask, dark: Mask, average: Double): DarkSpot? {
        if (area.size < SHINY_SMALLEST) return null
        val reach = (HIGHLIGHT_REACH * sqrt(area.size / PI)).roundToInt()
        val near = box.around(area, reach + 1)
        val part = Mask(near.width, near.height)
        area.forEach { part[near.indexOf(box.x(it), box.y(it))] = true }
        val whole = part.withGapsClosed(reach)
        val pupil = BlobFinder(whole).next() ?: return null
        val shape = Shape(pupil, near)
        if (!hasHighlight(whole, near, shape) { dark.at(near.x(it) - box.left, near.y(it) - box.top) }) return null

        val leastFilled = if (average < SHINY_DARK_BELOW) SHINY_DARK_FILLED else SHINY_FILLED
        if (shape.filledShare(pupil.size) < leastFilled) return null
        if (shape.length > LONGEST_FOR_ITS_WIDTH) return null
        val rim = Rim(shape, box, areas)
        val light = lightShare(rim)
        if (light < EASIER_LIGHT_SHARE) return null
        val isSure = light >= LIGHT_SHARE && average < SHINY_AVERAGE_BELOW
        return DarkSpot(pixelsOf(area, box), pupil.size, shape, average, light, colorAround(rim), isSure, isShiny = true)
    }

    /** Whether the light part of a pupil is a highlight: small, bright, not long like a gap, and not at the bottom. */
    private fun hasHighlight(whole: Mask, near: Box, shape: Shape, isDark: (Int) -> Boolean): Boolean {
        val bright = Mask(near.width, near.height) {
            whole[it] && brightness.at(near.x(it), near.y(it)) > HIGHLIGHT_ABOVE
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
        if (brightSize < HIGHLIGHT_BRIGHT_LEAST * size) return false
        if (lightSize < HIGHLIGHT_LEAST * size || lightSize > HIGHLIGHT_MOST * size) return false
        if (brightY / brightSize > shape.middleY + HIGHLIGHT_LOWEST * sqrt(size / PI)) return false
        var largest = 0
        var length = 0.0
        bright.forEachBlob {
            if (it.size > largest) {
                largest = it.size
                length = Shape(it, near).length
            }
        }
        return length <= HIGHLIGHT_LENGTH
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
            val color = pixels[whole.indexOf(x, y)]
            red += color shr 16 and 0xff
            green += color shr 8 and 0xff
            blue += color and 0xff
        }
        return Rgb(red / DIRECTIONS, green / DIRECTIONS, blue / DIRECTIONS)
    }
}

/** A part of an image, without its last column and row. It numbers its pixels by itself, row by row. */
internal class Box(val left: Int, val top: Int, private val right: Int, private val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun x(i: Int): Int = left + i % width
    fun y(i: Int): Int = top + i / width
    fun indexOf(x: Int, y: Int): Int = (y - top) * width + x - left

    /** The smallest box around an [area] of this one, and [margin] more on each side. */
    fun around(area: Blob, margin: Int): Box {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = 0
        var bottom = 0
        area.forEach {
            left = min(left, x(it))
            top = min(top, y(it))
            right = max(right, x(it))
            bottom = max(bottom, y(it))
        }
        return Box(left - margin, top - margin, right + margin + 1, bottom + margin + 1)
    }
}

/**
 * A dark area that may be a pupil. It counts if it [isSure], or if it is the partner of one that is.
 *
 * [average] is how bright it is, [light] on what share of its rim something light begins, and [colorAround] what color
 * that has. If it [isShiny], [size] and [shape] include the highlight, but its pixels do not.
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

    /** Whether it can hardly be anything but an eye, because of its highlight or the white around it. */
    val isClearlyEye: Boolean get() = isShiny || light > WHITE_SHARE && colorAround.brightness > WHITE_ABOVE

    private val isGoodTwin: Boolean
        get() = size >= TWIN_SMALLEST && average < TWIN_AVERAGE_BELOW && filled >= TWIN_FILLED && light >= LIGHT_SHARE &&
            shape.length < when {
                size >= LARGE -> LARGE_TWIN_LENGTH
                shape.isUpright && colorAround.brightness > WHITE_ABOVE -> UPRIGHT_LENGTH
                else -> LONGEST_FOR_ITS_WIDTH
            }

    inline fun forEachPixel(action: (Int) -> Unit) = pixels.forEach(action)

    /** Whether both are the same place in the image, found in different ways. */
    fun isSameAs(other: DarkSpot): Boolean = shape.distanceTo(other.shape) < max(radius, other.radius) || other === this

    /** Whether size and place allow both to be the eyes of one face: beside each other rather than one above the other. */
    fun mayBePartnerOf(other: DarkSpot): Boolean {
        val distance = shape.distanceTo(other.shape)
        return size < MOST_SIZE_DIFFERENCE * other.size && other.size < MOST_SIZE_DIFFERENCE * size &&
            distance > NEAREST_RADII * (radius + other.radius) && distance < farthest(other) &&
            abs(shape.middleY - other.shape.middleY) < abs(shape.middleX - other.shape.middleX)
    }

    /** Whether both are so good and so similar that they are sure together. */
    fun isTwinOf(other: DarkSpot): Boolean =
        isGoodTwin && other.isGoodTwin && mayBePartnerOf(other) && differenceTo(other) < MOST_TWIN_DIFFERENCE

    /**
     * How little two spots look like the eyes of one face, from about 0 for a perfect pair. Counts how much they and
     * what is around them differ, how far apart they are, and how little even the worse one looks like a pupil.
     */
    fun differenceTo(other: DarkSpot): Double =
        abs(ln(size.toDouble() / other.size)) +
            abs(average - other.average) / AVERAGE_STEP +
            abs(shape.length - other.shape.length) / 2 +
            abs(colorAround.brightness - other.colorAround.brightness) / AROUND_STEP +
            colorAround.tintDifferenceTo(other.colorAround) / TINT_STEP +
            DISTANCE_WEIGHT * shape.distanceTo(other.shape) / farthest(other) +
            SHAPE_WEIGHT * (1 - min(filled, other.filled)) +
            (1 - min(light, other.light)) -
            (if (isShiny && other.isShiny) 1 else 0)

    private fun farthest(other: DarkSpot): Double = PAIR_DISTANCE * max(LEAST_WIDTH, sqrt(max(size, other.size).toDouble()))
}

/** An average color. */
internal class Rgb(private val red: Double, private val green: Double, private val blue: Double) {
    val brightness: Double get() = 0.299 * red + 0.587 * green + 0.114 * blue

    /** How different the colors are apart from their brightness, so that a shadow on half a face matters less. */
    fun tintDifferenceTo(other: Rgb): Double =
        hypot((red - green) - (other.red - other.green), (blue - green) - (other.blue - other.green))
}

private fun brightnessOf(color: Int): Float =
    0.299f * (color shr 16 and 0xff) + 0.587f * (color shr 8 and 0xff) + 0.114f * (color and 0xff)

private fun Mask.withoutNarrowParts(half: Int): Mask = this and inverted().grown(half).inverted().grown(half)

/** Where the middle of an area is, and how far its pixels are spread around it. */
internal class Shape(area: Blob, box: Box) {
    val middleX: Double
    val middleY: Double
    val longest: Double
    private val shortest: Double

    /** Whether it is rather tall than wide. */
    val isUpright: Boolean

    init {
        var x = 0.0
        var y = 0.0
        area.forEach {
            x += box.x(it)
            y += box.y(it)
        }
        middleX = x / area.size
        middleY = y / area.size

        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        area.forEach {
            val dx = box.x(it) - middleX
            val dy = box.y(it) - middleY
            xx += dx * dx
            yy += dy * dy
            xy += dx * dy
        }
        val average = (xx + yy) / 2 / area.size
        val difference = hypot((xx - yy) / 2, xy) / area.size
        // Half the length and width of the ellipse whose pixels are spread like that.
        longest = 2 * sqrt(average + difference)
        shortest = 2 * sqrt(max(average - difference, 0.1))
        isUpright = yy - xx > 2 * abs(xy)
    }

    /** How many times as long as wide. */
    val length: Double get() = longest / shortest

    fun distanceTo(other: Shape): Double = hypot(middleX - other.middleX, middleY - other.middleY)

    fun filledShare(size: Int): Double = size / (PI * longest * shortest)
}

/** Where an area ends in each of [DIRECTIONS], seen from its middle. */
private class Rim(private val shape: Shape, box: Box, areas: Mask) {
    private val distances = IntArray(DIRECTIONS) { direction ->
        (0..(1.3 * shape.longest).toInt()).lastOrNull {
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
