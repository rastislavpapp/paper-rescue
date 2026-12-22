/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Color

/** One number for each pixel, row by row, such as its brightness or its amount of red. */
internal class Layer(val width: Int, val height: Int, private val values: FloatArray) {

    operator fun get(i: Int): Float = values[i]

    /** The value at the nearest pixel. Outside the image, that is a pixel on its edge. */
    fun near(x: Double, y: Double): Float {
        val column = Math.round(x).toInt().coerceIn(0, width - 1)
        val row = Math.round(y).toInt().coerceIn(0, height - 1)
        return values[row * width + column]
    }

    /** How fast the value rises to the right. Needs two pixels on either side. */
    fun slopeX(i: Int): Float = values[i + 2] - values[i - 2]

    /** How fast the value rises downwards. Needs two pixels above and below. */
    fun slopeY(i: Int): Float = values[i + 2 * width] - values[i - 2 * width]

    /** Each pixel becomes the average of the square that reaches [radius] pixels around it. */
    fun blurred(radius: Int): Layer {
        val rows = FloatArray(values.size)
        for (y in 0 until height) blurLine(values, rows, y * width, 1, width, radius)
        val both = FloatArray(values.size)
        for (x in 0 until width) blurLine(rows, both, x, width, height, radius)
        return Layer(width, height, both)
    }

    private fun blurLine(from: FloatArray, to: FloatArray, start: Int, step: Int, length: Int, radius: Int) {
        fun at(k: Int) = start + k.coerceIn(0, length - 1) * step
        var sum = 0.0
        for (k in -radius..radius) sum += from[at(k)]
        for (k in 0 until length) {
            to[at(k)] = (sum / (2 * radius + 1)).toFloat()
            sum += from[at(k + radius + 1)].toDouble() - from[at(k - radius)]
        }
    }
}

internal inline fun Layer(width: Int, height: Int, valueAt: (Int) -> Float) =
    Layer(width, height, FloatArray(width * height) { valueAt(it) })

internal fun brightnessOf(pixels: IntArray, width: Int, height: Int) = Layer(width, height) {
    val color = pixels[it]
    (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)).toFloat()
}
