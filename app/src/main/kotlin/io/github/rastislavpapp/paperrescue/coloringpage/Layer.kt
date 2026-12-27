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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val WIDE_BLUR_SHRINK = 4.0

/** One number for each pixel, row by row, such as its amount of red. */
internal class Layer(val width: Int, val height: Int, private val values: FloatArray) {

    operator fun get(i: Int): Float = values[i]

    /** Outside the image, the value of the nearest pixel on its edge. */
    fun at(x: Int, y: Int): Float = values[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    /** How fast the value rises to the right. Needs two pixels on either side. */
    fun slopeX(i: Int): Float = values[i + 2] - values[i - 2]

    /** How fast the value rises downwards. Needs two pixels above and below. */
    fun slopeY(i: Int): Float = values[i + 2 * width] - values[i - 2 * width]

    fun steepness(i: Int): Double = hypot(slopeX(i).toDouble(), slopeY(i).toDouble())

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

    private fun between(x: Double, y: Double): Float {
        val left = floor(x).toInt()
        val top = floor(y).toInt()
        val right = (x - left).toFloat()
        val down = (y - top).toFloat()
        return (at(left, top) * (1 - right) + at(left + 1, top) * right) * (1 - down) +
            (at(left, top + 1) * (1 - right) + at(left + 1, top + 1) * right) * down
    }

    /** Gaussian blur. */
    fun blurred(sigma: Double): Layer {
        val weights = bellCurve(sigma, reach = ceil(3 * sigma).toInt())
        val total = 2 * weights.sum() - weights[0]
        for (k in weights.indices) weights[k] /= total

        val rows = FloatArray(values.size)
        forEachRow(height) { y ->
            for (x in 0 until width) {
                var sum = weights[0] * at(x, y)
                for (k in 1 until weights.size) sum += weights[k] * (at(x - k, y) + at(x + k, y))
                rows[y * width + x] = sum
            }
        }
        val both = FloatArray(values.size)
        forEachRow(height) { y ->
            for (k in weights.indices) {
                val above = max(0, y - k) * width
                val below = min(height - 1, y + k) * width
                // The middle row is both above and below.
                val weight = if (k == 0) weights[0] / 2 else weights[k]
                for (x in 0 until width) both[y * width + x] += weight * (rows[above + x] + rows[below + x])
            }
        }
        return Layer(width, height, both)
    }

    /** About the same as [blurred], but much faster for a wide blur. Works on a smaller copy. */
    fun blurredWidely(sigma: Double): Layer =
        scaled(1 / WIDE_BLUR_SHRINK).blurred(sigma / WIDE_BLUR_SHRINK).scaled(width, height)

    /** The highest value in the square that reaches [radius] pixels around each pixel. */
    fun highestWithin(radius: Int): Layer {
        val rows = FloatArray(values.size)
        forEachRow(height) { y ->
            for (x in 0 until width) {
                var highest = values[y * width + x]
                for (near in max(0, x - radius)..min(width - 1, x + radius)) highest = max(highest, values[y * width + near])
                rows[y * width + x] = highest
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

    /** Each pixel becomes the average along the line through it, which may bend. Pixels about [sigma] away count less. */
    fun averagedAlong(directions: Directions, sigma: Double): Layer {
        val weights = bellCurve(sigma, reach = ceil(2 * sigma).toInt())
        val averages = FloatArray(values.size)
        forEachRow(height) { y ->
            for (x in 0 until width) averages[y * width + x] = averageAlong(directions, x, y, weights)
        }
        return Layer(width, height, averages)
    }

    private fun averageAlong(directions: Directions, x: Int, y: Int, weights: FloatArray): Float {
        val start = y * width + x
        var sum = values[start]
        var total = 1f
        for (side in -1..1 step 2) {
            var stepX = side * directions.x[start]
            var stepY = side * directions.y[start]
            var toX = x + stepX
            var toY = y + stepY
            for (k in 1 until weights.size) {
                val column = toX.roundToInt()
                val row = toY.roundToInt()
                if (column !in 0 until width || row !in 0 until height) break
                val near = row * width + column
                sum += weights[k] * values[near]
                total += weights[k]

                // A direction may point either way along the line. Keep going forward.
                val sign = if (directions.x[near] * stepX + directions.y[near] * stepY < 0) -1 else 1
                stepX = sign * directions.x[near]
                stepY = sign * directions.y[near]
                toX += stepX
                toY += stepY
            }
        }
        return sum / total
    }
}

/** The weight of a pixel itself, and of those up to [reach] pixels away. */
private fun bellCurve(sigma: Double, reach: Int) = FloatArray(reach + 1) { exp(-0.5 * it * it / (sigma * sigma)).toFloat() }

internal inline fun Layer(width: Int, height: Int, valueAt: (Int) -> Float) =
    Layer(width, height, FloatArray(width * height) { valueAt(it) })

/** The direction in which a line runs through each pixel, as a step of one pixel to the right and down. */
internal class Directions(val x: Layer, val y: Layer)

/** Does the rows of an image on several processor cores at once. */
internal fun forEachRow(height: Int, action: (Int) -> Unit) = IntStream.range(0, height).parallel().forEach { action(it) }
