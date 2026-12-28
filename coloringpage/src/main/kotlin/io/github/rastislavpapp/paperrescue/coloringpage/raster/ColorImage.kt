/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

/**
 * The colors of an image, one number for each pixel, row by row. The lowest byte of a number is blue, the next one
 * green and the third one red.
 */
internal class ColorImage(private val pixels: IntArray, val width: Int, val height: Int) {

    operator fun get(i: Int): Int = pixels[i]
}
