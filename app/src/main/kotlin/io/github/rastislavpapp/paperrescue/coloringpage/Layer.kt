/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import java.util.stream.IntStream
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val WIDE_BLUR_SHRINK = 4.0

/** One number for each pixel, row by row, such as its amount of red. */
internal class Layer(val width: Int, val height: Int, private val values: FloatArray) {

    operator fun get(i: Int): Float = values[i]

    operator fun set(i: Int, value: Float) {
        values[i] = value
    }

    /** Outside the image, the value of the nearest pixel on its edge. */
    fun at(x: Int, y: Int): Float = values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    /** How fast the value rises to the right. Needs two pixels on either side. */
    fun slopeX(i: Int): Float = values[i + 2] - values[i - 2]

    /** How fast the value rises downwards. Needs two pixels above and below. */
    fun slopeY(i: Int): Float = values[i + 2 * width] - values[i - 2 * width]

    fun steepness(i: Int): Float {
        val x = slopeX(i)
        val y = slopeY(i)
        return sqrt(x * x + y * y)
    }

    fun scaled(scale: Double): Layer =
        scaled((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))

    fun scaled(newWidth: Int, newHeight: Int): Layer {
        val scaled = FloatArray(newWidth * newHeight)
        forEachRow(newHeight) { y ->
            for (x in 0 until newWidth) {
                scaled[y * newWidth + x] = between((x + 0.5) * width / newWidth - 0.5, (y + 0.5) * height / newHeight - 0.5)
            }
        }
        return Layer(newWidth, newHeight, scaled)
    }

    /** The value at a place between pixels, from the four around it. */
    fun between(x: Double, y: Double): Float {
        val left = floor(x).toInt()
        val top = floor(y).toInt()
        val right = (x - left).toFloat()
        val down = (y - top).toFloat()
        return (at(left, top) * (1 - right) + at(left + 1, top) * right) * (1 - down) +
            (at(left, top + 1) * (1 - right) + at(left + 1, top + 1) * right) * down
    }

    /** Gaussian blur. */
    fun blurred(sigma: Double): Layer {
        val blurred = FloatArray(values.size)
        forEachBlurredRow(sigma) { y, row -> row.copyInto(blurred, y * width) }
        return Layer(width, height, blurred)
    }

    /** Like [blurred], but in place. */
    fun blur(sigma: Double) = forEachBlurredRow(sigma) { y, row -> row.copyInto(values, y * width) }

    /** Like [blurred], but hands over one row at a time, which saves the memory for a whole layer. */
    inline fun forEachBlurredRow(sigma: Double, crossinline action: (y: Int, row: FloatArray) -> Unit) {
        val weights = blurWeights(sigma)
        val sideways = blurredSideways(weights)
        forEachRow(height) { y -> action(y, blurredRow(sideways, y, weights)) }
    }

    fun blurredSideways(weights: FloatArray): FloatArray {
        val reach = weights.size - 1
        val rows = FloatArray(values.size)
        forEachRow(height) { y ->
            // Going on past both ends saves checking for them at every pixel.
            val longer = FloatArray(width + 2 * reach) { at(it - reach, y) }
            val start = y * width
            for (x in 0 until width) rows[start + x] = weights[0] * longer[reach + x]
            for (k in 1..reach) {
                val weight = weights[k]
                for (x in 0 until width) rows[start + x] += weight * (longer[reach + x - k] + longer[reach + x + k])
            }
        }
        return rows
    }

    fun blurredRow(sideways: FloatArray, y: Int, weights: FloatArray): FloatArray {
        val row = FloatArray(width)
        for (k in weights.indices) {
            val above = max(0, y - k) * width
            val below = min(height - 1, y + k) * width
            // The middle row is both above and below.
            val weight = if (k == 0) weights[0] / 2 else weights[k]
            for (x in 0 until width) row[x] += weight * (sideways[above + x] + sideways[below + x])
        }
        return row
    }

    /** About the same as [blurred], but much faster for a wide blur, and smaller. */
    fun blurredWidely(sigma: Double): Enlarged =
        Enlarged(scaled(1 / WIDE_BLUR_SHRINK).blurred(sigma / WIDE_BLUR_SHRINK), width, height)

    /** The highest value in the square that reaches [radius] pixels around each pixel. */
    fun highestWithin(radius: Int): Layer {
        val rows = FloatArray(values.size)
        forEachRow(height) { y ->
            val start = y * width
            values.copyInto(rows, start, start, start + width)
            for (away in 1..radius) {
                for (x in away until width) rows[start + x] = max(rows[start + x], values[start + x - away])
                for (x in 0 until width - away) rows[start + x] = max(rows[start + x], values[start + x + away])
            }
        }
        val both = rows.copyOf()
        forEachRow(height) { y ->
            for (near in max(0, y - radius)..min(height - 1, y + radius)) {
                for (x in 0 until width) both[y * width + x] = max(both[y * width + x], rows[near * width + x])
            }
        }
        return Layer(width, height, both)
    }

    /** Gives every pixel a new value, in place: a copy would take several megabytes. */
    inline fun change(crossinline valueAt: (Int) -> Float) =
        forEachRow(height) { y -> for (i in y * width until (y + 1) * width) this[i] = valueAt(i) }

    /**
     * The average along the line through pixel [i], which may bend. The [weights] are for the pixel itself, the next one on
     * either side, and so on.
     */
    fun averageAlong(directions: Directions, i: Int, weights: FloatArray): Float =
        averageAlong(directions, i % width, i / width, weights)

    private fun averageAlong(directions: Directions, x: Int, y: Int, weights: FloatArray): Float {
        var sum = values[y * width + x]
        var total = 1f
        val start = directions.indexAt(x, y)
        for (side in -1..1 step 2) {
            var stepX = side * directions.x[start]
            var stepY = side * directions.y[start]
            var toX = x + stepX
            var toY = y + stepY
            for (k in 1 until weights.size) {
                if (toX < -0.5f || toY < -0.5f) break
                val column = (toX + 0.5f).toInt()
                val row = (toY + 0.5f).toInt()
                if (column >= width || row >= height) break
                sum += weights[k] * values[row * width + column]
                total += weights[k]

                // A direction may point either way along the line. Keep going forward.
                val near = directions.indexAt(column, row)
                val alongX = directions.x[near]
                val alongY = directions.y[near]
                val sign = if (alongX * stepX + alongY * stepY < 0) -1 else 1
                stepX = sign * alongX
                stepY = sign * alongY
                toX += stepX
                toY += stepY
            }
        }
        return sum / total
    }
}

/** A small layer, read as if it had been scaled to this size. For smooth values, that saves much memory. */
internal class Enlarged(private val small: Layer, private val width: Int, private val height: Int) {

    operator fun get(i: Int): Float =
        small.between((i % width + 0.5) * small.width / width - 0.5, (i / width + 0.5) * small.height / height - 0.5)
}

/** The weight of a pixel itself, and of those up to [reach] pixels away. */
internal fun bellCurve(sigma: Double, reach: Int) = FloatArray(reach + 1) { exp(-0.5 * it * it / (sigma * sigma)).toFloat() }

/** Like [bellCurve], but the weights of all pixels, on both sides, add up to 1. */
internal fun blurWeights(sigma: Double): FloatArray {
    val weights = bellCurve(sigma, reach = ceil(3 * sigma).toInt())
    val total = 2 * weights.sum() - weights[0]
    for (k in weights.indices) weights[k] /= total
    return weights
}

/** Asks for the values on several processor cores at once, so [valueAt] must not change anything. */
internal inline fun Layer(width: Int, height: Int, crossinline valueAt: (Int) -> Float): Layer {
    val values = FloatArray(width * height)
    forEachRow(height) { y -> for (i in y * width until (y + 1) * width) values[i] = valueAt(i) }
    return Layer(width, height, values)
}

/**
 * The direction in which a line runs through each pixel, as a step of one pixel to the right and down.
 * Neighbors run nearly alike, so [x] and [y] have one value for each square of two by two pixels.
 */
internal class Directions(val x: Layer, val y: Layer) {

    fun indexAt(column: Int, row: Int): Int = row / 2 * x.width + column / 2
}

/** Does the rows of an image on several processor cores at once. */
internal fun forEachRow(height: Int, action: (Int) -> Unit) = IntStream.range(0, height).parallel().forEach { action(it) }
