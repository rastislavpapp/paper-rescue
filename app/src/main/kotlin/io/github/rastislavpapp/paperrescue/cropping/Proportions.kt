/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Matrix
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The focal length of a phone's main camera, as a share of the photo's longer side. The larger it is, the narrower the
 * view that fills the photo. Phones differ little in it, but it is wrong for a photo taken with zoom.
 */
private const val FOCAL_LENGTH = 0.72f

/**
 * Tells the real proportions, width divided by height, of a flat rectangle that has these corners in a photo of the
 * given size. A TV seen from the side looks narrower than it is, and this makes up for that.
 *
 * The slant of the sides shows how far the rectangle is turned away from the camera, and so how much it is shortened.
 * The math is from "Whiteboard scanning and image enhancement" by Zhang and He, 2007. They also work out the focal
 * length from the corners, but from many angles that is impossible, so here it is [FOCAL_LENGTH].
 */
internal fun Corners.proportions(photoWidth: Int, photoHeight: Int): Float {
    val seen = inPixels(photoWidth, photoHeight)
    // The math needs the middle of the photo at 0, 0.
    for (i in seen.indices) seen[i] -= (if (i % 2 == 0) photoWidth else photoHeight) / 2f
    val fromSquare = Matrix()
    fromSquare.setPolyToPoly(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), 0, seen, 0, 4)
    val m = FloatArray(9).also(fromSquare::getValues)
    val focalLength = FOCAL_LENGTH * max(photoWidth, photoHeight)
    val width = length(m[Matrix.MSCALE_X], m[Matrix.MSKEW_Y], m[Matrix.MPERSP_0] * focalLength)
    val height = length(m[Matrix.MSKEW_X], m[Matrix.MSCALE_Y], m[Matrix.MPERSP_1] * focalLength)
    return width / height
}

private fun length(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)
