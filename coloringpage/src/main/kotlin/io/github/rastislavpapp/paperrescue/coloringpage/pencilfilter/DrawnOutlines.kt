/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.ConversionProgress
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Brightness
import io.github.rastislavpapp.paperrescue.coloringpage.raster.ColorImage
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Layer
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import io.github.rastislavpapp.paperrescue.coloringpage.raster.thinned
import io.github.rastislavpapp.paperrescue.coloringpage.raster.withoutStairs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Outlines are looked for at this share of the size, where the numbers below were tuned. */
private const val SCALE = 2 / 3.0

/**
 * An outline of at least [SURELY_DRAWN] pixels was surely drawn by somebody. An image counts as a drawing if all those
 * outlines together are at least [MANY_OUTLINES] times as long as its width and height together.
 */
private const val SURELY_DRAWN = 140
private const val MANY_OUTLINES = 0.6

/**
 * A shorter outline does not become one line along its middle, but keeps the lines that [darknessOf] finds. Otherwise a
 * star would lose its points, because the middle line ends before it gets there.
 */
private const val SHORTEST_DRAWN = 60

/**
 * An outline has a border on either side, where [darknessOf] finds lines too. So those lines are not drawn within
 * [BESIDE] pixels of an outline, at [SCALE]. A line that is all within [AROUND] pixels is the rest of such a border,
 * and is not drawn either.
 */
private const val BESIDE = 4
private const val AROUND = 8

/**
 * Where the middle line of an outline ends, it goes on to other ink if that is at most [LONGEST_BRIDGE] pixels away and
 * roughly straight ahead. [LEAST_AHEAD] is the cosine of the largest turn: 1 would allow no turn at all, and 0 a right
 * angle. The last [LOOK_BACK] pixels of a line tell where ahead is.
 */
private const val LONGEST_BRIDGE = 16
private const val LEAST_AHEAD = 0.6
private const val LOOK_BACK = 8

/**
 * No strip is measured narrower than [NARROWEST_STRIP], at [SCALE]. A pen that thin or thinner counts as [THIN_PEN]
 * pixels of the page. Broader ones are measured [MEASURED_SHORT] pixels of the page too narrow.
 */
private const val THIN_PEN = 4f
private const val MEASURED_SHORT = 1.2f

/** A line that is nearly a ring gets closed if the gap is at most this share of its length. */
private const val WIDEST_RING_GAP = 0.45

/**
 * Finds outlines that somebody drew, so that each can become one line instead of a border on either side.
 *
 * An outline is a strip between two borders that face each other, and it is
 * - clearly darker than both sides in one color channel, and not brighter than both sides overall
 *   (that would be a light shape, such as an arm),
 * - about as wide as the strip next to it, because a pen has an even width and a shadow does not,
 * - not much wider than the usual outline in the same image,
 * - long, so that dots stay dots.
 *
 * A light outline on a darker image is found in the same way, after inverting the colors.
 */
internal fun drawnOutlines(image: ColorImage, progress: ConversionProgress): DrawnOutlines {
    progress.onRound(ConversionStep.DRAWN_OUTLINES, 1)
    val channels = listOf(16, 8, 0).map { shift ->
        Layer(image.width, image.height) { (image[it] shr shift and 0xff).toFloat() }
            .blurred(0.7).scaled(SCALE).blurred(1.0)
    }
    val (red, green, blue) = channels
    val brightness = Layer(red.width, red.height) { Brightness.of(red[it], green[it], blue[it]) }
        .blurred(0.8)
    val borders = bordersIn(channels)
    val dark = darkStrips(channels, borders, brightness)
    progress.onRound(ConversionStep.DRAWN_OUTLINES, 2)
    // Light outlines are dark ones in the inverted image.
    for (layer in channels + brightness) layer.change { 255 - layer[it] }
    val light = darkStrips(channels, borders, brightness)
    val usual = if (dark.marked.count() >= light.marked.count()) dark.usualWidth else light.usualWidth
    return DrawnOutlines(dark.marked or light.marked, penWidth(usual))
}

/**
 * Nothing, unless there is much long outline. Where nobody drew outlines, as in a 3D image, the strips found are
 * short, and often the rim of an eye or a fold.
 */
internal fun Mask.likelyDrawn(): Mask {
    val middles = thinned()
    val lengths = mutableListOf<Int>()
    forEachBlob { strip -> lengths.add(strip.count { middles[it] }) }
    val long = lengths.filter { it >= SURELY_DRAWN }.sum()
    if (long < MANY_OUTLINES * (width + height)) return Mask(width, height)
    var next = 0
    return keepBlobs { lengths[next++] >= SHORTEST_DRAWN }
}

/** The width in pixels of the page, for a strip that was measured [stripWidth] pixels wide at [SCALE]. */
private fun penWidth(stripWidth: Float): Float =
    if (stripWidth <= NARROWEST_STRIP) THIN_PEN else (stripWidth / SCALE).toFloat() + MEASURED_SHORT

/** The [strips] that outlines cover, at [SCALE], and the [penWidth] they were drawn with, in pixels of the page. */
internal class DrawnOutlines(private val strips: Mask, val penWidth: Float) {

    /** False for a photo or a 3D image, where the [penWidth] means nothing. */
    val any: Boolean get() = strips.count() > 0

    /** Marks the outlines and their borders, in the size of the page. */
    fun near(width: Int, height: Int): Mask = within(BESIDE, width, height)

    /** Marks a little more than [near]. A line that never leaves it is what is left of a border. */
    fun around(width: Int, height: Int): Mask = within(AROUND, width, height)

    private fun within(reach: Int, width: Int, height: Int): Mask {
        val near = strips.grown(reach)
        return Mask(width, height) {
            val x = (it % width) * strips.width / width
            val y = (it / width) * strips.height / height
            near[y * strips.width + x]
        }
    }

    /** One line along the middle of each outline, which goes on to the other [lines] that begin at its ends. */
    fun middles(lines: Layer): Strokes {
        val middles = strips.thinned().withoutStairs()
        val small = lines.scaled(SCALE)
        val ink = Mask(middles.width, middles.height) { middles[it] || small[it] > 0.4f }
        val bridges = Mask(middles.width, middles.height)
        middles.forEachBlob { line ->
            val ends = mutableListOf<LineEnd>()
            line.forEach { if (middles.neighbors(it).size == 1) ends.add(middles.endAt(it)) }
            if (ends.size == 2 && ends[0].distanceTo(ends[1]) < WIDEST_RING_GAP * line.size && ends[0].bendsTo(ends[1])) {
                bridges.drawCurve(ends[0], ends[1])
            } else {
                ends.forEach { bridges.goOn(it, ink) }
            }
        }

        return Strokes(middles or bridges, SCALE.toFloat())
    }

    private fun Mask.endAt(end: Int): LineEnd {
        val own = mutableSetOf(end)
        var back = end
        repeat(LOOK_BACK) { neighbors(back).firstOrNull { own.add(it) }?.let { back = it } }
        val aheadX = (end % width - back % width).toDouble()
        val aheadY = (end / width - back / width).toDouble()
        val length = max(hypot(aheadX, aheadY), 1.0)
        return LineEnd(end % width, end / width, aheadX / length, aheadY / length, own)
    }

    /** Draws from the [end] to the nearest [ink] ahead of it. */
    private fun Mask.goOn(end: LineEnd, ink: Mask) {
        var nearest = LONGEST_BRIDGE + 1.0
        var toX = 0
        var toY = 0
        for (y in max(0, end.y - LONGEST_BRIDGE)..min(height - 1, end.y + LONGEST_BRIDGE)) {
            for (x in max(0, end.x - LONGEST_BRIDGE)..min(width - 1, end.x + LONGEST_BRIDGE)) {
                val i = y * width + x
                if (!ink[i] || i in end.own) continue
                val distance = hypot((x - end.x).toDouble(), (y - end.y).toDouble())
                val ahead = (x - end.x) * end.aheadX + (y - end.y) * end.aheadY
                if (distance >= nearest || ahead < LEAST_AHEAD * distance) continue
                nearest = distance
                toX = x
                toY = y
            }
        }
        if (nearest <= LONGEST_BRIDGE) drawCurve(end, LineEnd(toX, toY, 0.0, 0.0, emptySet()))
    }

    /** Draws a curve that leaves both ends in the direction in which their lines were going. */
    private fun Mask.drawCurve(from: LineEnd, to: LineEnd) {
        val distance = from.distanceTo(to)
        val steps = 3 * distance.roundToInt() + 1
        for (k in 0..steps) {
            val t = k.toDouble() / steps
            val u = 1 - t
            fun between(a: Int, aAhead: Double, b: Int, bAhead: Double) =
                u * u * u * a + 3 * u * u * t * (a + aAhead * distance / 3) + 3 * u * t * t * (b + bAhead * distance / 3) + t * t * t * b
            val x = between(from.x, from.aheadX, to.x, to.aheadX).roundToInt().coerceIn(0, width - 1)
            val y = between(from.y, from.aheadY, to.y, to.aheadY).roundToInt().coerceIn(0, height - 1)
            this[y * width + x] = true
        }
    }
}

/** An end of a line, the direction in which the line would go on, and the last pixels of the line. */
private class LineEnd(val x: Int, val y: Int, val aheadX: Double, val aheadY: Double, val own: Set<Int>) {

    fun distanceTo(other: LineEnd): Double = hypot((x - other.x).toDouble(), (y - other.y).toDouble())

    /** Whether both ends go toward each other, as those of an open ring do. */
    fun bendsTo(other: LineEnd): Boolean {
        val towardX = other.x - x
        val towardY = other.y - y
        return aheadX * towardX + aheadY * towardY > 0 && other.aheadX * towardX + other.aheadY * towardY < 0
    }
}
