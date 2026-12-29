/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

/** What decides whether something counts as a TV. Both ways of looking for one use these. */
internal object TvLimits {

    /** The smallest share of the photo that a TV takes up, with or without its frame. */
    const val SMALLEST = 0.05f

    /**
     * Width divided by height of a TV, with or without its frame, or of a film shown between black bars: from old 4:3
     * TVs to wide films, with some room for error.
     */
    val PROPORTIONS = 1.2f..2.7f

    /**
     * The limits between dark and bright that are tried one after the other, from 0 to 255. Which one separates a TV
     * from its surroundings depends on how bright the room is.
     */
    val BRIGHTNESS = 16..208 step 16

    /** How much brighter one side of an edge has to be than the other, from 0 to 255. */
    const val EDGE_STEP = 12

    /** How far from an edge to look, in pixels. A TV's frame can be thin, so the darkest of these places counts for it. */
    val NEAR_EDGE = listOf(1f, 2f, 3f)
}
