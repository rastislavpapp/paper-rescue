/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap

/**
 * An image with white behind its transparent parts, as on paper. Without the white, black lines on a transparent
 * background would not show on the dark screen.
 */
@Composable
fun ImageOnWhite(image: Bitmap, description: String, modifier: Modifier = Modifier) {
    Image(
        bitmap = remember(image) { image.asImageBitmap() },
        contentDescription = description,
        modifier = if (image.hasAlpha()) modifier.background(Color.White) else modifier
    )
}
