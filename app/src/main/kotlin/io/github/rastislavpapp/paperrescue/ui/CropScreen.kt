/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.cropping.Corner
import io.github.rastislavpapp.paperrescue.cropping.Corners
import kotlin.math.min
import kotlin.math.roundToInt

/** Space around the photo. Android takes a swipe from the screen's edge for Back, so no corner may start there. */
private val MARGIN = 32.dp

private val HANDLE_RADIUS = 12.dp

/** How far from a corner a finger can start to drag it. */
private val REACH = 56.dp

private val MAGNIFIER_RADIUS = 64.dp
private const val MAGNIFIER_ZOOM = 3f

/**
 * Asks which part of a [photo] to use. The user drags the [corners] of the part, and each move goes to [onCorners]. [tv]
 * is the part suggested by the app, if it found a TV. [photo] is null while it is being opened.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    photo: Bitmap?,
    corners: Corners,
    tv: Corners?,
    snackbars: SnackbarHostState,
    onBack: () -> Unit,
    onCorners: (Corners) -> Unit,
    onContinue: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.crop)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            if (photo == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (maxWidth > maxHeight) {
                // A phone on its side has no room for buttons under the photo.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CornerPicker(photo, corners, onCorners, Modifier.weight(2f).fillMaxHeight())
                    Choices(corners, tv, onCorners, onContinue, Modifier.weight(1f))
                }
            } else {
                Column {
                    CornerPicker(photo, corners, onCorners, Modifier.weight(1f).fillMaxWidth())
                    Choices(corners, tv, onCorners, onContinue, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** What to do, and the buttons. The first one switches between the whole photo and the TV, if there is one. */
@Composable
private fun Choices(
    corners: Corners,
    tv: Corners?,
    onCorners: (Corners) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier
) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(if (tv == null) R.string.crop_by_hand else R.string.crop_tv_found))
        val button = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        val shape = MaterialTheme.shapes.medium
        if (corners == Corners.WHOLE && tv != null) {
            FilledTonalButton(onClick = { onCorners(tv) }, button, shape = shape) {
                Text(stringResource(R.string.only_tv))
            }
        } else {
            val cropped = corners != Corners.WHOLE
            FilledTonalButton(onClick = { onCorners(Corners.WHOLE) }, button, enabled = cropped, shape = shape) {
                Text(stringResource(R.string.whole_photo))
            }
        }
        Button(onClick = onContinue, button, shape = shape) { Text(stringResource(R.string.continue_on)) }
    }
}

/** The photo with a handle on each corner, dark outside the chosen part. */
@Composable
private fun CornerPicker(photo: Bitmap, corners: Corners, onChange: (Corners) -> Unit, modifier: Modifier) {
    val image = remember(photo) { photo.asImageBitmap() }
    val color = MaterialTheme.colorScheme.primary
    val current by rememberUpdatedState(corners)
    val change by rememberUpdatedState(onChange)
    // The number of the corner under the finger.
    var dragged by remember { mutableStateOf<Int?>(null) }
    Canvas(
        modifier.pointerInput(photo) {
            fun place() = placeOf(photo, size.toSize(), MARGIN.toPx())
            // Where the drag has taken the corner, even if that is outside the photo and the corner had to stop earlier.
            var target = Offset.Zero
            detectDragGestures(
                onDragStart = { finger ->
                    val place = place()
                    val distances = current.points.map { (place.at(it) - finger).getDistance() }
                    dragged = distances.indices.minBy(distances::get).takeIf { distances[it] < REACH.toPx() }
                    // From the corner, not from the finger, so that the corner does not jump under it.
                    dragged?.let { target = place.at(current.points[it]) }
                },
                onDragEnd = { dragged = null },
                onDragCancel = { dragged = null }
            ) { event, by ->
                val index = dragged ?: return@detectDragGestures
                event.consume()
                target += by
                val place = place()
                val new = Corner(
                    ((target.x - place.left) / place.width).coerceIn(0f, 1f),
                    ((target.y - place.top) / place.height).coerceIn(0f, 1f)
                )
                change(Corners(current.points.mapIndexed { i, point -> if (i == index) new else point }))
            }
        }
    ) {
        val place = placeOf(photo, size, MARGIN.toPx())
        drawPhoto(image, place)
        val points = corners.points.map(place::at)
        val outline = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        val outside = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(place)
            addPath(outline)
        }
        drawPath(outside, Color.Black.copy(alpha = 0.6f))
        drawPath(outline, color, style = Stroke(2.dp.toPx()))
        points.forEach {
            drawCircle(color.copy(alpha = 0.4f), HANDLE_RADIUS.toPx(), it)
            drawCircle(color, HANDLE_RADIUS.toPx(), it, style = Stroke(2.dp.toPx()))
        }
        dragged?.let { drawMagnifier(image, place, points[it], outline, color) }
    }
}

/**
 * Draws a magnifier that shows the surroundings of [point], as the finger hides them. The magnifier is at the top of the
 * screen: on the right if the point is in the left half, and on the left otherwise.
 */
private fun DrawScope.drawMagnifier(image: ImageBitmap, place: Rect, point: Offset, outline: Path, color: Color) {
    val radius = MAGNIFIER_RADIUS.toPx()
    val x = if (point.x < size.width / 2) size.width - radius - 8.dp.toPx() else radius + 8.dp.toPx()
    val middle = Offset(x, radius + 8.dp.toPx())
    val circle = Path().apply { addOval(Rect(middle, radius)) }
    clipPath(circle) {
        drawRect(Color.Black)
        withTransform({
            translate(middle.x - point.x * MAGNIFIER_ZOOM, middle.y - point.y * MAGNIFIER_ZOOM)
            scale(MAGNIFIER_ZOOM, MAGNIFIER_ZOOM, Offset.Zero)
        }) {
            drawPhoto(image, place)
            drawPath(outline, color, style = Stroke(1.dp.toPx() / MAGNIFIER_ZOOM))
        }
    }
    drawPath(circle, color, style = Stroke(2.dp.toPx()))
}

private fun DrawScope.drawPhoto(image: ImageBitmap, place: Rect) = drawImage(
    image,
    dstOffset = IntOffset(place.left.roundToInt(), place.top.roundToInt()),
    dstSize = IntSize(place.width.roundToInt(), place.height.roundToInt()),
    filterQuality = FilterQuality.Medium
)

/** Where the photo is drawn: in the middle, as large as fits. */
private fun placeOf(photo: Bitmap, space: Size, margin: Float): Rect {
    val scale = min((space.width - 2 * margin) / photo.width, (space.height - 2 * margin) / photo.height)
        .coerceAtLeast(0.01f)
    val size = Size(photo.width * scale, photo.height * scale)
    return Rect(Offset((space.width - size.width) / 2, (space.height - size.height) / 2), size)
}

private fun Rect.at(corner: Corner) = Offset(left + corner.x * width, top + corner.y * height)
