/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap

/** A placeholder: it does not strip the color yet. */
fun toColoringPage(image: Bitmap): Bitmap = onWhiteBackground(image)

private fun onWhiteBackground(image: Bitmap): Bitmap {
    if (!image.hasAlpha()) return image

    val coloringPage = createBitmap(image.width, image.height)
    Canvas(coloringPage).apply {
        drawColor(Color.WHITE)
        drawBitmap(image, 0f, 0f, null)
    }
    return coloringPage
}
