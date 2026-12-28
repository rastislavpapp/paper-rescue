/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

/**
 * What a [ColoringPageConverter] does to an image, in this order. Some steps are divided into several parts, to show how
 * far they are. These parts are called rounds, and [rounds] is their number.
 */
public enum class ConversionStep(public val rounds: Int = 1) {

    /** Looks for outlines that somebody drew: first dark ones, then light ones. */
    DRAWN_OUTLINES(rounds = 2),

    /** Looks for small dark areas to fill in, such as pupils and noses. */
    SOLID_AREAS,

    /** Compares each pixel with the ones around it: first in red, then in green, then in blue. */
    SURROUNDINGS(rounds = 3),

    /** Evens out the lines found. This takes the longest, so each tenth of the image is a round. */
    SMOOTHING(rounds = 10),

    /** Weakens lines that are close together, as they are more likely texture, such as cloth or leaves. */
    TEXTURE,

    /** Leaves out specks, and draws the lines that remain. */
    LINES
}
