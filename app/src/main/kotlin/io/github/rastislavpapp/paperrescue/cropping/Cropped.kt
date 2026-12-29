/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Width divided by height of nearly every TV. */
private const val TV_PROPORTIONS = 16f / 9

/** Proportions that differ from [TV_PROPORTIONS] by less than this share of it count as those of a TV. */
private const val CLOSE_TO_TV = 0.1f

/**
 * Cuts out the part of a photo between [corners] and straightens it, as if the photo had been taken from right in front.
 * The result is a rectangle with the part's real proportions, as well as those can be told, and neither side is longer
 * than [maxSide] pixels. For [Corners.WHOLE], the result is this very photo, whatever its size.
 */
fun Bitmap.cropped(corners: Corners, maxSide: Int): Bitmap {
    if (corners == Corners.WHOLE) return this
    val part = corners.inPixels(width, height)
    val measured = corners.proportions(width, height)
    val proportions = if (abs(measured / TV_PROPORTIONS - 1) < CLOSE_TO_TV) TV_PROPORTIONS else measured

    // As many pixels as the longer of two opposite sides has in the photo, so that no detail is lost.
    val fullWidth = max(
        max(part.side(0, 1), part.side(3, 2)),
        max(part.side(0, 3), part.side(1, 2)) * proportions
    )
    val newWidth = min(fullWidth, maxSide * min(1f, proportions)).roundToInt().coerceAtLeast(1)
    val newHeight = (newWidth / proportions).roundToInt().coerceIn(1, maxSide)

    val right = newWidth.toFloat()
    val bottom = newHeight.toFloat()
    val straighten = Matrix()
    straighten.setPolyToPoly(part, 0, floatArrayOf(0f, 0f, right, 0f, right, bottom, 0f, bottom), 0, 4)
    return createBitmap(newWidth, newHeight).also {
        Canvas(it).drawBitmap(this, straighten, Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

/** The distance between two corners, given by their numbers. */
private fun FloatArray.side(from: Int, to: Int) =
    hypot(this[2 * from] - this[2 * to], this[2 * from + 1] - this[2 * to + 1])
