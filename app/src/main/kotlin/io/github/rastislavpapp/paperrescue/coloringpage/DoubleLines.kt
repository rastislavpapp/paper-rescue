/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Two lines closer than this, in pixels, leave no room for a pencil between them. */
private const val TOO_CLOSE = 9

/** Lines have to run side by side for this many points. Where they only meet or cross, both stay. */
private const val SHORTEST_DOUBLE = 20

/** A stretch between two doubled ones counts as doubled too, up to this many points. */
private const val LONGEST_BREAK = 10

/** A shorter rest of a line that was mostly doubled goes too. */
private const val SHORTEST_REST = 15
private const val SHORTEST_REST_AT_END = 25

/** A ring of up to this many points always stays: it is more likely a pupil or a button. */
private const val SMALL_RING = 120

/** Over this many points, a rest bends towards the line that replaces its other part. */
private const val BEND = 20

/** How well two directions have to agree, as the cosine of the angle between them: about 25 degrees. */
private const val PARALLEL = 0.9

/** How many points to look back and ahead for the direction of a line. */
private const val DIRECTION_REACH = 5

/**
 * Where two lines run side by side, only the longer one stays: both are sides of one soft edge or thin shadow.
 * The two sides of a single line, such as around a thin leaf, both stay, and so do small rings.
 */
internal fun List<Stroke>.withoutDoubles(width: Int, height: Int): List<Stroke> {
    val kept = KeptLines(width, height)
    return sortedByDescending { it.points.size }.flatMap { stroke ->
        stroke.withoutStretchesBeside(kept).onEach { kept.add(it) }
    }
}

private fun Stroke.withoutStretchesBeside(kept: KeptLines): List<Stroke> {
    if (closed && points.size <= SMALL_RING) return listOf(this)

    val beside = points.indices.map { kept.lineBeside(points[it], directionAt(it)) }
    val doubled = longStretches(beside.map { it != null })
    if (doubled.none { it }) return listOf(this)

    // A ring starts inside a doubled stretch, so that no rest of it is cut in two.
    val first = if (closed) doubled.indexOf(true) else 0
    val order = points.indices.map { (it + first) % points.size }

    val rests = mutableListOf<List<Point>>()
    var from = 0
    while (from < order.size) {
        var to = from
        while (to < order.size && doubled[order[to]] == doubled[order[from]]) to++
        // With only one side on the line that replaces the rest, a short piece would stick out of it like a twig.
        val isTwig = !closed && (from == 0 || to == order.size)
        if (!doubled[order[from]] && to - from >= if (isTwig) SHORTEST_REST_AT_END else SHORTEST_REST) {
            // The line that goes on in its place. A ring ends where it started.
            val before = if (from > 0) beside[order[from - 1]] else null
            val after = if (to < order.size) beside[order[to]] else if (closed) beside[order[0]] else null
            rests += order.subList(from, to).map { points[it] }.endingAt(after, BEND).asReversed().endingAt(before, BEND).asReversed()
        }
        from = to
    }
    return rests.map { Stroke(it, closed = false) }
}

/** Bends the end of a line to [target], within its last [over] points, so that no gap opens there. */
internal fun List<Point>.endingAt(target: Point?, over: Int): List<Point> {
    if (target == null) return this
    val move = target - last()
    val bend = min(over, size)
    return mapIndexed { i, point ->
        val share = (i - (size - bend) + 1).coerceAtLeast(0) / bend.toDouble()
        point + move * (share * share * (3 - 2 * share))
    }
}

private fun Stroke.directionAt(i: Int): Point {
    val from = if (closed) points[(i - DIRECTION_REACH).mod(points.size)] else points[max(0, i - DIRECTION_REACH)]
    val to = if (closed) points[(i + DIRECTION_REACH) % points.size] else points[min(points.lastIndex, i + DIRECTION_REACH)]
    return (to - from) / from.distanceTo(to).coerceAtLeast(1e-12)
}

/** Closes short breaks between marked stretches, then drops the stretches that are still short. */
private fun longStretches(marks: List<Boolean>): List<Boolean> {
    val joined = marks.withRunsFlipped(of = false) { from, to -> from > 0 && to < marks.size && to - from <= LONGEST_BREAK }
    return joined.withRunsFlipped(of = true) { from, to -> to - from < min(SHORTEST_DOUBLE, marks.size * 3 / 4) }
}

private fun List<Boolean>.withRunsFlipped(of: Boolean, unwanted: (from: Int, to: Int) -> Boolean): List<Boolean> {
    val result = toMutableList()
    var from = 0
    while (from < size) {
        var to = from
        while (to < size && this[to] == this[from]) to++
        if (this[from] == of && unwanted(from, to)) for (k in from until to) result[k] = !of
        from = to
    }
    return result
}

/** The points of all lines kept so far, by pixel. */
private class KeptLines(private val width: Int, private val height: Int) {
    private val points = arrayOfNulls<Point>(width * height)
    private val directions = arrayOfNulls<Point>(width * height)

    fun add(stroke: Stroke) {
        for ((i, point) in stroke.points.withIndex()) {
            val pixel = point.y.toInt() * width + point.x.toInt()
            points[pixel] = point
            directions[pixel] = stroke.directionAt(i)
        }
    }

    /** The nearest point of a kept line that runs beside [point] in the same or the opposite [direction]. */
    fun lineBeside(point: Point, direction: Point): Point? {
        var nearest: Point? = null
        var distance = TOO_CLOSE.toDouble()
        for (y in max(0, point.y.toInt() - TOO_CLOSE)..min(height - 1, point.y.toInt() + TOO_CLOSE)) {
            for (x in max(0, point.x.toInt() - TOO_CLOSE)..min(width - 1, point.x.toInt() + TOO_CLOSE)) {
                val other = points[y * width + x] ?: continue
                val away = other.distanceTo(point)
                if (away > distance || abs(directions[y * width + x]!! dot direction) < PARALLEL) continue
                // Beside, not ahead: a line that goes on where this one ends is no double.
                if (abs((other - point) dot direction) > away / 2) continue
                nearest = other
                distance = away
            }
        }
        return nearest
    }
}
