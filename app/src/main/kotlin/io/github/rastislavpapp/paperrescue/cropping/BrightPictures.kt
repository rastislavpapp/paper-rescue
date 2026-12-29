/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Bitmap

/** The photo is shrunk so that its longer side has this many pixels. That is enough to see a TV, and fast. */
private const val LONG_SIDE = 400

/** The share of the picture that has to be bright. The rest may be dark parts of the scene. */
private const val BRIGHT_SHARE = 0.5f

/** Finds what may be the picture of a TV: bright patches with four corners, and darker right around them. */
internal fun brightPictures(photo: Bitmap): List<PossibleTv> {
    val image = Brightness.of(photo, LONG_SIDE)
    return TvLimits.BRIGHTNESS
        .flatMap { limit -> image.patches(TvLimits.SMALLEST * BRIGHT_SHARE) { it > limit } }
        .filter { it.corners.fitTv(image) && it.share >= BRIGHT_SHARE * it.corners.area }
        .mapNotNull { patch ->
            Sides(patch.corners, image).score(::isPictureEdge)?.let { PossibleTv(patch.corners, it) }
        }
}

private fun isPictureEdge(point: EdgePoint): Boolean {
    val frame = point.darkest(TvLimits.NEAR_EDGE.map { -it }) ?: return false
    val picture = point.brightness(TvLimits.NEAR_EDGE.last()) ?: return false
    return picture - frame >= TvLimits.EDGE_STEP
}
