/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Shape

/**
 * What a dark area of an image has to be like to be filled in with black, as a pupil, a nose or an open mouth.
 *
 * These things are measured for each dark area:
 * - size: how many pixels it has.
 * - average: how bright it is, from 0 for black to 255 for white.
 * - length: how many times as long as wide it is.
 * - filled: how close to an ellipse it is. It is about 1 for an ellipse, and less for a ragged or bent area. See
 *   [Shape.filledShare].
 * - light: on what share of its rim something light begins right beside it.
 *
 * An area within the loosest limits is a [DarkSpot]. One within the strictest limits is sure, and is always filled in.
 * The others are only filled in together with a second one, because the two eyes of a face look alike and are beside
 * each other.
 *
 * The numbers come from measuring the larger dark areas in twenty images, and the eyes in two hundred.
 */
internal object SpotLimits {

    // Which pixels are dark, and which dark areas are looked at.

    /** An area is made of pixels darker than this. */
    const val DARK_BELOW = 60f

    /**
     * Around a sure spot, areas are also looked for with these darker and paler limits. The paler one is only used
     * around a pupil with a highlight.
     */
    const val DARKER_BELOW = 45f
    const val PALER_BELOW = 75f

    /**
     * A dark part narrower than twice this many pixels is a line, or connects two areas that are better judged one by
     * one. So it is not part of an area.
     */
    const val HALF_NARROWEST = 3

    /** The smallest size, and the largest one as a share of the size of the image. */
    const val SMALLEST = 20
    const val LARGEST_SHARE = 0.0035

    /**
     * A bright hole in an area is a highlight and stays white. It may have this share of the largest size that an area
     * may have.
     */
    const val HIGHLIGHT_SHARE = 0.12

    // What makes a spot sure.

    /** The average has to be below this. */
    const val AVERAGE_BELOW = 34.0

    /**
     * It has to be filled at least this much. The shape of an area of [LARGE] pixels or more can be measured more
     * exactly, so its limit is stricter. That keeps out an ear, or the gap between an arm and a body.
     */
    const val LEAST_FILLED = 0.88
    const val LARGE_LEAST_FILLED = 0.95
    const val LARGE = 700

    /** The length may be at most this. */
    const val LONGEST_FOR_ITS_WIDTH = 2.2

    /** It has to have something light on at least this share of its rim. */
    const val LIGHT_SHARE = 0.7

    /**
     * An area with an average below [BLACK_BELOW] is hardly ever a shadow. If it is also filled at least
     * [BLACK_FILLED], it is sure with less light around it: [EASIER_LIGHT_SHARE] is enough.
     */
    const val BLACK_BELOW = 10.0
    const val BLACK_FILLED = 0.95

    // Looser limits, for a spot that is not sure by itself.

    /** The average. The second one is for an area found with [PALER_BELOW]. */
    const val EASIER_AVERAGE_BELOW = 50.0
    const val PALER_AVERAGE_BELOW = 60.0

    /** How much it has to be filled. The second one is for areas of [LARGE] pixels or more. */
    const val EASIER_FILLED = 0.8
    const val EASIER_LARGE_FILLED = 0.88

    /** The length. Cartoon eyes are often tall, so an upright spot may be longer. */
    const val EASIER_LENGTH = 2.6
    const val UPRIGHT_LENGTH = 3.0

    /** On what share of the rim there has to be something light. */
    const val EASIER_LIGHT_SHARE = 0.4

    // A pupil with a highlight at its rim. The highlight cuts a piece out of the pupil, so the shape includes it.

    /** The smallest size of the dark part. */
    const val SHINY_SMALLEST = 150

    /**
     * A pixel brighter than this is part of the highlight, and at least this share of the pupil has to be so bright.
     */
    const val HIGHLIGHT_ABOVE = 180f
    const val HIGHLIGHT_BRIGHT_LEAST = 0.003

    /**
     * All that is not dark in the pupil, the highlight and its soft edge, has to be between these shares of the pupil.
     */
    const val HIGHLIGHT_LEAST = 0.04
    const val HIGHLIGHT_MOST = 0.2

    /**
     * The piece that a highlight cuts out of a pupil is filled in for measuring the shape, if it is narrower than about
     * twice this share of the radius of the pupil.
     */
    const val HIGHLIGHT_REACH = 0.6

    /** How many times as long as wide a highlight may be. A longer one is a gap. */
    const val HIGHLIGHT_LENGTH = 3.2

    /**
     * How far below the middle of the pupil a highlight may be, as a share of the radius. Light mostly comes from
     * above.
     */
    const val HIGHLIGHT_LOWEST = 0.25

    /** Such a pupil is sure if its average is below this, and at least [LIGHT_SHARE] of its rim is light. */
    const val SHINY_AVERAGE_BELOW = 40.0

    /**
     * It has to be filled at least [SHINY_FILLED], or [SHINY_DARK_FILLED] if its average is below [SHINY_DARK_BELOW].
     */
    const val SHINY_FILLED = 0.92
    const val SHINY_DARK_BELOW = 20.0
    const val SHINY_DARK_FILLED = 0.8

    // Two spots that are sure together, because they are nearly equal.

    /** What each of them needs: size, average and how much it is filled. */
    const val TWIN_SMALLEST = 150
    const val TWIN_AVERAGE_BELOW = 37.0
    const val TWIN_FILLED = 0.94

    /**
     * The length, for spots of [LARGE] pixels or more. For smaller ones it is [LONGEST_FOR_ITS_WIDTH], or
     * [UPRIGHT_LENGTH] if the spot is upright and what lies around it is brighter than [WHITE_ABOVE].
     */
    const val LARGE_TWIN_LENGTH = 2.3

    /** How different they may be, by [DarkSpot.differenceTo]. */
    const val MOST_TWIN_DIFFERENCE = 1.6

    // A sure spot and its partner, the second eye of the face.

    /**
     * The distance between them may be at most [PAIR_DISTANCE] times the width of the larger one. A width below
     * [LEAST_WIDTH] pixels counts as [LEAST_WIDTH].
     */
    const val PAIR_DISTANCE = 8
    const val LEAST_WIDTH = 16.0

    /** The distance has to be more than this many times their two radii together, so that they do not touch. */
    const val NEAREST_RADII = 1.3

    /** One may be up to this many times as large as the other. */
    const val MOST_SIZE_DIFFERENCE = 4.0

    /**
     * How different they may be, by [DarkSpot.differenceTo]. The second one is for the partner of a spot that is
     * clearly an eye.
     */
    const val MOST_DIFFERENCE = 3.6
    const val MOST_DIFFERENCE_TO_EYE = 4.4

    /**
     * A spot is clearly an eye if it has a highlight, or if more than [WHITE_SHARE] of its rim is light and the average
     * color there is brighter than [WHITE_ABOVE], as the white of an eye is.
     */
    const val WHITE_ABOVE = 190.0
    const val WHITE_SHARE = 0.95

    // The closer look around a sure spot, to find a partner that has run together with something else.

    /** A smaller spot is black from its lines alone, so it is not worth a closer look. */
    const val WORTH_A_LOOK = 150

    /**
     * A partner may be larger than [LARGEST_SHARE] allows, up to this many times the size of the sure spot. The second
     * one is for two pupils with a highlight.
     */
    const val LARGER_PARTNER = 1.5
    const val LARGER_SHINY_PARTNER = 4.0

    /** A bright hole up to this share of the size of the sure spot is filled before looking, as it is a highlight. */
    const val HOLE_SHARE = 0.2
}
