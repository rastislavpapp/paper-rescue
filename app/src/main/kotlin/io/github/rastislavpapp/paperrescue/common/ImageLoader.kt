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

    /** The most pixels worth loading along the longer side of an image. More would not show on paper. */
    const val A4_LONG_SIDE_AT_300_DPI = 3508

    /** Opens an image, ready to show or convert. Shrinks it if either side is longer than [maxSide] pixels. */
    fun load(context: Context, image: Uri, maxSide: Int): Bitmap =
        load(ImageDecoder.createSource(context.contentResolver, image), maxSide)

    /** The same for the content of an image file. */
    fun load(image: ByteArray, maxSide: Int): Bitmap = load(ImageDecoder.createSource(image), maxSide)

    private fun load(source: ImageDecoder.Source, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.shrinkTo(maxSide, info.size)
            decoder.allowReadingPixels()
        }

    /**
     * The size of an image in pixels, as [load] would open it at full size. Reads only the start of the file, so it is
     * fast, but does not notice damage further on. Throws an exception if the file cannot be opened or is no image.
     */
    fun sizeOf(context: Context, image: Uri): Size =
        sizeOf(ImageDecoder.createSource(context.contentResolver, image))

    /** The same for the content of an image file. */
    fun sizeOf(image: ByteArray): Size = sizeOf(ImageDecoder.createSource(image))

    private fun sizeOf(source: ImageDecoder.Source): Size {
        try {
            ImageDecoder.decodeBitmap(source) { _, info, _ ->
                throw SizeKnown(info.size)
            }
        } catch (e: SizeKnown) {
            return e.size
        }
        error("Decoded an image without telling its size")
    }

    /** Stops the decoder once it has read the size, before it unpacks the image. */
    private class SizeKnown(val size: Size) : RuntimeException()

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
