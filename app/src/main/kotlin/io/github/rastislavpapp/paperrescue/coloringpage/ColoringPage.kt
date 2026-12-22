/*
 * Paper Rescue - turns a colored picture into a printed coloring page.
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
fun toColoringPage(picture: Bitmap): Bitmap = onWhiteBackground(picture)

private fun onWhiteBackground(picture: Bitmap): Bitmap {
    if (!picture.hasAlpha()) return picture

    val page = createBitmap(picture.width, picture.height)
    Canvas(page).apply {
        drawColor(Color.WHITE)
        drawBitmap(picture, 0f, 0f, null)
    }
    return page
}
