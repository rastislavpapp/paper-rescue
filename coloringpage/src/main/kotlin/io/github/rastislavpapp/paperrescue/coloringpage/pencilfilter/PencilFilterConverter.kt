/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.ColoringPageConverter
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionProgress
import io.github.rastislavpapp.paperrescue.coloringpage.raster.ColorImage
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Gray
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns an image into a coloring page in the way photo apps make a photo look like a pencil drawing.
 *
 * It compares each pixel with the ones around it. Where a pixel is clearly darker than they are, the page gets a black
 * or gray pixel, and elsewhere it stays white or nearly white. That draws the outlines and leaves room for coloring
 * between them.
 *
 * Done only like that, a page would be full of specks and of texture, such as the threads of a cloth. So [inkOf], which
 * decides how dark each pixel of the page becomes, also removes those.
 */
internal class PencilFilterConverter : ColoringPageConverter {

    /**
     * Every image is converted at this size, so that widths and lengths in pixels mean the same for all of them.
     * At 1400 lines are visibly jagged. More than this looks the same and takes more memory.
     */
    override val longSide: Int = 2100

    override fun convert(pixels: IntArray, width: Int, height: Int, progress: ConversionProgress): IntArray {
        require(max(width, height) == longSide) { "The longer side is not $longSide pixels: $width x $height" }
        require(pixels.size == width * height) { "${pixels.size} pixels are not $width x $height" }

        val ink = inkOf(ColorImage(pixels, width, height), progress)
        return IntArray(pixels.size) { Gray.of((255 * (1 - ink[it])).roundToInt()) }
    }
}
