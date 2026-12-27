/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Outlines are looked for at this share of the size, where the numbers below were tuned. */
private const val SCALE = 2 / 3.0

/** How sharply a color changes where a border is clear, from two pixels before to two behind. */
private const val BORDER_STRENGTH = 30f

private const val WIDEST_OUTLINE = 28
private const val WEAKEST_SLOPE = BORDER_STRENGTH / 4
private const val DARKER_BY = 0.8 * BORDER_STRENGTH
private const val SHORTEST_EVEN_STRETCH = 60

/** An outline this long is surely drawn. This much of those, as a share of width and height, makes a drawing. */
private const val SURELY_DRAWN = 140
private const val MANY_OUTLINES = 0.6

/** Shorter pieces are left to the filter: a star would lose its points where the pieces of its outline end. */
private const val SHORTEST_DRAWN = 60

/**
 * Finds outlines that somebody drew, so that each can become one line instead of a border on either side.
 *
 * An outline is a strip between two borders that face each other, and it is
 * - clearly darker than both sides in one color channel, and not brighter than both sides overall
 *   (that would be a light shape, such as an arm),
 * - about as wide as the strip next to it, because a pen has an even width and a shadow does not,
 * - not much wider than the usual outline in the same image,
 * - long, so that dots stay dots.
 */
internal fun drawnOutlines(pixels: IntArray, width: Int, height: Int): DrawnOutlines {
    val channels = listOf(16, 8, 0).map { shift ->
        Layer(width, height) { (pixels[it] shr shift and 0xff).toFloat() }.blurred(0.7).scaled(SCALE).blurred(1.0)
    }
    val (red, green, blue) = channels
    val brightness = Layer(red.width, red.height) { 0.299f * red[it] + 0.587f * green[it] + 0.114f * blue[it] }
        .blurred(0.8)
    val borders = bordersIn(channels)
    val dark = darkStrips(channels, borders, brightness)
    // Light outlines are dark ones in the inverted image.
    for (layer in channels + brightness) layer.change { 255 - layer[it] }
    val light = darkStrips(channels, borders, brightness)
    return DrawnOutlines(dark.likelyDrawn() or light.likelyDrawn())
}

/**
 * Nothing, unless there is much long outline. Where nobody drew outlines, as in a 3D image, the strips found are
 * short, and often the rim of an eye or a fold.
 */
private fun Mask.likelyDrawn(): Mask {
    val middles = thinned()
    val lengths = mutableListOf<Int>()
    forEachBlob { strip -> lengths.add(strip.count { middles[it] }) }
    val long = lengths.filter { it >= SURELY_DRAWN }.sum()
    if (long < MANY_OUTLINES * (width + height)) return Mask(width, height)
    var next = 0
    return keepBlobs { lengths[next++] >= SHORTEST_DRAWN }
}

private fun darkStrips(channels: List<Layer>, borders: Mask, brightness: Layer): Mask {
    val strips = channels.map { Strips(it, borders, brightness) }
    strips.forEach { it.startWhereEven() }

    val widths = strips.flatMap { it.takenWidths() }.sorted()
    val outlines = Mask(brightness.width, brightness.height)
    if (widths.isEmpty()) return outlines

    // One drawing mostly uses one pen.
    val usual = widths[widths.size / 2]
    strips.forEach {
        it.followLines(usual)
        it.fill(outlines)
    }
    return outlines
        .withGapsClosed(min(6, (usual * 0.3).roundToInt()))
        .withHolesFilled(smallerThan = WIDEST_OUTLINE * WIDEST_OUTLINE / 4)
        .keepLongPieces()
}

/** Thin lines where the color changes more than on either side, in the color that changes the most. */
private fun bordersIn(channels: List<Layer>): Mask {
    val width = channels[0].width
    val height = channels[0].height
    val strength = FloatArray(width * height)
    // One step along the direction of the change, as a distance between pixel indices.
    val across = IntArray(width * height)
    val steps = intArrayOf(1, width + 1, width, width - 1)
    forEachInside(width, height) { i ->
        val steepest = channels.maxBy { it.steepness(i) }
        strength[i] = steepest.steepness(i)
        if (strength[i] < WEAKEST_SLOPE) return@forEachInside
        val angle = atan2(steepest.slopeY(i), steepest.slopeX(i))
        across[i] = steps[((angle / (PI / 4)).roundToInt() + 4) % 4]
    }
    val borders = Mask(width, height)
    forEachInside(width, height) { i ->
        val here = strength[i]
        borders[i] = here >= WEAKEST_SLOPE && here > strength[i - across[i]] && here >= strength[i + across[i]]
    }
    return borders
}

/** Slopes need two pixels on every side. */
private inline fun forEachInside(width: Int, height: Int, crossinline action: (Int) -> Unit) {
    forEachRow(height - 4) { y -> for (x in 2 until width - 2) action((y + 2) * width + x) }
}

private fun Mask.keepLongPieces(): Mask {
    val depth = depth()
    return keepBlobs { blob ->
        var deepest = 0f
        blob.forEach { deepest = max(deepest, depth[it]) }
        val width = 2.0 * deepest
        blob.size >= 5 * width * width
    }
}

/** The dark strips in one color [channel]. Each is known by the border pixels on both of its sides. */
private class Strips(private val channel: Layer, private val borders: Mask, private val brightness: Layer) {
    private val width = borders.width
    private val height = borders.height

    /** For a border pixel, how wide the strip is that starts there, or 0 if there is none. */
    private val widths = FloatArray(width * height)

    /** The border pixels whose strip counts as an outline. */
    private var taken = Mask(width, height)

    init {
        forEachRow(height) { y ->
            for (i in y * width until (y + 1) * width) if (borders[i]) widths[i] = measure(i)
        }
    }

    /** Walks from a border toward the darker side until it meets the opposite border. */
    private fun measure(i: Int): Float {
        if (channel.steepness(i) < WEAKEST_SLOPE) return 0f
        val walk = Walk(i)
        var distance = 1.0
        while (distance <= WIDEST_OUTLINE) {
            val at = walk.pixelAt(distance)
            if (at < 0) return 0f
            if (distance >= 3 && walk.meetsOppositeBorder(at)) {
                return if (walk.crossesDarkStrip(distance)) distance.toFloat() else 0f
            }
            distance += 0.5
        }
        return 0f
    }

    /** Takes the stretches where most of the border nearby reports about the same width. */
    fun startWhereEven() {
        val even = Mask(width, height) { widths[it] > 0 && isEvenAround(it) }
        // A few even spots by chance are not a line.
        taken = even and even.grown(2).keepBlobs { blob -> blob.count { even[it] } >= SHORTEST_EVEN_STRETCH }
    }

    private fun isEvenAround(i: Int): Boolean {
        var near = 0
        var same = 0
        forEachNear(i, 10) {
            if (borders[it]) {
                near++
                if (isSimilar(widths[it], widths[i], 0.1)) same++
            }
        }
        return same >= 0.6 * near
    }

    fun takenWidths(): List<Float> = taken.indices.filter { taken[it] }.map { widths[it] }

    /** Goes on along the lines from where they are even, as long as the width changes only slowly. */
    fun followLines(usualWidth: Float) {
        val widest = 2 * usualWidth
        val reach = max(4, (usualWidth * 0.45).roundToInt())
        val toVisit = ArrayDeque<Int>()
        for (i in taken.indices) {
            if (taken[i] && widths[i] > widest) taken[i] = false
            if (taken[i]) toVisit += i
        }
        while (toVisit.isNotEmpty()) {
            val i = toVisit.removeLast()
            forEachNear(i, reach) {
                if (!taken[it] && widths[it] > 0 && widths[it] <= widest && isSimilar(widths[it], widths[i], 0.15)) {
                    taken[it] = true
                    toVisit += it
                }
            }
        }
    }

    /** Marks everything between the two borders of each strip taken. */
    fun fill(outlines: Mask) {
        for (i in taken.indices) {
            if (!taken[i]) continue
            val walk = Walk(i)
            outlines[i] = true
            var distance = 1.0
            while (distance <= widths[i]) {
                outlines[walk.pixelAt(distance)] = true
                distance += 0.5
            }
        }
    }

    private fun isSimilar(width: Float, other: Float, tolerance: Double) =
        abs(width - other) <= 1.5 + tolerance * other

    private inline fun forEachNear(i: Int, reach: Int, action: (Int) -> Unit) {
        val x = i % width
        val y = i / width
        for (yy in max(0, y - reach)..min(height - 1, y + reach)) {
            for (xx in max(0, x - reach)..min(width - 1, x + reach)) action(yy * width + xx)
        }
    }

    /** A straight line from a border pixel, square to the border, toward the darker side. */
    private inner class Walk(from: Int) {
        private val x = from % width
        private val y = from / width
        private val dx = -channel.slopeX(from) / channel.steepness(from)
        private val dy = -channel.slopeY(from) / channel.steepness(from)

        /** The pixel [distance] away, or -1 too close to the edge of the image. */
        fun pixelAt(distance: Double): Int {
            val xx = Math.round(x + dx * distance).toInt()
            val yy = Math.round(y + dy * distance).toInt()
            return if (xx < 2 || yy < 2 || xx >= width - 2 || yy >= height - 2) -1 else yy * width + xx
        }

        /** Borders are one pixel wide, so a slanted walk could slip through. Looking next to it prevents that. */
        fun meetsOppositeBorder(i: Int) =
            isOpposite(i) || isOpposite(i - 1) || isOpposite(i + 1) || isOpposite(i - width) || isOpposite(i + width)

        private fun isOpposite(i: Int): Boolean {
            if (!borders[i]) return false
            val steepness = channel.steepness(i)
            return steepness >= WEAKEST_SLOPE &&
                (channel.slopeX(i) * dx + channel.slopeY(i) * dy) / steepness > 0.7
        }

        fun crossesDarkStrip(distance: Double): Boolean {
            val darker = min(before(channel), after(channel, distance)) - middle(channel, distance)
            val dimmer = max(before(brightness), after(brightness, distance)) - middle(brightness, distance)
            return darker > DARKER_BY && dimmer > -4
        }

        private fun before(layer: Layer) = layer.at((x - dx * 5).roundToInt(), (y - dy * 5).roundToInt())
        private fun middle(layer: Layer, distance: Double) = layer.at((x + dx * distance / 2).roundToInt(), (y + dy * distance / 2).roundToInt())
        private fun after(layer: Layer, distance: Double) =
            layer.at((x + dx * (distance + 5)).roundToInt(), (y + dy * (distance + 5)).roundToInt())
    }
}

/** How far beside an outline the filter must not draw, in pixels at [SCALE]. Its own two borders lie there. */
private const val BESIDE = 4
private const val AROUND = 8

/** How far the middle line of an outline may go on, to where other ink begins, and how far it may turn there. */
private const val LONGEST_BRIDGE = 16
private const val MOST_TURN = 0.6
private const val LOOK_BACK = 8

/** A line that is nearly a ring gets closed if the gap is at most this share of its length. */
private const val WIDEST_RING_GAP = 0.45

/** The [strips] that outlines cover, at [SCALE]. */
internal class DrawnOutlines(private val strips: Mask) {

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
    fun middles(lines: Layer): Layer {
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

        val soft = Layer(middles.width, middles.height) { if (middles[it] || bridges[it]) 1f else 0f }.blurred(1.0)
        val full = Enlarged(soft, lines.width, lines.height)
        return Layer(lines.width, lines.height) { ((full[it] - 0.2f) / 0.12f).coerceIn(0f, 1f) }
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
                if (distance >= nearest || ahead < MOST_TURN * distance) continue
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
