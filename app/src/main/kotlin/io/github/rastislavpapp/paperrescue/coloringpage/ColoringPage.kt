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
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

/** Every image is converted at this size, so that widths and lengths in pixels mean the same for all of them. */
private const val LONG_SIDE = 1400

/** Shorter pieces of line are more likely texture than drawing, unless they stand out: a small mouth is short too. */
private const val SHORTEST_LINE = 50
private const val SHORTEST_STRONG_LINE = 12
private const val STRONG_FROM = 35f
private const val SHORTEST_BORDER = 6
private const val LONGEST_TWIG = 20

/** Lines with a weaker color change go if there are many of them close together, such as in water or bark. */
private const val WEAK_BELOW = 45

/** Lines that go on in each other after a gap of up to this many pixels become one. */
private const val WIDEST_GAP = 24.0

/** A loose end goes on to a line that is up to this many pixels ahead. */
private const val WIDEST_GAP_AHEAD = 14.0

private const val LINE_WIDTH = 3f

/**
 * Draws the borders between colors, and the drawn outlines, as thin black lines on white.
 * Dark areas get only their lines too, even pupils, so that everything can be colored.
 */
fun toColoringPage(image: Bitmap): Bitmap {
    val prepared = onWhiteBackground(resized(image))
    val width = prepared.width
    val height = prepared.height
    val pixels = IntArray(width * height)
    prepared.getPixels(pixels, 0, width, 0, 0, width, height)

    val brightness = brightnessOf(pixels, width, height)
    val found = findColorBorders(pixels, width, height)
    val outlines = findDrawnOutlines(found, brightness)
    val lines = findLines(usefulBorders(found, outlines), outlines)
    val curves = lines
        .strokes(
            LONGEST_TWIG, SHORTEST_LINE, SHORTEST_STRONG_LINE, STRONG_FROM, found.strength,
            isWeak = weakLines(found.strength, outlines)
        )
        .joined(widestGap = 0.0)
        .withoutDoubles(width, height)
        .joined(WIDEST_GAP)
        .reachingLines(WIDEST_GAP_AHEAD)
        .toCurves()

    return createBitmap(width, height).apply {
        Canvas(this).apply {
            drawColor(Color.WHITE)
            drawPath(pathOf(curves), pen())
        }
    }
}

private fun pen() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.BLACK
    style = Paint.Style.STROKE
    strokeWidth = LINE_WIDTH
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
}

private fun pathOf(strokes: List<List<Curve>>) = Path().apply {
    for (curves in strokes) {
        val start = curves.firstOrNull()?.start ?: continue
        moveTo(start.x.toFloat(), start.y.toFloat())
        for (curve in curves) {
            cubicTo(
                curve.handle1.x.toFloat(), curve.handle1.y.toFloat(),
                curve.handle2.x.toFloat(), curve.handle2.y.toFloat(),
                curve.end.x.toFloat(), curve.end.y.toFloat()
            )
        }
    }
}

private fun resized(image: Bitmap): Bitmap {
    val scale = LONG_SIDE.toDouble() / max(image.width, image.height)
    return image.scale(
        (image.width * scale).roundToInt().coerceAtLeast(1),
        (image.height * scale).roundToInt().coerceAtLeast(1)
    )
}

private fun onWhiteBackground(image: Bitmap): Bitmap {
    if (!image.hasAlpha()) return image

    val opaque = createBitmap(image.width, image.height)
    Canvas(opaque).apply {
        drawColor(Color.WHITE)
        drawBitmap(image, 0f, 0f, null)
    }
    return opaque
}

/** Without specks, and without weak borders that mostly follow a drawn outline: that one gets its own line. */
private fun usefulBorders(found: ColorBorders, outlines: Mask): Mask {
    val besideOutline = outlines.grown(4)
    return found.borders.keepBlobs { blob ->
        blob.size >= SHORTEST_BORDER &&
            (blob.any { found.strength[it] >= BORDER_STRENGTH } || blob.count { besideOutline[it] } <= blob.size / 2)
    }
}

/** Lines one pixel wide. */
private fun findLines(borders: Mask, outlines: Mask): Mask {
    // Growing an outline takes in its own two borders, so that thinning leaves one line in the middle.
    val joined = (borders or outlines.grown(2)).withHolesFilled(smallerThan = 150, beside = outlines.grown(4))
    return joined.thinned()
}

/** Picks lines where the color changes little. Never a drawn outline: in its middle, the color does not change at all. */
private fun weakLines(strength: Layer, outlines: Mask): (List<Point>) -> Boolean {
    val besideOutline = outlines.grown(3)
    return { points ->
        val pixels = points.map { it.y.toInt() * strength.width + it.x.toInt() }
        pixels.count { besideOutline[it] } <= pixels.size / 2 && pixels.map { strength[it] }.average() < WEAK_BELOW
    }
}
