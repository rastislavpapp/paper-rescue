/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

/** How bright a color looks to the eye, which sees green best and blue least. */
internal object Brightness {

    fun of(red: Float, green: Float, blue: Float): Float = 0.299f * red + 0.587f * green + 0.114f * blue

    fun of(red: Double, green: Double, blue: Double): Double = 0.299 * red + 0.587 * green + 0.114 * blue
}
