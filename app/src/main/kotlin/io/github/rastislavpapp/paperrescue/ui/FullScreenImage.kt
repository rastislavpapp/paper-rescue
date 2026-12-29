/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.rastislavpapp.paperrescue.R
import net.engawapg.lib.zoomable.ZoomState
import net.engawapg.lib.zoomable.toggleScale
import net.engawapg.lib.zoomable.zoomable
import kotlin.math.max
import kotlin.math.min

/** How much a double tap enlarges an image that fits the screen. Every image can be zoomed at least this much. */
private const val DOUBLE_TAP_ZOOM = 3f

/**
 * Zooming stops when a pixel of the image takes up this many screen pixels along one side, as more would only show
 * squares. An image that has not reached [DOUBLE_TAP_ZOOM] by then can still be zoomed that far.
 */
private const val MAX_PIXEL_SIZE = 2f

/** An image alone on the whole screen, for a close look. The user can zoom and move it with their fingers. */
@Composable
fun FullScreenImage(image: Bitmap, description: String, snackbars: SnackbarHostState, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    HideSystemBars()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ZoomableImage(image, description)
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp),
            // Has to show on a white image as well as on the black around it.
            colors = IconButtonDefaults.iconButtonColors(Color.Black.copy(alpha = 0.6f), Color.White)
        ) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
        }
        SnackbarHost(
            snackbars,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
        )
    }
}

/** Starts with the whole image, as large as fits. */
@Composable
private fun ZoomableImage(image: Bitmap, description: String) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val zoom = remember(image, width, height) {
            ZoomState(maxZoom(image, width, height), Size(image.width.toFloat(), image.height.toFloat()))
        }
        Box(
            Modifier.fillMaxSize().zoomable(zoom, onDoubleTap = { zoom.toggleScale(DOUBLE_TAP_ZOOM, it) }),
            contentAlignment = Alignment.Center
        ) {
            ImageOnWhite(image, description, Modifier.aspectRatio(image.width.toFloat() / image.height))
        }
    }
}

/** How many times larger the image can get than when it just fits a screen of [width] x [height] pixels. */
private fun maxZoom(image: Bitmap, width: Int, height: Int): Float {
    val fitted = min(width.toFloat() / image.width, height.toFloat() / image.height)
    return max(DOUBLE_TAP_ZOOM, MAX_PIXEL_SIZE / fitted)
}

/** Hides the status and navigation bars for as long as this is shown. A swipe from the edge brings them back briefly. */
@Composable
private fun HideSystemBars() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
