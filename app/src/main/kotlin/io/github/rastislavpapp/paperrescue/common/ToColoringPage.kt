/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.rastislavpapp.paperrescue.coloringpage.ColoringPageConverter
import io.github.rastislavpapp.paperrescue.coloringpage.ColoringPageConverterFactory
import kotlin.math.max
import kotlin.math.roundToInt

private val converter = ColoringPageConverterFactory.create()

/**
 * Turns an image into a coloring page: black and gray lines on white, to be printed and colored by hand.
 *
 * The page keeps the image's proportions, with its longer side [ColoringPageConverter.longSide] pixels. Transparent
 * parts count as white. This is slow, so call it in the background.
 *
 * The conversion itself is done by a [ColoringPageConverter]. It knows nothing about Android, only pixels. So this
 * function scales the image to the right size, draws it on white, and passes on its pixels.
 */
fun toColoringPage(image: Bitmap): Bitmap {
    val prepared = onWhiteBackground(resized(image))
    val width = prepared.width
    val height = prepared.height
    val pixels = IntArray(width * height)
    prepared.getPixels(pixels, 0, width, 0, 0, width, height)

    val page = converter.convert(pixels, width, height)
    return createBitmap(width, height).apply { setPixels(page, 0, width, 0, 0, width, height) }
}

private fun resized(image: Bitmap): Bitmap {
    val scale = converter.longSide.toDouble() / max(image.width, image.height)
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
