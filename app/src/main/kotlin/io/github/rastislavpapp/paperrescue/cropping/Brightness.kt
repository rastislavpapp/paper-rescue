/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

/** How bright each pixel of an image is, from 0 to 255. */
internal class Brightness private constructor(private val pixels: IntArray, val width: Int, val height: Int) {

    /** The brightness at a place in pixels, or null outside the image. */
    fun at(x: Float, y: Float): Int? =
        if (x >= 0 && y >= 0 && x < width && y < height) pixels[y.toInt() * width + x.toInt()] else null

    /**
     * Finds the patches: groups of touching pixels whose brightness is [wanted]. Leaves out those that take up less than
     * [smallest], a share of the image.
     */
    fun patches(smallest: Float, wanted: (Int) -> Boolean): List<Patch> {
        val unvisited = BooleanArray(pixels.size) { wanted(pixels[it]) }
        val queue = IntArray(pixels.size)
        return pixels.indices.mapNotNull { start ->
            if (unvisited[start]) patchFrom(start, unvisited, queue) else null
        }.filter { it.share >= smallest }
    }

    /** Collects the patch that the pixel [start] belongs to, and marks its pixels as visited. */
    private fun patchFrom(start: Int, unvisited: BooleanArray, queue: IntArray): Patch {
        var size = 0
        fun add(pixel: Int) {
            if (!unvisited[pixel]) return
            unvisited[pixel] = false
            queue[size++] = pixel
        }
        add(start)
        var topLeft = start
        var topRight = start
        var bottomRight = start
        var bottomLeft = start
        var next = 0
        while (next < size) {
            val pixel = queue[next++]
            if (sum(pixel) < sum(topLeft)) topLeft = pixel
            if (difference(pixel) > difference(topRight)) topRight = pixel
            if (sum(pixel) > sum(bottomRight)) bottomRight = pixel
            if (difference(pixel) < difference(bottomLeft)) bottomLeft = pixel

            val x = pixel % width
            if (x > 0) add(pixel - 1)
            if (x < width - 1) add(pixel + 1)
            if (pixel >= width) add(pixel - width)
            if (pixel < pixels.size - width) add(pixel + width)
        }
        // A pixel has a width and height itself, so the patch ends at the far edges of its rightmost and lowest ones.
        val corners = Corners(
            listOf(corner(topLeft), corner(topRight, right = 1), corner(bottomRight, 1, 1), corner(bottomLeft, bottom = 1))
        )
        return Patch(corners, size.toFloat() / pixels.size)
    }

    private fun sum(pixel: Int) = pixel % width + pixel / width

    private fun difference(pixel: Int) = pixel % width - pixel / width

    private fun corner(pixel: Int, right: Int = 0, bottom: Int = 0) =
        Corner((pixel % width + right).toFloat() / width, (pixel / width + bottom).toFloat() / height)

    companion object {
        /** Measures a copy of [image] whose longer side is [longSide] pixels. */
        fun of(image: Bitmap, longSide: Int): Brightness {
            val scale = longSide.toFloat() / max(image.width, image.height)
            val width = (image.width * scale).roundToInt().coerceAtLeast(1)
            val height = (image.height * scale).roundToInt().coerceAtLeast(1)
            val pixels = IntArray(width * height)
            image.scale(width, height).getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) pixels[i] = brightnessOf(pixels[i])
            return Brightness(pixels, width, height)
        }

        /** Green looks brightest to the eye, and blue darkest. */
        private fun brightnessOf(color: Int) =
            ((color shr 16 and 255) * 3 + (color shr 8 and 255) * 6 + (color and 255)) / 10
    }
}

/**
 * A group of touching pixels that takes up [share] of an image. [corners] are its pixels that lie furthest towards the
 * four corners of the image. If the patch is a TV, those are the corners of the TV.
 */
internal class Patch(val corners: Corners, val share: Float)
