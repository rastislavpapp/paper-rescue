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
 * Puts ink where the image is darker than what lies right beside it: along drawn outlines, and on the darker side of
 * a border between colors. Large areas stay white, even dark ones. Very small ones, such as a pupil, may turn black.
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
