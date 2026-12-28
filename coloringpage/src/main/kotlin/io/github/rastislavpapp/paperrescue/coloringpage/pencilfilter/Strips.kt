/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import io.github.rastislavpapp.paperrescue.coloringpage.raster.forEachRow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How sharply a color changes where a border is clear, from two pixels before to two behind. */
private const val BORDER_STRENGTH = 30f

private const val WIDEST_OUTLINE = 28
private const val WEAKEST_SLOPE = BORDER_STRENGTH / 4
private const val DARKER_BY = 0.8 * BORDER_STRENGTH
private const val SHORTEST_EVEN_STRETCH = 60

/**
 * Marks the drawn outlines that are darker than the areas on both of their sides.
 *
 * An outline is a narrow strip, and the color changes sharply at both of its edges. The [borders] mark all places where
 * a color changes sharply. So this looks for two borders that face each other with something darker in between.
 */
internal fun darkStrips(channels: List<Layer>, borders: Mask, brightness: Layer): Mask {
    val strips = channels.map { Strips(it, borders, brightness) }
    strips.forEach { it.startWhereEven() }

    val widths = strips.flatMap { it.takenWidths() }.sorted()
    val outlines = Mask(brightness.width, brightness.height)
    if (widths.isEmpty()) return outlines

    // One drawing mostly uses one pen.
    val usual = widths[widths.size / 2]
    strips.forEach {
        it.followLines(usual)
        it.fill(outlines)
    }
    return outlines
        .withGapsClosed(min(6, (usual * 0.3).roundToInt()))
        .withHolesFilled(smallerThan = WIDEST_OUTLINE * WIDEST_OUTLINE / 4)
        .keepLongPieces()
}

/**
 * Marks the borders between colors, as lines one pixel wide. A pixel is on a border if the color changes more sharply
 * there than right before and behind it. Of red, green and blue, the one that changes most at the pixel counts.
 */
internal fun bordersIn(channels: List<Layer>): Mask {
    val width = channels[0].width
    val height = channels[0].height
    val strength = FloatArray(width * height)
    // One step along the direction of the change, as a distance between pixel indices.
    val across = IntArray(width * height)
    val steps = intArrayOf(1, width + 1, width, width - 1)
    forEachInside(width, height) { i ->
        val steepest = channels.maxBy { it.steepness(i) }
        strength[i] = steepest.steepness(i)
        if (strength[i] < WEAKEST_SLOPE) return@forEachInside
        val angle = atan2(steepest.slopeY(i), steepest.slopeX(i))
        across[i] = steps[((angle / (PI / 4)).roundToInt() + 4) % 4]
    }
    val borders = Mask(width, height)
    forEachInside(width, height) { i ->
        val here = strength[i]
        borders[i] = here >= WEAKEST_SLOPE && here > strength[i - across[i]] && here >= strength[i + across[i]]
    }
    return borders
}

/** Slopes need two pixels on every side. */
private inline fun forEachInside(width: Int, height: Int, crossinline action: (Int) -> Unit) {
    forEachRow(height - 4) { y -> for (x in 2 until width - 2) action((y + 2) * width + x) }
}

private fun Mask.keepLongPieces(): Mask {
    val depth = depth()
    return keepBlobs { blob ->
        var deepest = 0f
        blob.forEach { deepest = max(deepest, depth[it]) }
        val width = 2.0 * deepest
        blob.size >= 5 * width * width
    }
}

/** The dark strips in one color [channel]. Each is known by the border pixels on both of its sides. */
private class Strips(private val channel: Layer, private val borders: Mask, private val brightness: Layer) {
    private val width = borders.width
    private val height = borders.height

    /** For a border pixel, how wide the strip is that starts there, or 0 if there is none. */
    private val widths = FloatArray(width * height)

    /** The border pixels whose strip counts as an outline. */
    private var taken = Mask(width, height)

    init {
        forEachRow(height) { y ->
            for (i in y * width until (y + 1) * width) if (borders[i]) widths[i] = measure(i)
        }
    }

    /** Walks from a border toward the darker side until it meets the opposite border. */
    private fun measure(i: Int): Float {
        if (channel.steepness(i) < WEAKEST_SLOPE) return 0f
        val walk = Walk(i)
        var distance = 1.0
        while (distance <= WIDEST_OUTLINE) {
            val at = walk.pixelAt(distance)
            if (at < 0) return 0f
            if (distance >= 3 && walk.meetsOppositeBorder(at)) {
                return if (walk.crossesDarkStrip(distance)) distance.toFloat() else 0f
            }
            distance += 0.5
        }
        return 0f
    }

    /** Takes the stretches where most of the border nearby reports about the same width. */
    fun startWhereEven() {
        val even = Mask(width, height) { widths[it] > 0 && isEvenAround(it) }
        // A few even spots by chance are not a line.
        taken = even and even.grown(2).keepBlobs { blob -> blob.count { even[it] } >= SHORTEST_EVEN_STRETCH }
    }

    private fun isEvenAround(i: Int): Boolean {
        var near = 0
        var same = 0
        forEachNear(i, 10) {
            if (borders[it]) {
                near++
                if (isSimilar(widths[it], widths[i], 0.1)) same++
            }
        }
        return same >= 0.6 * near
    }

    fun takenWidths(): List<Float> = taken.indices.filter { taken[it] }.map { widths[it] }

    /** Goes on along the lines from where they are even, as long as the width changes only slowly. */
    fun followLines(usualWidth: Float) {
        val widest = 2 * usualWidth
        val reach = max(4, (usualWidth * 0.45).roundToInt())
        val toVisit = ArrayDeque<Int>()
        for (i in taken.indices) {
            if (taken[i] && widths[i] > widest) taken[i] = false
            if (taken[i]) toVisit += i
        }
        while (toVisit.isNotEmpty()) {
            val i = toVisit.removeLast()
            forEachNear(i, reach) {
                if (!taken[it] && widths[it] > 0 && widths[it] <= widest && isSimilar(widths[it], widths[i], 0.15)) {
                    taken[it] = true
                    toVisit += it
                }
            }
        }
    }

    /** Marks everything between the two borders of each strip taken. */
    fun fill(outlines: Mask) {
        for (i in taken.indices) {
            if (!taken[i]) continue
            val walk = Walk(i)
            outlines[i] = true
            var distance = 1.0
            while (distance <= widths[i]) {
                outlines[walk.pixelAt(distance)] = true
                distance += 0.5
            }
        }
    }

    private fun isSimilar(width: Float, other: Float, tolerance: Double) =
        abs(width - other) <= 1.5 + tolerance * other

    private inline fun forEachNear(i: Int, reach: Int, action: (Int) -> Unit) {
        val x = i % width
        val y = i / width
        for (yy in max(0, y - reach)..min(height - 1, y + reach)) {
            for (xx in max(0, x - reach)..min(width - 1, x + reach)) action(yy * width + xx)
        }
    }

    /** A straight line from a border pixel, square to the border, toward the darker side. */
    private inner class Walk(from: Int) {
        private val x = from % width
        private val y = from / width
        private val dx = -channel.slopeX(from) / channel.steepness(from)
        private val dy = -channel.slopeY(from) / channel.steepness(from)

        /** The pixel [distance] away, or -1 too close to the edge of the image. */
        fun pixelAt(distance: Double): Int {
            val xx = Math.round(x + dx * distance).toInt()
            val yy = Math.round(y + dy * distance).toInt()
            return if (xx < 2 || yy < 2 || xx >= width - 2 || yy >= height - 2) -1 else yy * width + xx
        }

        /** Borders are one pixel wide, so a slanted walk could slip through. Looking next to it prevents that. */
        fun meetsOppositeBorder(i: Int) =
            isOpposite(i) || isOpposite(i - 1) || isOpposite(i + 1) || isOpposite(i - width) || isOpposite(i + width)

        private fun isOpposite(i: Int): Boolean {
            if (!borders[i]) return false
            val steepness = channel.steepness(i)
            return steepness >= WEAKEST_SLOPE &&
                (channel.slopeX(i) * dx + channel.slopeY(i) * dy) / steepness > 0.7
        }

        fun crossesDarkStrip(distance: Double): Boolean {
            val darker = min(before(channel), after(channel, distance)) - middle(channel, distance)
            val dimmer = max(before(brightness), after(brightness, distance)) - middle(brightness, distance)
            return darker > DARKER_BY && dimmer > -4
        }

        private fun before(layer: Layer) = layer.at((x - dx * 5).roundToInt(), (y - dy * 5).roundToInt())
        private fun middle(layer: Layer, distance: Double) = layer.at((x + dx * distance / 2).roundToInt(), (y + dy * distance / 2).roundToInt())
        private fun after(layer: Layer, distance: Double) =
            layer.at((x + dx * (distance + 5)).roundToInt(), (y + dy * (distance + 5)).roundToInt())
    }
}
