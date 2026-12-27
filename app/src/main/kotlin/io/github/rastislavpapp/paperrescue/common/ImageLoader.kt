/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Size
import kotlin.math.max
import kotlin.math.roundToInt

object ImageLoader {

    /** Opens an image, ready to show or convert. Shrinks it if either side is longer than [maxSide] pixels. */
    fun load(context: Context, image: Uri, maxSide: Int): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, image)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.shrinkTo(maxSide, info.size)
            decoder.allowReadingPixels()
        }
    }

    private fun ImageDecoder.shrinkTo(maxSide: Int, size: Size) {
        val scale = maxSide.toDouble() / max(size.width, size.height)
        if (scale >= 1) return
        setTargetSize(
            (size.width * scale).roundToInt().coerceAtLeast(1),
            (size.height * scale).roundToInt().coerceAtLeast(1)
        )
    }

    /** By default Android may keep the image in graphics memory, where a conversion cannot read it. */
    private fun ImageDecoder.allowReadingPixels() {
        allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}
