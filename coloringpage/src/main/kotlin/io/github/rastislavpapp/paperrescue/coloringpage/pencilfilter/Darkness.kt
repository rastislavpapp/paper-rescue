/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.ConversionProgress
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep
import io.github.rastislavpapp.paperrescue.coloringpage.raster.BellCurve
import io.github.rastislavpapp.paperrescue.coloringpage.raster.ColorImage
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Directions
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Enlarged
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.forEachRow
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Below 1, differences between dark colors count more, and between light ones less. */
private const val TONE = 0.7

/** Each pixel, blurred this much, is compared with its surroundings, blurred [SURROUNDINGS] times as much. */
private const val FINE = 1.05
private const val SURROUNDINGS = 1.8

/** The same for the smallest details, such as an eyelid close to a pupil, which would run together otherwise. */
private const val FINEST = 0.675

/** The same for soft and broad borders, as in an enlarged image, which hardly show in the fine comparison. */
private const val COARSE = 2.25

/** The coarse comparison draws thicker lines, so it only counts where the fine one finds less than this nearby. */
private const val CLEAR = 8f
private const val NEARBY = 5

/**
 * Tells calm places, such as a plain face, from busy ones, such as snow or leaves. A pixel is uneven if it is more than
 * [UNEVEN] darker than its surroundings. Where at most [CALM_SHARE] of the pixels around are uneven, the place is fully
 * calm. From [BUSY_SHARE] on it is not calm at all, and in between it is partly calm.
 */
private const val UNEVEN = 1.5f
private const val CALM_SHARE = 0.15f
private const val BUSY_SHARE = 0.35f
private const val CALM_REACH = 22.5

/** In calm places fine lines count this many times as much. There is little noise that could grow with them. */
private const val CALM_GAIN = 2f

/** Lines count less where the average darkness this far around is above [CROWDED]. A higher loss clears more. */
private const val CROWD_REACH = 21.0
private const val WIDE_CROWD_REACH = 60.0
private const val WIDE_CROWD_SHARE = 1.5f
private const val CROWDED = 2f
private const val CROWD_LOSS = 0.8f

/** How far around a pixel, and then how far along the line, its direction and darkness are evened out. */
private const val DIRECTION_BLUR = 2.25
private const val ALONG_LINE = 3.75

/** The same where lines run steadily. That closes gaps in long outlines, but would smear eyes and corners. */
private const val STEADY_DIRECTION_BLUR = 4.5
private const val ALONG_STEADY_LINE = 16.5

/** How far around a pixel its steadiness is measured. The long way starts to count at [UNSTEADY], fully at [STEADY]. */
private const val STEADINESS_BLUR = 9.0
private const val UNSTEADY = 0.7f
private const val STEADY = 0.95f

/**
 * In calm places a faint steady line counts up to this many times as much: it is more likely a house than noise.
 * But not beyond [VISIBLE], so that it stays gray, and lines that show anyway do not get thicker.
 */
private const val STEADY_GAIN = 2f
private const val VISIBLE = 4f

/**
 * How [dark] each pixel is compared with what lies around it, and how [calm] it is there. The [shading] is made from
 * the darkness before lines in a crowd are weakened, so it still shows textures that the lines leave out.
 */
internal class Darkness(val dark: Layer, val calm: Calmness, val shading: Shading)

/** The same before the lines are evened out, so it is too early for shading. */
private class RawDarkness(val dark: Layer, val calm: Calmness)

/** How calm it is around each pixel, from 0 for busy to 1. */
internal class Calmness(private val unevenShare: Enlarged) {

    operator fun get(i: Int): Float = ((BUSY_SHARE - unevenShare[i]) / (BUSY_SHARE - CALM_SHARE)).coerceIn(0f, 1f)
}

/**
 * Measures how much darker each pixel of an image is than what lies around it. [inkOf] draws lines where that is
 * enough. Red, green and blue are compared separately, and the one that shows the greatest difference counts.
 *
 * The result is evened out along lines: that keeps a line, but grain in the image, which has no direction, fades.
 * Then lines in a crowd are weakened, because they are more likely texture, such as cloth or leaves.
 *
 * Each layer is several megabytes, and an app gets little memory. So the steps are functions of their own: what one of
 * them no longer needs is gone before the next begins.
 */
internal fun darknessOf(image: ColorImage, progress: ConversionProgress): Darkness {
    val slopes = Slopes(image.width, image.height)
    val measured = comparedWithSurroundings(image, slopes, progress)
    val rounds = RowRounds(ConversionStep.SMOOTHING, image.height, progress)
    val even = measured.dark.averagedAlongLines(slopes, measured.calm, rounds)
    progress.onPreview(previewOf(even))
    progress.onRound(ConversionStep.TEXTURE, 1)
    val shading = shadingOf(even)
    return Darkness(even.weakerInCrowds(), measured.calm, shading)
}

/** Also collects the [slopes] on the way. */
private fun comparedWithSurroundings(image: ColorImage, slopes: Slopes, progress: ConversionProgress): RawDarkness {
    val width = image.width
    val height = image.height
    val fine = Layer(width, height, FloatArray(width * height))
    val coarse = Layer(width, height, FloatArray(width * height))
    val tones = FloatArray(256) { (255 * (it / 255.0).pow(TONE)).toFloat() }
    listOf(16, 8, 0).forEachIndexed { index, shift ->
        progress.onRound(ConversionStep.SURROUNDINGS, index + 1)
        val color = Layer(width, height) { tones[image[it] shr shift and 0xff] }
        color.blur(FINEST)
        color.addDarkness(FINEST, fine)

        // Starts over from the sharp color. Reading it again takes less memory than keeping it.
        color.change { tones[image[it] shr shift and 0xff] }
        color.blur(FINE)
        slopes.add(color)
        color.addDarkness(FINE, fine)
        color.blur(sqrt(COARSE * COARSE - FINE * FINE))
        color.addDarkness(COARSE, coarse)
        progress.onPreview(previewOf(fine))
    }

    val calm = calmness(fine)
    fine.change { fine[it] * (1 + (CALM_GAIN - 1) * calm[it]) }
    val clearest = fine.highestWithin(NEARBY)
    fine.change {
        val need = (2 - 2 * clearest[it] / CLEAR).coerceIn(0f, 1f)
        max(fine[it], coarse[it] * need)
    }
    return RawDarkness(fine, calm)
}

/** Lines close together, such as threads or leaves, weaken each other. One that is alone stays as it is. */
internal fun Layer.weakerInCrowds(): Layer {
    val near = blurredWidely(CROWD_REACH)
    val far = blurredWidely(WIDE_CROWD_REACH)
    return Layer(width, height) {
        val around = min(near[it], WIDE_CROWD_SHARE * far[it])
        if (around <= CROWDED) this[it] else this[it] * (CROWDED / around).pow(CROWD_LOSS)
    }
}

private fun calmness(fine: Layer) =
    Calmness(Layer(fine.width, fine.height) { if (fine[it] > UNEVEN) 1f else 0f }.blurredWidely(CALM_REACH))

/**
 * Averages a short way along the line, and where its direction is steady also a long way.
 * The long way only adds: small lines, such as a lip, are too short for it and would fade.
 */
private fun Layer.averagedAlongLines(slopes: Slopes, calm: Calmness, rounds: RowRounds): Layer {
    val directions = slopes.directions(DIRECTION_BLUR)
    val steadyDirections = slopes.directions(STEADY_DIRECTION_BLUR)
    val steadiness = slopes.steadiness(STEADINESS_BLUR)
    val shortWay = BellCurve.weights(ALONG_LINE, reach = ceil(2 * ALONG_LINE).toInt())
    val longWay = BellCurve.weights(ALONG_STEADY_LINE, reach = ceil(2 * ALONG_STEADY_LINE).toInt())
    val even = Layer(width, height, FloatArray(width * height))
    forEachRow(height) { y ->
        for (i in y * width until (y + 1) * width) {
            val short = averageAlong(directions, i, shortWay)
            val share = ((steadiness[i] - UNSTEADY) / (STEADY - UNSTEADY)).coerceIn(0f, 1f)
            // The long way takes most of the time, and most pixels do not need it.
            even[i] = if (share == 0f) {
                short
            } else {
                val both = short + share * max(0f, averageAlong(steadyDirections, i, longWay) - short)
                max(both, min(both * (1 + (STEADY_GAIN - 1) * share * calm[i]), VISIBLE))
            }
        }
        rounds.rowDone()
    }
    return even
}

/** Raises [darkness] to how much darker this layer, blurred by [blur] already, is than its surroundings. */
private fun Layer.addDarkness(blur: Double, darkness: Layer) {
    forEachBlurredRow(blur * sqrt(SURROUNDINGS * SURROUNDINGS - 1)) { y, around ->
        for (x in 0 until width) {
            val i = y * width + x
            darkness[i] = max(darkness[i], around[x] - this[i])
        }
    }
}

/**
 * Collects how the colors change around each pixel, to tell in which direction a line runs there. That is always blurred
 * before use, so one value for each square of two by two pixels is enough, and takes a quarter of the time and memory.
 */
private class Slopes(private val fullWidth: Int, private val fullHeight: Int) {
    private val width = (fullWidth + 1) / 2
    private val height = (fullHeight + 1) / 2
    private val xx = FloatArray(width * height)
    private val yy = FloatArray(width * height)
    private val xy = FloatArray(width * height)

    fun add(color: Layer) = forEachRow(height) { row ->
        for (y in 2 * row..min(2 * row + 1, fullHeight - 1)) {
            for (x in 0 until fullWidth) {
                val i = row * width + x / 2
                val right = color.at(x + 1, y) - color.at(x - 1, y)
                val down = color.at(x, y + 1) - color.at(x, y - 1)
                xx[i] += right * right / 4
                yy[i] += down * down / 4
                xy[i] += right * down / 4
            }
        }
    }

    /** From 0, where the colors around a pixel change in all directions alike, to 1, where they change in one only. */
    fun steadiness(blur: Double): Enlarged {
        val xx = blurred(xx, blur)
        val yy = blurred(yy, blur)
        val xy = blurred(xy, blur)
        val steadiness = Layer(width, height) {
            val difference = xx[it] - yy[it]
            // The 1 makes areas where nearly nothing changes count as unsteady.
            sqrt(difference * difference + 4 * xy[it] * xy[it]) / (xx[it] + yy[it] + 1)
        }
        return Enlarged(steadiness, fullWidth, fullHeight)
    }

    fun directions(blur: Double): Directions {
        val xx = blurred(xx, blur)
        val yy = blurred(yy, blur)
        val xy = blurred(xy, blur)
        val alongX = FloatArray(width * height)
        val alongY = FloatArray(width * height)
        forEachRow(height) { y ->
            for (i in y * width until (y + 1) * width) {
                // The angle in which the colors change most. The line runs across it.
                val across = atan2(2 * xy[i], xx[i] - yy[i]) / 2
                alongX[i] = -sin(across)
                alongY[i] = cos(across)
            }
        }
        return Directions(Layer(width, height, alongX), Layer(width, height, alongY))
    }

    /** The [blur] is in pixels of the full size. */
    private fun blurred(values: FloatArray, blur: Double) = Layer(width, height, values).blurred(blur / 2)
}
