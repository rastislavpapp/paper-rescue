/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min

/** Line ends closer than this, in pixels, sit in the same fork. */
private const val TOUCHING = 1.5

/** How many points back from its end the direction of a line is taken. */
private const val END_REACH = 14

/** How sharply a line may turn where it is joined, in degrees: at a fork, and across a gap. */
private const val MOST_TURN_AT_FORK = 45.0
private const val MOST_TURN_ACROSS_GAP = 35.0

/** A piece with fewer points has no clear direction, so nothing is joined to it across a gap. */
private const val SHORTEST_TO_BRIDGE = 10

/** What a turn of one degree counts for, in pixels of gap, when an end could go on in several lines. */
private const val COST_OF_DEGREE = 0.3

/** One of the two ends of a line. Its [direction] points out of the line. */
private class LineEnd(val line: Int, val atStart: Boolean, val position: Point, val direction: Point)

private class Joint(val a: LineEnd, val b: LineEnd, val cost: Double)

/**
 * Makes one line of those that clearly go on in each other: through a fork, and across a gap of up to [widestGap] pixels.
 * A line drawn in one go is also smoothed in one go, so that it shows no kink where it was cut.
 */
internal fun List<Stroke>.joined(widestGap: Double): List<Stroke> {
    val ends = flatMapIndexed { line, stroke -> stroke.ends(line) }
    val occupied = Occupied(this)
    val joints = ends.flatMapIndexed { i, a -> ends.drop(i + 1).mapNotNull { b -> jointOf(a, b, widestGap, occupied) } }

    // The clearest joints first. Every end is used once.
    val partners = HashMap<LineEnd, LineEnd>()
    for (joint in joints.sortedBy { it.cost }) {
        if (joint.a in partners || joint.b in partners) continue
        partners[joint.a] = joint.b
        partners[joint.b] = joint.a
    }
    return chained(ends, partners)
}

/**
 * Draws loose ends on until they meet the line ahead of them, if that is at most [widestGap] pixels away.
 * This closes areas, so that there is something to color.
 */
internal fun List<Stroke>.reachingLines(widestGap: Double): List<Stroke> {
    val occupied = Occupied(this)
    return mapIndexed { line, stroke ->
        val met = stroke.ends(line).associate { it.atStart to occupied.firstMetBy(it, widestGap) }
        val points = listOfNotNull(met[true]) + stroke.points + listOfNotNull(met[false])
        Stroke(points, stroke.closed)
    }
}

private fun Stroke.ends(line: Int): List<LineEnd> {
    if (closed || points.size < 2) return emptyList()
    return listOf(true, false).map { atStart ->
        val outward = if (atStart) points.asReversed() else points
        val from = outward[max(0, outward.lastIndex - END_REACH)]
        LineEnd(line, atStart, outward.last(), (outward.last() - from).normalized())
    }
}

private fun List<Stroke>.jointOf(a: LineEnd, b: LineEnd, widestGap: Double, occupied: Occupied): Joint? {
    val gap = a.position.distanceTo(b.position)
    if (gap > max(widestGap, TOUCHING)) return null
    val turn = degreesBetween(a.direction, -b.direction)
    if (gap <= TOUCHING) return if (turn <= MOST_TURN_AT_FORK) Joint(a, b, turn * COST_OF_DEGREE) else null

    if (min(this[a.line].points.size, this[b.line].points.size) < SHORTEST_TO_BRIDGE) return null
    // The gap itself has to follow both lines too, or two lines side by side would be joined.
    val across = (b.position - a.position) / gap
    val sharpest = maxOf(turn, degreesBetween(a.direction, across), degreesBetween(-b.direction, across))
    if (sharpest > MOST_TURN_ACROSS_GAP || occupied.between(a, b)) return null
    return Joint(a, b, gap + sharpest * COST_OF_DEGREE)
}

/** Follows the joints from line to line. What comes back to where it started is a ring. */
private fun List<Stroke>.chained(ends: List<LineEnd>, partners: Map<LineEnd, LineEnd>): List<Stroke> {
    val endsOf = ends.groupBy { it.line }
    val used = BooleanArray(size)
    val result = mutableListOf<Stroke>()

    fun follow(first: LineEnd) {
        val points = mutableListOf<Point>()
        var from: LineEnd? = first
        while (from != null && !used[from.line]) {
            used[from.line] = true
            val next = this[from.line].points.let { if (from!!.atStart) it else it.asReversed() }
            val meets = points.isNotEmpty() && points.last().distanceTo(next.first()) < 0.01
            points += if (meets) next.drop(1) else next
            from = partners[endsOf.getValue(from.line).first { it !== from }]
        }
        val closed = from != null
        if (closed && points.size > 2 && points.first().distanceTo(points.last()) < 0.01) points.removeAt(points.lastIndex)
        result += Stroke(points, closed)
    }

    for (end in ends) if (end !in partners && !used[end.line]) follow(end)
    for (end in ends) if (!used[end.line]) follow(end)
    return result + filterIndexed { line, _ -> !used[line] }
}

private fun degreesBetween(a: Point, b: Point) = acos((a dot b).coerceIn(-1.0, 1.0)) * 180 / PI

private fun Point.normalized() = this / length().coerceAtLeast(1e-12)

/** Which line runs through each pixel, to see whether another one is in the way of a joint. */
private class Occupied(lines: List<Stroke>) {
    private val lineAt = HashMap<Pair<Int, Int>, MutableSet<Int>>()

    init {
        lines.forEachIndexed { line, stroke ->
            for (point in stroke.points) lineAt.getOrPut(pixelOf(point)) { mutableSetOf() } += line
        }
    }

    /** Also true if one of the ends sits on another line: that line hides what comes after it. */
    fun between(a: LineEnd, b: LineEnd): Boolean {
        val steps = a.position.distanceTo(b.position).toInt() + 1
        return (0..steps).any { step ->
            val (x, y) = pixelOf(a.position + (b.position - a.position) * (step / steps.toDouble()))
            (-1..1).any { dy -> (-1..1).any { dx -> lineAt[x + dx to y + dy].orEmpty().any { it != a.line && it != b.line } } }
        }
    }

    /** Where [end] would meet another line if it went straight on. Null if it already sits on one, or meets none. */
    fun firstMetBy(end: LineEnd, widestGap: Double): Point? {
        if (othersNear(end.position, end.line)) return null
        var distance = 1.0
        while (distance <= widestGap) {
            val at = end.position + end.direction * distance
            if (othersNear(at, end.line)) return at
            distance += 0.5
        }
        return null
    }

    private fun othersNear(at: Point, line: Int): Boolean {
        val (x, y) = pixelOf(at)
        return (-1..1).any { dy -> (-1..1).any { dx -> lineAt[x + dx to y + dy].orEmpty().any { it != line } } }
    }

    private fun pixelOf(point: Point) = point.x.toInt() to point.y.toInt()
}
