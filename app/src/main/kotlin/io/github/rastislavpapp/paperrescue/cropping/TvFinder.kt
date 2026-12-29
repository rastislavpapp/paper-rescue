/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

import android.graphics.Bitmap

/** How far to move the found corners towards the middle, as a share of the way there. */
private const val INWARDS = 0.02f

/**
 * Finds a TV in a photo, so that the user need not mark it by hand. The TV has to be switched on. The picture, here and
 * in the rest of this package, is what the TV shows.
 *
 * The finder looks in two ways, and takes the best result. [brightPictures] looks for the bright picture. That fails
 * where the scene is as dark as the TV's frame, so [darkFrames] looks for the frame.
 */
object TvFinder {

    /**
     * Returns the corners of the picture on the TV, or null if nothing in [photo] looks enough like a TV. The whole TV
     * has to be in the photo. This takes a moment, so call it in the background.
     */
    fun find(photo: Bitmap): Corners? =
        (brightPictures(photo) + darkFrames(photo)).maxByOrNull { it.score }?.corners?.let(::slightlySmaller)

    /** Leaves out the edge of the picture, where a sliver of the TV's frame would become a line on the coloring page. */
    private fun slightlySmaller(corners: Corners): Corners {
        val middle = Corner(
            corners.points.map { it.x }.average().toFloat(),
            corners.points.map { it.y }.average().toFloat()
        )
        return Corners(corners.points.map { it.towards(middle, INWARDS) })
    }
}
