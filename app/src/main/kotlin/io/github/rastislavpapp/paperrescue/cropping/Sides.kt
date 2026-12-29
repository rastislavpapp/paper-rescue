/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import kotlin.math.hypot

private const val POINTS_PER_SIDE = 40

/** The smallest share of all points, and of those on the worst side, that have to be on an edge in [Sides.score]. */
private const val LEAST_OF_ALL = 0.75f
private const val LEAST_ON_WORST_SIDE = 0.45f

/** The four lines between [corners] in [image]: top, right, bottom and left. */
internal class Sides(corners: Corners, private val image: Brightness) {

    private val sides = corners.points.indices.map { Side(corners.points[it], corners.points[(it + 1) % 4], image) }

    /**
     * Tells how well the lines follow the edges of something real. [isEdge] is asked about points along each line.
     * Returns null if it says no too often, and otherwise a number that is higher the more often it says yes. A shape
     * that only looks right on three sides fails.
     */
    fun score(isEdge: (EdgePoint) -> Boolean): Float? {
        val shares = sides.map { it.points.count(isEdge).toFloat() / POINTS_PER_SIDE }
        val worst = shares.min()
        val average = shares.average().toFloat()
        return if (worst < LEAST_ON_WORST_SIDE || average < LEAST_OF_ALL) null else average + worst
    }

    /** Calls [transform] with the points along each side. */
    fun <T> map(transform: (List<EdgePoint>) -> T): List<T> = sides.map { transform(it.points) }

    /** The corners after each side moved inwards by its own number of pixels. Null if that leaves no usable shape. */
    fun movedInwards(pixels: List<Float>): Corners? {
        val corners = sides.indices.map { i ->
            val before = (i + 3) % 4
            crossing(sides[before], pixels[before], sides[i], pixels[i]) ?: return null
        }
        return Corners(corners).takeIf { it.isUsable }
    }

    /** Where two sides cross once they are moved. Null if they are parallel. */
    private fun crossing(a: Side, aInwards: Float, b: Side, bInwards: Float): Corner? {
        val turn = a.dx * b.dy - a.dy * b.dx
        if (turn == 0f) return null
        val x = b.x(0f, bInwards) - a.x(0f, aInwards)
        val y = b.y(0f, bInwards) - a.y(0f, aInwards)
        val along = (x * b.dy - y * b.dx) / turn
        return Corner(a.x(along, aInwards) / image.width, a.y(along, aInwards) / image.height)
    }
}

/** The line from [from] to [to], with the inside of the shape on its right. */
private class Side(private val from: Corner, to: Corner, private val image: Brightness) {
    val dx = (to.x - from.x) * image.width
    val dy = (to.y - from.y) * image.height
    private val length = hypot(dx, dy)

    val points = List(POINTS_PER_SIDE) { i ->
        val along = (i + 0.5f) / POINTS_PER_SIDE
        EdgePoint { inwards -> image.at(x(along, inwards), y(along, inwards)) }
    }

    /** The place at [along], a share of the line's length, moved [inwards] by that many pixels. */
    fun x(along: Float, inwards: Float) = from.x * image.width + along * dx - inwards * dy / length
    fun y(along: Float, inwards: Float) = from.y * image.height + along * dy + inwards * dx / length
}
