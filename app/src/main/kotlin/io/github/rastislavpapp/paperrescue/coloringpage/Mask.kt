/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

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

    fun copy() = Mask(width, height, marks.copyOf())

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

internal inline fun Mask(width: Int, height: Int, markedAt: (Int) -> Boolean) =
    Mask(width, height, BooleanArray(width * height) { markedAt(it) })

/** A connected group of pixels. Only valid until the next one is asked for. */
internal class Blob(private val pixels: IntArray, val size: Int) {

    inline fun forEach(action: (Int) -> Unit) {
        for (k in 0 until size) action(pixelAt(k))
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
