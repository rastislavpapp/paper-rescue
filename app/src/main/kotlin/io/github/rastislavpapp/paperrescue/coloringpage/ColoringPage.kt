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

private const val LINE_WIDTH = 3f

/** Draws the borders between colors, and the drawn outlines, as thin black lines on white. */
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
        .map { it.toCurves() }
    val solid = joinedTo(lines, findSolidAreas(brightness, found.borders))

    for (i in pixels.indices) pixels[i] = if (solid[i]) Color.BLACK else Color.WHITE
    return createBitmap(width, height).apply {
        setPixels(pixels, 0, width, 0, 0, width, height)
        Canvas(this).drawPath(pathOf(curves), pen())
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

/** Makes the [solid] areas reach the [lines] around them, so that no white shows between. */
private fun joinedTo(lines: Mask, solid: Mask): Mask =
    smoothed(solid or lines.grown(1)) and solid.grown(2)

private fun smoothed(ink: Mask): Mask {
    val soft = Layer(ink.width, ink.height) { if (ink[it]) 1f else 0f }.blurred(1).blurred(1)
    return Mask(ink.width, ink.height) { soft[it] > 0.45f }
}
