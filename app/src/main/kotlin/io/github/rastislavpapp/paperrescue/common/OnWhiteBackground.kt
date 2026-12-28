/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap

/** The image with white in place of what is transparent, as on paper. */
internal fun Bitmap.onWhiteBackground(): Bitmap {
    if (!hasAlpha()) return this

    val opaque = createBitmap(width, height)
    Canvas(opaque).apply {
        drawColor(Color.WHITE)
        drawBitmap(this@onWhiteBackground, 0f, 0f, null)
    }
    return opaque
}
