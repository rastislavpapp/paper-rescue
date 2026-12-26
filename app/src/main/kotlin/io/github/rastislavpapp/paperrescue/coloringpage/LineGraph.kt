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

import kotlin.math.hypot

/** How far around a line to look for a crowd, and how much of that square weak lines have to cover. */
private const val CROWD_REACH = 40
private const val CROWDED_FROM = 0.05

/** A longer line is more likely the edge of something, such as a wing, even in a crowd. */
private const val LONGEST_IN_CROWD = 160

/** A position in the image, in pixels, or a direction. */
internal data class Point(val x: Double, val y: Double) {
    operator fun plus(other: Point) = Point(x + other.x, y + other.y)
    operator fun minus(other: Point) = Point(x - other.x, y - other.y)
    operator fun times(factor: Double) = Point(x * factor, y * factor)
    operator fun div(divisor: Double) = Point(x / divisor, y / divisor)
    operator fun unaryMinus() = Point(-x, -y)
    infix fun dot(other: Point) = x * other.x + y * other.y
    fun distanceTo(other: Point) = (this - other).length()
    fun length() = hypot(x, y)
}

/** Where lines end or meet. A line that starts and ends in the same node is in [lines] twice. */
private class Node(val position: Point) {
    val lines = mutableListOf<Line>()
}

/** The [points] from one node to another. A closed ring has no nodes. */
private class Line(var points: List<Point>, var start: Node?, var end: Node?) {
    /** Infinite once it is known not to be a twig. */
    var length = points.length()

    fun turnAround() {
        points = points.reversed()
        start = end.also { end = start }
    }
}

private fun List<Point>.length() = zipWithNext { a, b -> a.distanceTo(b) }.sum()

/** A line that can be drawn in one stroke. In a [closed] one, the last point is followed by the first. */
internal class Stroke(val points: List<Point>, val closed: Boolean)

/**
 * The strokes in a mask of lines one pixel wide, without side twigs of up to [longestTwig] pixels,
 * and without connected lines that are shorter than [shortestLine] pixels together.
 * Where the [strength] averages at least [strongFrom], [shortestStrongLine] pixels are enough.
 * With [isWeak], lines that it picks also go where they are crowded, as texture is.
 */
internal fun Mask.strokes(
    longestTwig: Int,
    shortestLine: Int,
    shortestStrongLine: Int = shortestLine,
    strongFrom: Float = 0f,
    strength: Layer? = null,
    isWeak: ((points: List<Point>) -> Boolean)? = null
): List<Stroke> =
    LineGraph(withoutStairs()).apply {
        removeTwigs(longestTwig)
        if (isWeak != null) removeCrowds(isWeak)
        removeDrawings { points, length ->
            val isStrong = strength != null && points.map { strength.near(it.x - 0.5, it.y - 0.5) }.average() >= strongFrom
            length < if (isStrong) shortestStrongLine else shortestLine
        }
    }.strokes()

/** Lines as a graph, so that removing a twig leaves one smooth line where it grew. */
private class LineGraph(private val mask: Mask) {
    private val nodes = arrayOfNulls<Node>(mask.width * mask.height)
    private val visited = BooleanArray(nodes.size)
    private val lines = linkedSetOf<Line>()

    init {
        val pixels = mask.indices.filter { mask[it] }
        for (i in pixels) if (nodes[i] == null && isNode(i)) addNode(i)
        val all = pixels.mapNotNull { nodes[it] }.distinct()
        for (i in pixels) if (nodes[i] != null) followLinesFrom(i)
        for (i in pixels) if (nodes[i] == null && !visited[i]) followRing(i)
        all.forEach { joinThrough(it) }
    }

    private fun isNode(i: Int) = mask.neighbors(i).size != 2

    private fun isFork(i: Int) = mask.neighbors(i).size > 2

    /** Fork pixels that touch are one node, in the middle of them. */
    private fun addNode(first: Int) {
        val members = mutableListOf(first)
        val seen = hashSetOf(first)
        if (isFork(first)) {
            var next = 0
            while (next < members.size) {
                for (near in mask.neighbors(members[next++])) if (isFork(near) && seen.add(near)) members += near
            }
        }
        val node = Node(members.map(::center).reduce(Point::plus) / members.size.toDouble())
        members.forEach { nodes[it] = node }
    }

    private fun followLinesFrom(first: Int) {
        val start = nodes[first]!!
        for (second in mask.neighbors(first)) {
            val neighbor = nodes[second]
            if (neighbor != null) {
                // Seen from both sides. Added once.
                if (neighbor !== start && first < second) add(Line(listOf(start.position, neighbor.position), start, neighbor))
                continue
            }
            if (visited[second]) continue

            val points = mutableListOf(start.position)
            var previous = first
            var current = second
            while (nodes[current] == null) {
                visited[current] = true
                points += center(current)
                // A pixel that is not a node has exactly two neighbors.
                val next = mask.neighbors(current).single { it != previous }
                previous = current
                current = next
            }
            val end = nodes[current]!!
            points += end.position
            add(Line(points, start, end))
        }
    }

    private fun followRing(first: Int) {
        val points = mutableListOf<Point>()
        var current: Int? = first
        while (current != null) {
            visited[current] = true
            points += center(current)
            current = mask.neighbors(current).firstOrNull { !visited[it] }
        }
        add(Line(points, null, null))
    }

    private fun add(line: Line) {
        // Thinning can leave a hole of one pixel in a fork.
        if (line.start != null && line.start === line.end && line.length < 3) return
        lines += line
        line.start?.lines?.add(line)
        line.end?.lines?.add(line)
    }

    private fun remove(line: Line) {
        lines -= line
        line.start?.lines?.remove(line)
        line.end?.lines?.remove(line)
    }

    /** Where only two line ends are left at a node, they become one line. */
    private fun joinThrough(node: Node) {
        if (node.lines.size != 2) return
        val (first, second) = node.lines
        if (first === second) {
            remove(first)
            lines += Line(first.points.dropLast(1), null, null)
            return
        }
        remove(first)
        remove(second)
        if (first.start === node) first.turnAround()
        if (second.end === node) second.turnAround()
        val joined = Line(first.points + second.points.drop(1), first.start, second.end)
        joined.length = first.length + second.length
        add(joined)
    }

    /** Removes the shortest twigs first. The lines beside each one then join, and may be too long to be twigs. */
    fun removeTwigs(longest: Int) {
        val tips = lines.flatMap { listOfNotNull(it.start, it.end) }.filter { it.lines.size == 1 }.toSet()
        // Removing a twig can leave a new loose end. The line behind it is no twig.
        lines.forEach { if (it.start !in tips && it.end !in tips) it.length = Double.POSITIVE_INFINITY }
        while (true) {
            val twig = lines
                .filter { it.length <= longest && (it.start in tips) != (it.end in tips) }
                .minByOrNull { it.length } ?: return
            val fork = if (twig.start in tips) twig.end!! else twig.start!!
            remove(twig)
            joinThrough(fork)
        }
    }

    /**
     * Removes weak lines that run among many other weak lines, such as in grass, water or bark.
     * One that is alone stays: it is more likely a chin or a fold.
     */
    fun removeCrowds(isWeak: (points: List<Point>) -> Boolean) {
        val weak = lines.filter { isWeak(it.points) }
        val drawn = Mask(mask.width, mask.height)
        for (line in weak) for (point in line.points) drawn[pixelAt(point)] = true
        val crowd = Layer(mask.width, mask.height) { if (drawn[it]) 1f else 0f }.blurred(CROWD_REACH)

        val unwanted = weak.filter { line ->
            line.points.length() <= LONGEST_IN_CROWD &&
                line.points.map { crowd[pixelAt(it)] }.average() > CROWDED_FROM
        }
        unwanted.forEach { remove(it) }
        unwanted.flatMap { listOfNotNull(it.start, it.end) }.distinct().forEach { joinThrough(it) }
    }

    /** Removes the groups of connected lines that [unwanted] picks, given all their points and their total length. */
    fun removeDrawings(unwanted: (points: List<Point>, length: Double) -> Boolean) {
        val left = lines.toMutableSet()
        while (left.isNotEmpty()) {
            val connected = mutableListOf(left.first())
            left -= connected.first()
            var next = 0
            while (next < connected.size) {
                val line = connected[next++]
                for (node in listOfNotNull(line.start, line.end)) {
                    for (other in node.lines) if (left.remove(other)) connected += other
                }
            }
            if (unwanted(connected.flatMap { it.points }, connected.sumOf { it.points.length() })) lines -= connected.toSet()
        }
    }

    fun strokes(): List<Stroke> = lines.map { Stroke(it.points, closed = it.start == null) }

    private fun pixelAt(point: Point) = point.y.toInt() * mask.width + point.x.toInt()

    private fun center(i: Int) = Point(i % mask.width + 0.5, i / mask.width + 0.5)
}
