/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.util.Size

/** What one print job prints: [images] in this order, one on each page. [name] is what Android calls the job. */
class DocumentToPrint(val name: String, val images: List<ImageToPrint>)

/**
 * One image of a [DocumentToPrint]. [size] is in pixels, as the image is seen, and decides which way the paper starts.
 *
 * [read] returns the content of an image file. It is called in the background, again each time the image is needed, so
 * that the images of a large document are never in memory together.
 */
class ImageToPrint(val name: String, val size: Size, val read: () -> ByteArray) {
    val isWide: Boolean get() = size.width > size.height
}
