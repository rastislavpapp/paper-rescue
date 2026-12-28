/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import io.github.rastislavpapp.paperrescue.coloringpage.raster.BlobFinder
import io.github.rastislavpapp.paperrescue.coloringpage.raster.Mask
import io.github.rastislavpapp.paperrescue.coloringpage.raster.thinned
import io.github.rastislavpapp.paperrescue.coloringpage.raster.withoutStairs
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
public const val SPOT_SIZE: Int = 360
private const val STEP = 30

/** Faint lines are gray, 153 at the lightest. They count as ink too. */
public const val LIGHTEST_INK: Int = 192

/** A coloring page to be compared with another version of it. All that counts is where it has ink. */
public class ComparedPage internal constructor(internal val ink: Mask) {
    public val width: Int = ink.width
    public val height: Int = ink.height

    /** From the colors of a page, row by row. */
    public constructor(pixels: IntArray, width: Int, height: Int) :
        this(Mask(width, height) { pixels[it] and 0xff < LIGHTEST_INK })

    public fun isInk(i: Int): Boolean = ink[i]
}

/** A square part of the page where ink was [added] or [removed], both in pixels. */
public class Spot(public val left: Int, public val top: Int, public val added: Int, public val removed: Int)

/** Ink that went and came, in percent of the ink that was there before. */
public class InkChange(public val lostPercent: Double, public val addedPercent: Double)

/** What differs between two versions of the same page. Says nothing about which one is nicer. */
public class PageChanges(before: ComparedPage, after: ComparedPage) {
    private val before = before.ink
    private val added = after.ink without before.ink.grown(ALLOWED_SHIFT)
    private val removed = before.ink without after.ink.grown(ALLOWED_SHIFT)

    public fun isAdded(i: Int): Boolean = added[i]
    public fun isRemoved(i: Int): Boolean = removed[i]

    /** The squares that hold the changes, those with the most changed ink first. */
    public val spots: List<Spot> = findSpots()

    /** What changed in the part of the page where [isInside] is true, or null if there was too little ink to tell. */
    public fun within(isInside: (Int) -> Boolean): InkChange? {
        val ink = before.indices.count { isInside(it) && before[it] }
        if (ink < LEAST_INK) return null
        return InkChange(
            lostPercent = 100.0 * before.indices.count { isInside(it) && removed[it] } / ink,
            addedPercent = 100.0 * before.indices.count { isInside(it) && added[it] } / ink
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
public class PageNumbers(page: ComparedPage) {
    private val ink = page.ink
    private val lines = ink.thinned().withoutStairs()

    public val inkPercent: Double = 100.0 * ink.indices.count { ink[it] } / (page.width * page.height)

    /** Connected drawings: a figure whose lines all touch is one. */
    public val pieces: Int = ink.blobSizes().size

    /** Line ends inside the page. More of them usually means more gaps or stray lines. */
    public val looseEnds: Int = lines.indices.count { i ->
        lines[i] && lines.neighbors(i).size == 1 &&
            i % page.width in 5 until page.width - 5 && i / page.width in 5 until page.height - 5
    }

    /** Closed areas too small to color. More of them usually means clutter. */
    public val tinyAreas: Int = ink.inverted().blobSizes().count { it < TINY_AREA }
}

private infix fun Mask.without(other: Mask) = this and other.inverted()

private fun Mask.blobSizes(): List<Int> {
    val blobs = BlobFinder(this)
    return generateSequence { blobs.next()?.size }.toList()
}
