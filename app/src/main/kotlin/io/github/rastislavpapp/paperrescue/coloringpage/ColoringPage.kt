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

/**
 * Every image is converted at this size, so that widths and lengths in pixels mean the same for all of them.
 * At 1400 lines are visibly jagged. More than this looks the same and takes more memory.
 */
private const val LONG_SIDE = 2100

/**
 * Turns an image into a coloring page: black and gray lines on white, to be printed and colored by hand.
 *
 * Lines appear along drawn outlines, and where a darker color meets a lighter one. Large areas stay white, even dark
 * ones, to leave room for coloring. Only very small ones, such as a pupil, may be filled in.
 *
 * It works like a pencil filter: a pixel gets ink if it is clearly darker than the ones around it. [darknessOf] measures
 * how much darker each pixel is, and [inkFor] turns that into lines and leaves out specks.
 *
 * The page keeps the image's proportions, with its longer side [LONG_SIDE] pixels. Transparent parts count as white.
 * This is slow, so call it in the background.
 */
fun toColoringPage(image: Bitmap): Bitmap {
    val prepared = onWhiteBackground(resized(image))
    val width = prepared.width
    val height = prepared.height
    val pixels = IntArray(width * height)
    prepared.getPixels(pixels, 0, width, 0, 0, width, height)

    val ink = inkFor(darknessOf(pixels, width, height))
    for (i in pixels.indices) {
        val gray = (255 * (1 - ink[i])).roundToInt()
        pixels[i] = Color.rgb(gray, gray, gray)
    }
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
