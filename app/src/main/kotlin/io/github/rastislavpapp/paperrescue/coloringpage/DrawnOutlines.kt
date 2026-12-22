/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// These numbers were tuned by eye on four images, see docs/research/coloring-page-conversion.md.
private const val WIDEST_OUTLINE = 28
private const val WEAKEST_SLOPE = BORDER_STRENGTH / 4
private const val DARKER_BY = 0.8 * BORDER_STRENGTH
private const val SHORTEST_EVEN_STRETCH = 60

/**
 * Finds outlines that somebody drew, so that each can become one line instead of a border on either side.
 *
 * An outline is a strip between two borders that face each other, and it is
 * - clearly darker than both sides in one color channel, and not brighter than both sides overall
 *   (that would be a light shape, such as an arm),
 * - about as wide as the strip next to it, because a pen has an even width and a shadow does not,
 * - not much wider than the usual outline in the same image,
 * - long, so that dots stay dots.
 */
internal fun findDrawnOutlines(found: ColorBorders, brightness: Layer): Mask {
    val strips = found.channels.map { Strips(it, found.faint, brightness.blurred(1)) }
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
        for (i in borders.indices) if (borders[i]) widths[i] = measure(i)
    }

    /** Walks from a border toward the darker side until it meets the opposite border. */
    private fun measure(i: Int): Float {
        if (steepness(i) < WEAKEST_SLOPE) return 0f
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

    private fun steepness(i: Int): Double {
        val dx = channel.slopeX(i).toDouble()
        val dy = channel.slopeY(i).toDouble()
        return sqrt(dx * dx + dy * dy)
    }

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
        private val dx = -channel.slopeX(from) / steepness(from)
        private val dy = -channel.slopeY(from) / steepness(from)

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
            val steepness = steepness(i)
            return steepness >= WEAKEST_SLOPE &&
                (channel.slopeX(i) * dx + channel.slopeY(i) * dy) / steepness > 0.7
        }

        fun crossesDarkStrip(distance: Double): Boolean {
            val darker = min(before(channel), after(channel, distance)) - middle(channel, distance)
            val dimmer = max(before(brightness), after(brightness, distance)) - middle(brightness, distance)
            return darker > DARKER_BY && dimmer > -4
        }

        private fun before(layer: Layer) = layer.near(x - dx * 5, y - dy * 5)
        private fun middle(layer: Layer, distance: Double) = layer.near(x + dx * distance / 2, y + dy * distance / 2)
        private fun after(layer: Layer, distance: Double) =
            layer.near(x + dx * (distance + 5), y + dy * (distance + 5))
    }
}
