/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * Partly ported to Kotlin from VectorCraft (https://github.com/storytold/vectorcraft),
 * Copyright (c) 2026 ArtCraft Team and the VectorCraft contributors, MIT License.
 * The full notice is in app/src/main/assets/licenses/VectorCraft-MIT.txt.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later AND MIT
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** Points on a line are this far apart while it is being smoothed. */
private const val STEP = 0.5

/**
 * How far along a line, in pixels, its bumps are evened out. More makes calmer lines, less keeps small shapes.
 * A short line gets less, down to [LEAST_SMOOTHING], which only takes away the pixel steps.
 */
private const val SMOOTHING = 8.0
private const val LEAST_SMOOTHING = 1.0
private const val SMOOTHED_SHARE = 1 / 12.0
private const val SMOOTHED_SHARE_OF_RING = 1 / 25.0

/** Corners are looked for in a line that still has its shape. */
private const val SMOOTHING_FOR_CORNERS = 2.0

/** How far smoothing may move a point, in pixels. */
private const val FARTHEST_MOVE = 4.0

/** How far a curve may be from the smoothed line it replaces. */
private const val TOLERANCE = 3.0

/** A turn this sharp, in degrees, within [CORNER_REACH] pixels on either side stays a corner. */
private const val CORNER = 60.0
private const val CORNER_REACH = 8.0

/** Below this many splits in a row a run of points is cut where it fits worst, then in half. */
private const val MOST_SPLITS = 14

/** A cubic Bézier curve. */
internal class Curve(val start: Point, val handle1: Point, val handle2: Point, val end: Point) {

    fun at(t: Double): Point {
        val s = 1 - t
        return start * (s * s * s) + handle1 * (3 * t * s * s) + handle2 * (3 * t * t * s) + end * (t * t * t)
    }
}

/** An end this close to another line, in pixels, belongs on it. */
private const val ON_LINE = 1.5

/** Over this many points, a line bends towards the one it ends on. */
private const val BEND_ONTO_LINE = 12

/**
 * Turns all strokes into curves. Smoothing moves a line away from the ends of others that sat on it,
 * so those are moved along: no gap opens, and no end sticks out on the other side.
 */
internal fun List<Stroke>.toCurves(): List<List<Curve>> {
    val curves = map { it.toCurves() }
    val lineAt = HashMap<Pair<Int, Int>, Int>()
    forEachIndexed { line, stroke ->
        val inside = if (stroke.closed) stroke.points else stroke.points.drop(1).dropLast(1)
        for (point in inside) lineAt[point.x.toInt() to point.y.toInt()] = line
    }

    fun movedEnd(line: Int, end: Point): Point? {
        val x = end.x.toInt()
        val y = end.y.toInt()
        val under = (-1..1).flatMap { dy -> (-1..1).mapNotNull { dx -> lineAt[x + dx to y + dy] } }
            .firstOrNull { it != line } ?: return null
        val smooth = curves[under].flatMap { curve ->
            val steps = curve.start.distanceTo(curve.end).toInt() + 10
            (0..steps).map { curve.at(it / steps.toDouble()) }
        }
        return smooth.minBy { it.distanceTo(end) }.takeIf { it.distanceTo(end) <= FARTHEST_MOVE + TOLERANCE + ON_LINE }
    }

    return mapIndexed { line, stroke ->
        if (stroke.closed) return@mapIndexed curves[line]
        val start = movedEnd(line, stroke.points.first())
        val end = movedEnd(line, stroke.points.last())
        if (start == null && end == null) return@mapIndexed curves[line]
        val moved = stroke.points.endingAt(end, BEND_ONTO_LINE).asReversed().endingAt(start, BEND_ONTO_LINE).asReversed()
        Stroke(moved, closed = false).toCurves()
    }
}

/** Replaces the pixel steps of a stroke with a few smooth curves, each starting where the last one ended. */
internal fun Stroke.toCurves(): List<Curve> {
    val path = (if (closed) points + points.first() else points).evenlySpaced()
    val corners = path.cornersInside(closed)

    if (closed && corners.isEmpty()) return path.smoothed(closed = true, SMOOTHING).toCurvesAround()

    // A ring starts at a corner, so that no other place in it shows a kink.
    val cuts: List<Int>
    val run: List<Point>
    if (closed) {
        val first = corners.first()
        run = path.drop(first) + path.subList(1, first + 1)
        cuts = corners.map { it - first } + (run.size - 1)
    } else {
        run = path
        cuts = listOf(0) + corners + (path.size - 1)
    }
    return cuts.distinct().zipWithNext().flatMap { (from, to) ->
        val piece = run.subList(from, to + 1).smoothed(closed = false, SMOOTHING)
        fitCurves(piece, piece.directionAtStart(), piece.asReversed().directionAtStart())
    }
}

private fun List<Point>.toCurvesAround(): List<Curve> {
    val direction = directionBetween(this[size - 2], this[1])
    return fitCurves(this, direction, -direction)
}

private fun List<Point>.evenlySpaced(): List<Point> {
    val travelled = travelled()
    val count = (travelled.last() / STEP).roundToInt().coerceAtLeast(1)
    var next = 1
    return List(count + 1) { k ->
        val target = travelled.last() * k / count
        while (next < lastIndex && travelled[next] < target) next++
        val gap = travelled[next] - travelled[next - 1]
        val share = if (gap > 0) ((target - travelled[next - 1]) / gap).coerceIn(0.0, 1.0) else 0.0
        this[next - 1] + (this[next] - this[next - 1]) * share
    }
}

/** For each point, the length of the line up to it. */
private fun List<Point>.travelled(): DoubleArray {
    val travelled = DoubleArray(size)
    for (k in 1 until size) travelled[k] = travelled[k - 1] + this[k - 1].distanceTo(this[k])
    return travelled
}

/** Where the line turns sharply, in order. In a [closed] line, the last point is the first one again. */
private fun List<Point>.cornersInside(closed: Boolean): List<Int> {
    val reach = (CORNER_REACH / STEP).roundToInt()
    val soft = smoothed(closed, SMOOTHING_FOR_CORNERS)
    val around = size - 1
    if (around <= 2 * reach) return emptyList()

    fun turnAt(i: Int): Double {
        if (!closed && (i < reach || i > around - reach)) return 0.0
        val before = soft[i.mod(around)] - soft[(i - reach).mod(around)]
        val after = (if (closed) soft[(i + reach).mod(around)] else soft[i + reach]) - soft[i.mod(around)]
        return abs(Math.toDegrees(atan2(before.x * after.y - before.y * after.x, before dot after)))
    }

    val corners = mutableListOf<Int>()
    for (i in 0 until around) {
        val turn = turnAt(i)
        val isSharpest = turn >= CORNER && turn >= turnAt(i - 1) && turn > turnAt(i + 1)
        if (isSharpest && (corners.isEmpty() || i - corners.last() > reach)) corners += i
    }
    if (closed && corners.size > 1 && corners.first() + around - corners.last() <= reach) corners.removeAt(corners.lastIndex)
    return corners
}

/**
 * Averages each point with those near it, up to about [smoothing] pixels away, the nearest counting most.
 * The ends of an open line stay in place.
 */
private fun List<Point>.smoothed(closed: Boolean, smoothing: Double): List<Point> {
    if (size < 5) return this
    val share = if (closed) SMOOTHED_SHARE_OF_RING else SMOOTHED_SHARE
    val least = min(LEAST_SMOOTHING / STEP, size / 8.0)
    val spread = min(smoothing / STEP, size * share).coerceAtLeast(least)
    val radius = ceil(3 * spread).toInt().coerceAtMost(size - 2)
    val weights = DoubleArray(radius + 1) { exp(-0.5 * (it / spread) * (it / spread)) }
    val total = weights[0] + 2 * weights.drop(1).sum()

    fun near(k: Int): Point = when {
        k in indices -> this[k]
        closed -> this[k.mod(size - 1)]
        // Past an end, the line goes on as its mirror image, which keeps its direction there.
        k < 0 -> first() * 2.0 - this[-k]
        else -> last() * 2.0 - this[2 * lastIndex - k]
    }
    return List(size) { i ->
        if (!closed && (i == 0 || i == lastIndex)) return@List this[i]
        var sum = this[i] * weights[0]
        for (k in 1..radius) sum += (near(i - k) + near(i + k)) * weights[k]
        val move = sum / total - this[i]
        this[i] + move * min(1.0, FARTHEST_MOVE / move.length().coerceAtLeast(1e-12))
    }
}

private fun List<Point>.directionAtStart() = directionBetween(first(), this[min(4, lastIndex)])

private fun directionBetween(from: Point, to: Point): Point {
    val distance = from.distanceTo(to)
    return if (distance > 1e-12) (to - from) / distance else Point(1.0, 0.0)
}

/**
 * Fits curves to [points], splitting where a curve is farthest off until all are within [TOLERANCE].
 * This is Schneider's algorithm (Graphics Gems, 1990). Both directions point into the line.
 */
private fun fitCurves(points: List<Point>, startDirection: Point, endDirection: Point, splits: Int = 0): List<Curve> {
    if (points.size < 2) return emptyList()
    if (points.size == 2) {
        val third = points[0].distanceTo(points[1]) / 3
        return listOf(Curve(points[0], points[0] + startDirection * third, points[1] + endDirection * third, points[1]))
    }

    val travelled = points.travelled()
    var positions = DoubleArray(points.size) { if (travelled.last() > 0) travelled[it] / travelled.last() else 0.0 }
    var curve = fitCurve(points, positions, startDirection, endDirection)
    var worst = farthest(curve, points, positions)
    for (attempt in 1..4) {
        val distance = curve.at(positions[worst]).distanceTo(points[worst])
        if (distance < TOLERANCE) return listOf(curve)
        if (distance > 6 * TOLERANCE) break
        positions = nearestPositions(curve, points, positions)
        curve = fitCurve(points, positions, startDirection, endDirection)
        worst = farthest(curve, points, positions)
    }
    if (curve.at(positions[worst]).distanceTo(points[worst]) < TOLERANCE) return listOf(curve)

    val split = when {
        points.size < 6 -> worst.coerceIn(1, points.size - 2)
        splits >= MOST_SPLITS -> points.size / 2
        else -> worst.coerceIn(2, points.size - 3)
    }
    val back = directionBetween(points[split + 1], points[split - 1])
    return fitCurves(points.subList(0, split + 1), startDirection, back, splits + 1) +
        fitCurves(points.subList(split, points.size), -back, endDirection, splits + 1)
}

/** The curve that is closest to all [points] together, if each belongs at its place in [positions] (0 to 1). */
private fun fitCurve(points: List<Point>, positions: DoubleArray, startDirection: Point, endDirection: Point): Curve {
    val start = points.first()
    val end = points.last()
    var c00 = 0.0
    var c01 = 0.0
    var c11 = 0.0
    var x0 = 0.0
    var x1 = 0.0
    for ((k, point) in points.withIndex()) {
        val t = positions[k]
        val s = 1 - t
        val toStart = startDirection * (3 * t * s * s)
        val toEnd = endDirection * (3 * t * t * s)
        val rest = point - (start * (s * s * s + 3 * t * s * s) + end * (3 * t * t * s + t * t * t))
        c00 += toStart dot toStart
        c01 += toStart dot toEnd
        c11 += toEnd dot toEnd
        x0 += toStart dot rest
        x1 += toEnd dot rest
    }
    val determinant = c00 * c11 - c01 * c01
    val span = start.distanceTo(end)
    var startReach = if (abs(determinant) > 1e-12) (x0 * c11 - x1 * c01) / determinant else 0.0
    var endReach = if (abs(determinant) > 1e-12) (c00 * x1 - c01 * x0) / determinant else 0.0
    if (startReach <= 1e-6 * span || endReach <= 1e-6 * span) {
        startReach = span / 3
        endReach = span / 3
    }
    return Curve(start, start + startDirection * startReach, end + endDirection * endReach, end)
}

private fun farthest(curve: Curve, points: List<Point>, positions: DoubleArray): Int =
    points.indices.maxBy { curve.at(positions[it]).distanceTo(points[it]) }

/** One step of Newton's method for each point, towards the nearest place on the curve. */
private fun nearestPositions(curve: Curve, points: List<Point>, positions: DoubleArray) = DoubleArray(points.size) { k ->
    val t = positions[k]
    val s = 1 - t
    val a = curve.handle1 - curve.start
    val b = curve.handle2 - curve.handle1
    val c = curve.end - curve.handle2
    val off = curve.at(t) - points[k]
    val speed = (a * (s * s) + b * (2 * s * t) + c * (t * t)) * 3.0
    val bend = ((b - a) * s + (c - b) * t) * 6.0
    val slope = (speed dot speed) + (off dot bend)
    if (abs(slope) > 1e-12) (t - (off dot speed) / slope).coerceIn(0.0, 1.0) else t
}
