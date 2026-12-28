/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

/**
 * The direction in which a line runs through each pixel, as a step of one pixel to the right and down.
 * Neighbors run nearly alike, so [x] and [y] have one value for each square of two by two pixels.
 */
internal class Directions(val x: Layer, val y: Layer) {

    fun indexAt(column: Int, row: Int): Int = row / 2 * x.width + column / 2
}
