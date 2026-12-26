/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import kotlin.math.max
import kotlin.math.min

/** Marks some pixels of an image, row by row: ink, a border, an outline. The rest is empty. */
internal class Mask(val width: Int, val height: Int, private val marks: BooleanArray) {

    constructor(width: Int, height: Int) : this(width, height, BooleanArray(width * height))

    val indices: IntRange get() = marks.indices

    operator fun get(i: Int): Boolean = marks[i]

    operator fun set(i: Int, marked: Boolean) {
        marks[i] = marked
    }

    fun copy() = Mask(width, height, marks.copyOf())
    fun inverted() = Mask(width, height) { !marks[it] }
    infix fun or(other: Mask) = Mask(width, height) { marks[it] || other[it] }
    infix fun and(other: Mask) = Mask(width, height) { marks[it] && other[it] }

    /** Marks everything up to about [radius] pixels away too. */
    fun grown(radius: Int): Mask {
        val grown = copy()
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (!marks[i] || isSurrounded(x, y)) continue
            for (yy in max(0, y - radius)..min(height - 1, y + radius)) {
                for (xx in max(0, x - radius)..min(width - 1, x + radius)) {
                    val dx = xx - x
                    val dy = yy - y
                    if (dx * dx + dy * dy <= radius * radius + radius) grown[yy * width + xx] = true
                }
            }
        }
        return grown
    }

    private fun isSurrounded(x: Int, y: Int): Boolean {
        val i = y * width + x
        return x > 0 && y > 0 && x < width - 1 && y < height - 1 &&
            marks[i - 1] && marks[i + 1] && marks[i - width] && marks[i + width]
    }

    /** Closes gaps narrower than about twice the [radius]. */
    fun withGapsClosed(radius: Int): Mask = grown(radius).inverted().grown(radius).inverted()

    /** Marks enclosed empty spots of fewer than [smallerThan] pixels. With [beside], only spots that touch it. */
    fun withHolesFilled(smallerThan: Int, beside: Mask? = null): Mask =
        inverted()
            .keepBlobs { hole -> hole.size >= smallerThan || (beside != null && !hole.any { beside.isNextTo(it) }) }
            .inverted()

    private fun isNextTo(i: Int): Boolean {
        val x = i % width
        return (x > 0 && marks[i - 1]) || (x < width - 1 && marks[i + 1]) ||
            (i >= width && marks[i - width]) || (i + width < marks.size && marks[i + width])
    }

    /** Keeps only the connected groups of pixels that [keep] accepts. Pixels that touch at a corner are connected. */
    inline fun keepBlobs(keep: (Blob) -> Boolean): Mask {
        val kept = copy()
        val blobs = BlobFinder(this)
        while (true) {
            val blob = blobs.next() ?: return kept
            if (!keep(blob)) blob.forEach { kept[it] = false }
        }
    }

    /** Roughly how far each marked pixel is from the nearest empty one. Outside the image, all is empty. */
    fun depth(): FloatArray {
        val depth = FloatArray(marks.size) { if (!marks[it]) 0f else if (isOnEdge(it)) 1f else 1e6f }
        // Two sweeps, each looking back at the pixels it has already passed.
        fun sweep(i: Int, back: Int) {
            val straight = min(depth[i + back], depth[i + back * width]) + 1.0
            val diagonal = min(depth[i + back * width - 1], depth[i + back * width + 1]) + 1.4
            depth[i] = min(depth[i].toDouble(), min(straight, diagonal)).toFloat()
        }
        for (y in 1 until height - 1) for (x in 1 until width - 1) sweep(y * width + x, -1)
        for (y in height - 2 downTo 1) for (x in width - 2 downTo 1) sweep(y * width + x, 1)
        return depth
    }

    private fun isOnEdge(i: Int): Boolean {
        val x = i % width
        val y = i / width
        return x == 0 || y == 0 || x == width - 1 || y == height - 1
    }
}

internal inline fun Mask(width: Int, height: Int, markedAt: (Int) -> Boolean) =
    Mask(width, height, BooleanArray(width * height) { markedAt(it) })

/** A connected group of pixels. Only valid until the next one is asked for. */
internal class Blob(private val pixels: IntArray, val size: Int) {

    inline fun forEach(action: (Int) -> Unit) {
        for (k in 0 until size) action(pixelAt(k))
    }

    inline fun any(matches: (Int) -> Boolean): Boolean {
        forEach { if (matches(it)) return true }
        return false
    }

    inline fun count(matches: (Int) -> Boolean): Int {
        var count = 0
        forEach { if (matches(it)) count++ }
        return count
    }

    fun pixelAt(k: Int): Int = pixels[k]
}

internal class BlobFinder(private val mask: Mask) {
    private val seen = BooleanArray(mask.width * mask.height)
    private val pixels = IntArray(seen.size)
    private var start = 0

    fun next(): Blob? {
        while (start < seen.size && (!mask[start] || seen[start])) start++
        if (start == seen.size) return null

        val width = mask.width
        var size = 0
        var done = 0
        seen[start] = true
        pixels[size++] = start
        while (done < size) {
            val i = pixels[done++]
            val x = i % width
            val y = i / width
            for (yy in max(0, y - 1)..min(mask.height - 1, y + 1)) {
                for (xx in max(0, x - 1)..min(width - 1, x + 1)) {
                    val near = yy * width + xx
                    if (!mask[near] || seen[near]) continue
                    seen[near] = true
                    pixels[size++] = near
                }
            }
        }
        return Blob(pixels, size)
    }
}
