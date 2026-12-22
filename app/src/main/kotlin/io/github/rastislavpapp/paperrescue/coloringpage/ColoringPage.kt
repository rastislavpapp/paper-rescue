/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

/** Every image is converted at this size, so that widths and lengths in pixels mean the same for all of them. */
private const val LONG_SIDE = 1400

/** Shorter pieces of line are more likely texture than drawing. */
private const val SHORTEST_LINE = 50
private const val SHORTEST_BORDER = 12
private const val LONGEST_TWIG = 14

/** Small areas darker than this, such as pupils, stay solid black. */
private const val SOLID_BELOW = 55f
private const val LARGEST_SOLID_SHARE = 0.004

/** Draws the borders between colors, and the drawn outlines, as thin black lines on white. */
fun toColoringPage(image: Bitmap): Bitmap {
    val prepared = onWhiteBackground(resized(image))
    val width = prepared.width
    val height = prepared.height
    val pixels = IntArray(width * height)
    prepared.getPixels(pixels, 0, width, 0, 0, width, height)

    val ink = findInk(pixels, width, height)

    for (i in pixels.indices) pixels[i] = if (ink[i]) Color.BLACK else Color.WHITE
    return createBitmap(width, height).apply { setPixels(pixels, 0, width, 0, 0, width, height) }
}

private fun resized(image: Bitmap): Bitmap {
    val scale = LONG_SIDE.toDouble() / max(image.width, image.height)
    return image.scale(
        (image.width * scale).roundToInt().coerceAtLeast(1),
        (image.height * scale).roundToInt().coerceAtLeast(1)
    )
}

private fun onWhiteBackground(image: Bitmap): Bitmap {
    if (!image.hasAlpha()) return image

    val opaque = createBitmap(image.width, image.height)
    Canvas(opaque).apply {
        drawColor(Color.WHITE)
        drawBitmap(image, 0f, 0f, null)
    }
    return opaque
}

/** The conversion itself, on opaque ARGB [pixels]. */
internal fun findInk(pixels: IntArray, width: Int, height: Int): Mask {
    val brightness = brightnessOf(pixels, width, height)
    val lines = findLines(pixels, brightness, width, height)
    val solid = smallDarkAreas(brightness)
    return smoothed(lines.grown(1) or solid)
}

/** Lines one pixel wide. */
private fun findLines(pixels: IntArray, brightness: Layer, width: Int, height: Int): Mask {
    val found = findColorBorders(pixels, width, height)
    val borders = found.borders.keepBlobs { it.size >= SHORTEST_BORDER }
    val outlines = findDrawnOutlines(found, brightness)

    // Growing an outline takes in its own two borders, so that thinning leaves one line in the middle.
    val joined = (borders or outlines.grown(2)).withHolesFilled(smallerThan = 150, beside = outlines.grown(4))
    return joined.thinned()
        .withoutTwigs(LONGEST_TWIG)
        .keepBlobs { it.size >= SHORTEST_LINE }
}

private fun smallDarkAreas(brightness: Layer): Mask {
    val blurred = brightness.blurred(1)
    val dark = Mask(brightness.width, brightness.height) { blurred[it] < SOLID_BELOW }
    // Thin dark lines are drawn as lines already. Only areas with some depth count as solid.
    val shallow = dark.inverted().grown(4)
    val largest = LARGEST_SOLID_SHARE * brightness.width * brightness.height
    return dark.keepBlobs { blob -> blob.size < largest && blob.any { !shallow[it] } }
}

private fun smoothed(ink: Mask): Mask {
    val soft = Layer(ink.width, ink.height) { if (ink[it]) 1f else 0f }.blurred(1).blurred(1)
    return Mask(ink.width, ink.height) { soft[it] > 0.45f }
}
