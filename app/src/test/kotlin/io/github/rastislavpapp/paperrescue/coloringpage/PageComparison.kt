/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/** Lines that moved less than this many pixels count as unchanged. */
private const val ALLOWED_SHIFT = 5

/** Spots with less changed ink than this, in pixels, are not worth a look. A line is about 5 px wide. */
private const val SMALLEST_CHANGE = 70

/** A closed white area smaller than this, in pixels, is too small to color. */
private const val TINY_AREA = 340

/** A part of the page with less ink than this, in pixels, gives no useful percentage. */
private const val LEAST_INK = 2250

/** The side of the square that one spot covers. */
internal const val SPOT_SIZE = 360
private const val STEP = 30

/** A square part of the page where ink was [added] or [removed], both in pixels. */
internal class Spot(val left: Int, val top: Int, val added: Int, val removed: Int)

/** Ink that went and came, in percent of the ink that was there before. */
internal class InkChange(val lostPercent: Double, val addedPercent: Double)

/** What differs between two versions of the same page. Says nothing about which one is nicer. */
internal class PageChanges(private val before: Mask, after: Mask) {
    val added = after without before.grown(ALLOWED_SHIFT)
    val removed = before without after.grown(ALLOWED_SHIFT)

    /** The squares that hold the changes, those with the most changed ink first. */
    val spots: List<Spot> = findSpots()

    /** What changed inside [part] of the page, or null if there was too little ink to tell. */
    fun within(part: Mask): InkChange? {
        val ink = part.indices.count { part[it] && before[it] }
        if (ink < LEAST_INK) return null
        return InkChange(
            lostPercent = 100.0 * part.indices.count { part[it] && removed[it] } / ink,
            addedPercent = 100.0 * part.indices.count { part[it] && added[it] } / ink
        )
    }

    private fun findSpots(): List<Spot> {
        val width = added.width
        val height = added.height
        val columns = (width + STEP - 1) / STEP
        val rows = (height + STEP - 1) / STEP
        val addedIn = IntArray(columns * rows)
        val removedIn = IntArray(columns * rows)
        for (i in added.indices) {
            val cell = i / width / STEP * columns + i % width / STEP
            if (added[i]) addedIn[cell]++
            if (removed[i]) removedIn[cell]++
        }

        val side = SPOT_SIZE / STEP
        fun cellsFrom(column: Int, row: Int) = (row until min(rows, row + side)).flatMap { y ->
            (column until min(columns, column + side)).map { x -> y * columns + x }
        }

        val spots = mutableListOf<Spot>()
        while (true) {
            var most = 0
            var best = emptyList<Int>()
            for (row in 0..max(0, rows - side)) for (column in 0..max(0, columns - side)) {
                val cells = cellsFrom(column, row)
                val changed = cells.sumOf { addedIn[it] + removedIn[it] }
                if (changed > most) {
                    most = changed
                    best = cells
                }
            }
            if (most < SMALLEST_CHANGE) return spots

            // The square may hold a small change in its corner, so center it on what changed.
            val changedCells = best.filter { addedIn[it] + removedIn[it] > 0 }
            val centerX = (changedCells.minOf { it % columns } + changedCells.maxOf { it % columns } + 1) * STEP / 2
            val centerY = (changedCells.minOf { it / columns } + changedCells.maxOf { it / columns } + 1) * STEP / 2
            spots += Spot(
                left = (centerX - SPOT_SIZE / 2).coerceIn(0, max(0, width - SPOT_SIZE)),
                top = (centerY - SPOT_SIZE / 2).coerceIn(0, max(0, height - SPOT_SIZE)),
                added = best.sumOf { addedIn[it] },
                removed = best.sumOf { removedIn[it] }
            )
            for (cell in best) {
                addedIn[cell] = 0
                removedIn[cell] = 0
            }
        }
    }
}

/** Rough numbers about one page. They show side effects of a change, not whether the page is good. */
internal class PageNumbers(page: Mask) {
    private val lines = page.thinned().withoutStairs()

    val inkPercent = 100.0 * page.indices.count { page[it] } / (page.width * page.height)

    /** Connected drawings: a figure whose lines all touch is one. */
    val pieces = page.blobSizes().size

    /** Line ends inside the page. More of them usually means more gaps or stray lines. */
    val looseEnds = lines.indices.count { i ->
        lines[i] && lines.neighbors(i).size == 1 &&
            i % page.width in 5 until page.width - 5 && i / page.width in 5 until page.height - 5
    }

    /** Closed areas too small to color. More of them usually means clutter. */
    val tinyAreas = page.inverted().blobSizes().count { it < TINY_AREA }
}

private infix fun Mask.without(other: Mask) = this and other.inverted()

private fun Mask.blobSizes(): List<Int> {
    val blobs = BlobFinder(this)
    return generateSequence { blobs.next()?.size }.toList()
}

/** Faint lines are gray, 153 at the lightest. They count as ink too. */
internal const val LIGHTEST_INK = 192

internal fun Bitmap.ink(): Mask {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    return Mask(width, height) { pixels[it] and 0xff < LIGHTEST_INK }
}
