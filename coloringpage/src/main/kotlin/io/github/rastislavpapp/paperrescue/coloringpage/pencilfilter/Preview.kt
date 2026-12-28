/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.ConversionPreview
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Gray
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.forEachRow
import kotlin.math.max
import kotlin.math.min

/** Each pixel of a preview stands for a square of this many by this many pixels. */
private const val SHRINK = 3

/**
 * Draws how much darker each pixel is than its surroundings, as [darkness] says: the more, the darker the preview, up
 * to black at [FULLY_BLACK]. Each of its pixels shows the highest darkness in its square, because an average would make
 * thin lines fade.
 */
internal fun previewOf(darkness: Layer): ConversionPreview {
    val width = (darkness.width + SHRINK - 1) / SHRINK
    val height = (darkness.height + SHRINK - 1) / SHRINK
    val pixels = IntArray(width * height)
    forEachRow(height) { y ->
        for (x in 0 until width) {
            val gray = (255 * (1 - (darkness.highestInSquare(x, y) / FULLY_BLACK).coerceIn(0f, 1f))).toInt()
            pixels[y * width + x] = Gray.of(gray)
        }
    }
    return ConversionPreview(pixels, width, height)
}

private fun Layer.highestInSquare(x: Int, y: Int): Float {
    var highest = 0f
    for (yy in y * SHRINK until min(height, (y + 1) * SHRINK)) {
        for (xx in x * SHRINK until min(width, (x + 1) * SHRINK)) highest = max(highest, this[yy * width + xx])
    }
    return highest
}
