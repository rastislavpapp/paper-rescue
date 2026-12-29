/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Bitmap

/** The photo is shrunk so that its longer side has this many pixels. In a smaller one, a thin frame would vanish. */
private const val LONG_SIDE = 1000

/** The smallest share of the photo that a frame takes up. */
private const val SMALLEST_FRAME = 0.001f

/** How far outside the frame to look at the wall, in pixels. */
private const val TO_WALL = 4f

/** The thickest frame, in pixels. */
private const val THICKEST_FRAME = 30

/** The picture begins where more than this share of the points along a side are brighter than the frame. */
private const val PICTURE_SHARE = 0.25f

/** How much brighter than the frame the picture has to be at those points, from 0 to 255. */
private const val PICTURE_STEP = 2 * TvLimits.EDGE_STEP

/** What is at least this bright, from 0 to 255, shines. More than [SHINING_SHARE] of a TV's picture does. */
private const val SHINING = 90
private const val SHINING_SHARE = 0.1f

/** How many places to look at from left to right, and as many from top to bottom, to see whether something shines. */
private const val PLACES_ACROSS = 40

/**
 * Finds what may be the frame of a TV: dark outlines with four corners, on a lighter wall and with something bright
 * inside. The result is the picture inside the frame.
 */
internal fun darkFrames(photo: Bitmap): List<PossibleTv> {
    val image = Brightness.of(photo, LONG_SIDE)
    return TvLimits.BRIGHTNESS
        .flatMap { limit -> image.patches(SMALLEST_FRAME) { it <= limit } }
        .filter { it.corners.fitTv(image) }
        .mapNotNull { patch ->
            val sides = Sides(patch.corners, image)
            val score = sides.score(::isFrameEdge)
            if (score == null || !patch.corners.shine(image)) return@mapNotNull null
            pictureInside(sides)?.let { PossibleTv(it, score) }
        }
}

private fun isFrameEdge(point: EdgePoint): Boolean {
    val wall = point.brightness(-TO_WALL) ?: return false
    val frame = point.darkest(TvLimits.NEAR_EDGE) ?: return false
    return wall - frame >= TvLimits.EDGE_STEP
}

/** Whether something between the corners shines, unlike in a black cupboard or a TV that is off. */
private fun Corners.shine(image: Brightness): Boolean {
    val (topLeft, topRight, bottomRight, bottomLeft) = points
    var shining = 0
    for (row in 1..PLACES_ACROSS) for (column in 1..PLACES_ACROSS) {
        val down = row / (PLACES_ACROSS + 1f)
        val across = column / (PLACES_ACROSS + 1f)
        val place = topLeft.towards(topRight, across).towards(bottomLeft.towards(bottomRight, across), down)
        val brightness = image.at(place.x * image.width, place.y * image.height) ?: 0
        if (brightness >= SHINING) shining++
    }
    return shining > SHINING_SHARE * PLACES_ACROSS * PLACES_ACROSS
}

/**
 * The corners of the picture, given the outer [sides] of the frame. Along a side where the scene is as dark as the frame,
 * nobody can tell where the picture begins. There the frame is taken to be as thick as its thickest other side. Null if
 * that is so on more than two sides, or if no usable shape is left inside the frame.
 */
private fun pictureInside(sides: Sides): Corners? {
    val thicknesses = sides.map(::frameThickness)
    val known = thicknesses.filterNotNull()
    if (known.size < 2) return null
    return sides.movedInwards(thicknesses.map { it ?: known.max() })
}

/** How many pixels inwards from the outer edge of the frame the picture begins. Null if it is too dark to tell. */
private fun frameThickness(points: List<EdgePoint>): Float? {
    val frame = points.map { it.darkest(TvLimits.NEAR_EDGE) }
    // In steps of half a pixel.
    return (1..2 * THICKEST_FRAME).map { it / 2f }.firstOrNull { inwards ->
        val bright = points.indices.count { i ->
            val brightness = points[i].brightness(inwards + 1) ?: 0
            brightness - (frame[i] ?: brightness) >= PICTURE_STEP
        }
        bright > PICTURE_SHARE * points.size
    }
}
