/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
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
 * A place is calm if few pixels around are at least [UNEVEN] darker than their surroundings: like a plain face, unlike snow
 * or leaves. At most this share is fully calm, and from [BUSY_SHARE] on not at all.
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

/** How [dark] each pixel is compared with what lies around it, and how [calm] it is there, from 0 for busy to 1. */
internal class Darkness(val dark: Layer, val calm: Layer)

/**
 * Finds where an image could get lines, the first step of [toColoringPage]: measures how much darker each pixel is than
 * what lies around it. Red, green and blue are compared separately, and the one where it shows most counts.
 *
 * The result is evened out along lines: that keeps a line, but grain in the image, which has no direction, fades.
 * Then lines in a crowd are weakened, because they are more likely texture, such as cloth or leaves.
 */
internal fun darknessOf(pixels: IntArray, width: Int, height: Int): Darkness {
    val fine = FloatArray(pixels.size)
    val coarse = FloatArray(pixels.size)
    val slopes = Slopes(width, height)
    val tones = FloatArray(256) { (255 * (it / 255.0).pow(TONE)).toFloat() }
    for (shift in listOf(16, 8, 0)) {
        val sharp = Layer(width, height) { tones[pixels[it] shr shift and 0xff] }
        sharp.blurred(FINEST).addDarkness(FINEST, fine)
        val color = sharp.blurred(FINE)
        slopes.add(color)
        color.addDarkness(FINE, fine)
        color.blurred(sqrt(COARSE * COARSE - FINE * FINE)).addDarkness(COARSE, coarse)
    }

    val calm = calmness(Layer(width, height, fine))
    val found = Layer(width, height) { fine[it] * (1 + (CALM_GAIN - 1) * calm[it]) }
    val clearest = found.highestWithin(NEARBY)
    val dark = Layer(width, height) {
        val need = (2 - 2 * clearest[it] / CLEAR).coerceIn(0f, 1f)
        max(found[it], coarse[it] * need)
    }
    val even = dark.averagedAlongLines(slopes, calm).weakerInCrowds()
    return Darkness(even, calm)
}

/** Lines close together, such as threads or leaves, weaken each other. One that is alone stays as it is. */
internal fun Layer.weakerInCrowds(): Layer {
    val near = blurredWidely(CROWD_REACH)
    val far = blurredWidely(WIDE_CROWD_REACH)
    return Layer(width, height) {
        val around = min(near[it], WIDE_CROWD_SHARE * far[it])
        this[it] * (CROWDED / max(around, CROWDED)).pow(CROWD_LOSS)
    }
}

private fun calmness(fine: Layer): Layer {
    val unevenShare = Layer(fine.width, fine.height) { if (fine[it] > UNEVEN) 1f else 0f }.blurredWidely(CALM_REACH)
    return Layer(fine.width, fine.height) {
        ((BUSY_SHARE - unevenShare[it]) / (BUSY_SHARE - CALM_SHARE)).coerceIn(0f, 1f)
    }
}

/**
 * Averages a short way along the line, and where its direction is steady also a long way.
 * The long way only adds: small lines, such as a lip, are too short for it and would fade.
 */
private fun Layer.averagedAlongLines(slopes: Slopes, calm: Layer): Layer {
    val short = averagedAlong(slopes.directions(DIRECTION_BLUR), ALONG_LINE)
    val long = averagedAlong(slopes.directions(STEADY_DIRECTION_BLUR), ALONG_STEADY_LINE)
    val steadiness = slopes.steadiness(STEADINESS_BLUR)
    return Layer(width, height) {
        val share = ((steadiness[it] - UNSTEADY) / (STEADY - UNSTEADY)).coerceIn(0f, 1f)
        val even = short[it] + share * max(0f, long[it] - short[it])
        max(even, min(even * (1 + (STEADY_GAIN - 1) * share * calm[it]), VISIBLE))
    }
}

/** Raises [darkness] to how much darker this layer, blurred by [blur] already, is than its surroundings. */
private fun Layer.addDarkness(blur: Double, darkness: FloatArray) {
    val around = blurred(blur * sqrt(SURROUNDINGS * SURROUNDINGS - 1))
    for (i in darkness.indices) darkness[i] = max(darkness[i], around[i] - this[i])
}

/** Collects how the colors change around each pixel, to tell in which direction a line runs there. */
private class Slopes(private val width: Int, private val height: Int) {
    private val xx = FloatArray(width * height)
    private val yy = FloatArray(width * height)
    private val xy = FloatArray(width * height)

    fun add(color: Layer) = forEachRow(height) { y ->
        for (x in 0 until width) {
            val i = y * width + x
            val right = color.at(x + 1, y) - color.at(x - 1, y)
            val down = color.at(x, y + 1) - color.at(x, y - 1)
            xx[i] += right * right
            yy[i] += down * down
            xy[i] += right * down
        }
    }

    /** From 0, where the colors around a pixel change in all directions alike, to 1, where they change in one only. */
    fun steadiness(blur: Double): Layer {
        val xx = Layer(width, height, xx).blurred(blur)
        val yy = Layer(width, height, yy).blurred(blur)
        val xy = Layer(width, height, xy).blurred(blur)
        // The 1 makes areas where nearly nothing changes count as unsteady.
        return Layer(width, height) { hypot(xx[it] - yy[it], 2 * xy[it]) / (xx[it] + yy[it] + 1) }
    }

    fun directions(blur: Double): Directions {
        val xx = Layer(width, height, xx).blurred(blur)
        val yy = Layer(width, height, yy).blurred(blur)
        val xy = Layer(width, height, xy).blurred(blur)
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
}
