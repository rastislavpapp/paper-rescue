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

/** Marks some pixels of an image, row by row: ink or a line. The rest is empty. */
internal class Mask(val width: Int, val height: Int, private val marks: BooleanArray) {

    constructor(width: Int, height: Int) : this(width, height, BooleanArray(width * height))

    val indices: IntRange get() = marks.indices

    operator fun get(i: Int): Boolean = marks[i]

    operator fun set(i: Int, marked: Boolean) {
        marks[i] = marked
    }

    /** Outside the image, nothing is marked. */
    fun at(x: Int, y: Int): Boolean = x in 0 until width && y in 0 until height && marks[y * width + x]

    fun copy() = Mask(width, height, marks.copyOf())
    fun inverted() = Mask(width, height) { !marks[it] }
    infix fun or(other: Mask) = Mask(width, height) { marks[it] || other[it] }
    infix fun and(other: Mask) = Mask(width, height) { marks[it] && other[it] }

    /** Marks everything up to about [radius] pixels away too. */
    fun grown(radius: Int): Mask {
        val grown = marks.copyOf()
        // How far the circle around a pixel reaches to each side, in each row above or below the pixel.
        val sideways = IntArray(radius + 1) { dy ->
            (radius downTo 0).first { dx -> dx * dx + dy * dy <= radius * radius + radius }
        }
        for (y in 0 until height) for (x in 0 until width) {
            if (!marks[y * width + x] || isSurrounded(x, y)) continue
            for (yy in max(0, y - radius)..min(height - 1, y + radius)) {
                val reach = sideways[abs(yy - y)]
                grown.fill(true, yy * width + max(0, x - reach), yy * width + min(width - 1, x + reach) + 1)
            }
        }
        return Mask(width, height, grown)
    }

    /** Closes gaps narrower than about twice the [radius]. */
    fun withGapsClosed(radius: Int): Mask = grown(radius).inverted().grown(radius).inverted()

    /**
     * Marks enclosed empty spots of fewer than [smallerThan] pixels.
     *
     * Follows an empty spot only until it is that large. Anything empty that touches it later belongs to it too. Most of
     * an image is one large empty spot, and following it to the end would take much longer.
     */
    fun withHolesFilled(smallerThan: Int): Mask {
        val filled = copy()
        val open = Mask(width, height)
        val reached = IntArray(max(smallerThan, 0) + 9)
        for (start in marks.indices) {
            if (filled[start] || open[start]) continue
            var size = 0
            var done = 0
            reached[size++] = start
            filled[start] = true
            var isOpen = size >= smallerThan
            while (done < size && !isOpen) {
                forEachNeighbor(reached[done++]) { near ->
                    if (open[near]) isOpen = true
                    if (!open[near] && !filled[near]) {
                        filled[near] = true
                        reached[size++] = near
                    }
                }
                if (size >= smallerThan) isOpen = true
            }
            if (isOpen) {
                for (k in 0 until size) {
                    filled[reached[k]] = false
                    open[reached[k]] = true
                }
            }
        }
        return filled
    }

    /** Those that touch only at a corner too. */
    private inline fun forEachNeighbor(i: Int, action: (Int) -> Unit) {
        val x = i % width
        val y = i / width
        for (yy in max(0, y - 1)..min(height - 1, y + 1)) {
            for (xx in max(0, x - 1)..min(width - 1, x + 1)) {
                val near = yy * width + xx
                if (near != i) action(near)
            }
        }
    }

    /** Roughly how far each marked pixel is from the nearest empty one. */
    fun depth(): FloatArray {
        val depth = FloatArray(marks.size) { if (marks[it]) 1e6f else 0f }
        // Two sweeps, each looking back at the pixels it has already passed.
        fun sweep(i: Int, back: Int) {
            val straight = min(depth[i + back], depth[i + back * width]) + 1f
            val diagonal = min(depth[i + back * width - 1], depth[i + back * width + 1]) + 1.4f
            depth[i] = min(depth[i], min(straight, diagonal))
        }
        for (y in 1 until height - 1) for (x in 1 until width - 1) sweep(y * width + x, -1)
        for (y in height - 2 downTo 1) for (x in width - 2 downTo 1) sweep(y * width + x, 1)
        return depth
    }

    private fun isSurrounded(x: Int, y: Int): Boolean {
        val i = y * width + x
        return x > 0 && y > 0 && x < width - 1 && y < height - 1 &&
            marks[i - 1] && marks[i + 1] && marks[i - width] && marks[i + width]
    }

    inline fun forEachBlob(action: (Blob) -> Unit) {
        val blobs = BlobFinder(this)
        while (true) action(blobs.next() ?: return)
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
}

/** Asks for the marks on several processor cores at once, so [markedAt] must not change anything. */
internal inline fun Mask(width: Int, height: Int, crossinline markedAt: (Int) -> Boolean): Mask {
    val marks = BooleanArray(width * height)
    forEachRow(height) { y -> for (i in y * width until (y + 1) * width) marks[i] = markedAt(i) }
    return Mask(width, height, marks)
}

/** A connected group of pixels. Only valid until the next one is asked for. */
internal class Blob(private val pixels: IntArray, val size: Int) {

    inline fun forEach(action: (Int) -> Unit) {
        for (k in 0 until size) action(pixelAt(k))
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

    /** Grows as needed: most groups are small, and room for all pixels would take several megabytes. */
    private var room = IntArray(1024)
    private var start = 0

    fun next(): Blob? {
        while (start < seen.size && (!mask[start] || seen[start])) start++
        if (start == seen.size) return null

        val width = mask.width
        var pixels = room
        var size = 0
        var done = 0
        seen[start] = true
        pixels[size++] = start
        while (done < size) {
            // Each pixel adds up to eight more.
            if (size + 8 > pixels.size) pixels = pixels.copyOf(min(2 * pixels.size, seen.size + 8))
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
        room = pixels
        return Blob(pixels, size)
    }
}
