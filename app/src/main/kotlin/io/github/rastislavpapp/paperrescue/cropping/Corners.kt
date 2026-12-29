/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

/** A point in a photo, as shares of its width and height: 0, 0 is the top left corner and 1, 1 the bottom right one. */
data class Corner(val x: Float, val y: Float) {

    /** The place that lies [share] of the way from here to [other]. */
    fun towards(other: Corner, share: Float) = Corner(x + (other.x - x) * share, y + (other.y - y) * share)
}

/**
 * The four corners of the part of a photo to use: top left, top right, bottom right and bottom left. Something flat and
 * rectangular, such as a TV, has slanted sides in a photo taken from an angle, so the part need not be a rectangle.
 */
data class Corners(val points: List<Corner>) {

    init {
        require(points.size == 4) { "Not four corners: $points" }
    }

    /**
     * False if the sides cross, a corner points inwards, or a corner is so flat or so close to another that there are
     * hardly four corners. Such a part cannot be straightened.
     */
    val isUsable: Boolean
        get() = points.indices.all { i ->
            val a = points[i]
            val b = points[(i + 1) % 4]
            val c = points[(i + 2) % 4]
            // Above zero if the way from a through b to c turns right, as at every corner of a proper shape.
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > SMALLEST_TURN
        }

    /** The share of the photo that lies between the corners. */
    val area: Float
        get() = points.indices.map {
            val a = points[it]
            val b = points[(it + 1) % 4]
            a.x * b.y - b.x * a.y
        }.sum() / 2

    /** The x and y of each corner in turn, in pixels of a photo of this size. */
    fun inPixels(width: Int, height: Int): FloatArray =
        points.flatMap { listOf(it.x * width, it.y * height) }.toFloatArray()

    companion object {
        /** Twice the area of the triangle that a corner forms with its two neighbors, as a share of the photo. */
        private const val SMALLEST_TURN = 0.001f

        /** The whole photo. */
        val WHOLE = Corners(listOf(Corner(0f, 0f), Corner(1f, 0f), Corner(1f, 1f), Corner(0f, 1f)))
    }
}
