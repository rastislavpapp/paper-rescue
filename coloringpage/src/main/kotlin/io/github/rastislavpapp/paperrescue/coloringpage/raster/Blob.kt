/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

import kotlin.math.max
import kotlin.math.min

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
