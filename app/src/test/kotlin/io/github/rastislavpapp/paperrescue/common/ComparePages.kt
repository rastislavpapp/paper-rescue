/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.rastislavpapp.paperrescue.coloringpage.ComparedPage
import io.github.rastislavpapp.paperrescue.coloringpage.InkChange
import io.github.rastislavpapp.paperrescue.coloringpage.PageChanges
import io.github.rastislavpapp.paperrescue.coloringpage.PageNumbers
import io.github.rastislavpapp.paperrescue.coloringpage.SPOT_SIZE
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val CELL = 180
private const val LABEL = 18
private const val GAP = 6
private const val COLUMNS = 4
private const val ROWS = 3
private const val MOST_SHEETS = 4

/** More would not fit in the memory of a test run. */
private const val CONVERTED_AT_ONCE = 4

/**
 * Not a test, but a tool that needs Android's drawing classes. `scripts/compare-pages` runs it;
 * in a normal test run it is skipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37]) // Once is enough. The other tests run on every version in robolectric.properties.
class ComparePages {

    private class Compared(val name: String, val original: Bitmap, val overlay: Bitmap, val changes: PageChanges)

    /** For each image with figure boxes, what changed on the figures and in the background. */
    private val scores = mutableListOf<Pair<InkChange?, InkChange?>>()
    private val figures: Map<String, List<List<Double>>> by lazy {
        folder("PAGES_FIGURES")!!.takeIf { it.exists() }?.readLines().orEmpty()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split(" ") }
            .groupBy({ it[0] }, { box -> box.drop(1).map { it.toDouble() / 100 } })
    }

    @Test
    fun run() {
        val originals = folder("PAGES_ORIGINALS")
        assumeTrue("Only runs from scripts/compare-pages", originals != null)
        val before = folder("PAGES_BEFORE")!!
        val after = folder("PAGES_AFTER")!!
        val report = folder("PAGES_REPORT")!!
        val images = originals!!.listFiles()!!.filter { it.isFile }.sorted()

        if (System.getenv("PAGES_CONVERT") == "yes") convertAll(images, after)

        val text = StringBuilder("image: before -> after; only what changed\n")
        val unchanged = mutableListOf<String>()
        val withoutPageBefore = mutableListOf<File>()
        val compared = images.mapNotNull { file ->
            val name = file.nameWithoutExtension
            val old = File(before, "$name.png")
            val new = File(after, "$name.png")
            if (!old.exists() || !new.exists()) {
                text.append("$name: no page to compare with\n")
                if (new.exists()) withoutPageBefore += file
                return@mapNotNull null
            }
            compare(name, file, old, new, text).also { if (it == null) unchanged += name }
        }
        if (scores.isNotEmpty()) {
            text.append("average: ${describe(average(scores.map { it.first }), average(scores.map { it.second }))}\n")
        }
        val onlyPale = compared.filter { it.changes.spots.isEmpty() }
        if (onlyPale.isNotEmpty()) {
            text.append("same lines, but paler parts changed: ${onlyPale.joinToString { it.name }}\n")
        }
        if (unchanged.isNotEmpty()) text.append("unchanged: ${unchanged.joinToString()}\n")

        text.append(drawSheets(compared, report))
        for (page in compared) save(page.overlay, File(report, "overlay/${page.name}.png"))
        File(report, "index.html").writeText(html(compared, images, withoutPageBefore, before, after, report))
        File(report, "report.txt").writeText(text.toString())
    }

    private fun convertAll(images: List<File>, into: File) {
        // The first image loads Robolectric's native code, which has to happen on the thread of the test.
        images.firstOrNull()?.let { convert(it, into) }
        val loader = Thread.currentThread().contextClassLoader
        val pool = Executors.newFixedThreadPool(CONVERTED_AT_ONCE) { work ->
            Thread(work).apply { contextClassLoader = loader }
        }
        try {
            pool.invokeAll(images.drop(1).map { Callable { convert(it, into) } }).forEach { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    private fun convert(image: File, into: File) {
        val page = toColoringPage(BitmapFactory.decodeFile(image.path))
        save(page, File(into, "${image.nameWithoutExtension}.png"))
    }

    /** Null if both pages are the same, or cannot be compared. */
    private fun compare(name: String, original: File, old: File, new: File, text: StringBuilder): Compared? {
        val oldPage = BitmapFactory.decodeFile(old.path)
        val newPage = BitmapFactory.decodeFile(new.path)
        val before = page(oldPage)
        val after = page(newPage)
        if (before.width != after.width || before.height != after.height) {
            text.append("$name: the page size changed, cannot compare\n")
            return null
        }
        val changes = PageChanges(before, after)
        val score = figures[name]?.let { boxes ->
            val isOnFigure = { i: Int ->
                val x = (i % before.width).toDouble() / before.width
                val y = (i / before.width).toDouble() / before.height
                boxes.any { (left, top, right, bottom) -> x in left..right && y in top..bottom }
            }
            changes.within(isOnFigure) to changes.within { !isOnFigure(it) }
        }
        if (score != null) scores += score
        val image by lazy { BitmapFactory.decodeFile(original.path).scale(before.width, before.height) }
        if (changes.spots.isEmpty()) {
            val isSame = pixelsOf(oldPage).contentEquals(pixelsOf(newPage))
            return if (isSame) null else Compared(name, image, overlay(after, changes), changes)
        }

        val was = PageNumbers(before)
        val now = PageNumbers(after)
        text.append(
            String.format(
                Locale.ROOT,
                "%s: ink %.1f%% -> %.1f%%, pieces %d -> %d, loose ends %d -> %d, tiny areas %d -> %d, %d spots\n",
                name, was.inkPercent, now.inkPercent, was.pieces, now.pieces,
                was.looseEnds, now.looseEnds, was.tinyAreas, now.tinyAreas, changes.spots.size
            )
        )
        if (score != null) text.append("  ${describe(score.first, score.second)}\n")
        return Compared(name, image, overlay(after, changes), changes)
    }

    private fun average(changes: List<InkChange?>): InkChange? =
        changes.filterNotNull().takeIf { it.isNotEmpty() }?.let { known ->
            InkChange(known.map { it.lostPercent }.average(), known.map { it.addedPercent }.average())
        }

    private fun describe(figures: InkChange?, background: InkChange?): String {
        fun part(change: InkChange?) = if (change == null) "no lines" else
            String.format(Locale.ROOT, "-%.1f%% +%.1f%%", change.lostPercent, change.addedPercent)
        return "on figures ${part(figures)}, background ${part(background)}"
    }

    /** Kept lines gray, new ones green, lost ones red. */
    private fun overlay(after: ComparedPage, changes: PageChanges): Bitmap {
        val pixels = IntArray(after.width * after.height) {
            when {
                changes.isAdded(it) -> Color.rgb(0, 150, 0)
                changes.isRemoved(it) -> Color.rgb(230, 0, 0)
                after.isInk(it) -> Color.GRAY
                else -> Color.WHITE
            }
        }
        return createBitmap(after.width, after.height).apply {
            setPixels(pixels, 0, after.width, 0, 0, after.width, after.height)
        }
    }

    /** Every image gets a turn before any image gets its next spot, so that the first sheet shows all kinds of changes. */
    private fun drawSheets(compared: List<Compared>, report: File): String {
        val turns = compared.flatMap { page -> page.changes.spots.mapIndexed { turn, spot -> Triple(turn, page, spot) } }
            .sortedWith(compareBy({ it.first }, { -(it.third.added + it.third.removed) }))
        val perSheet = COLUMNS * ROWS
        val text = StringBuilder()
        turns.take(perSheet * MOST_SHEETS).chunked(perSheet).forEachIndexed { number, cells ->
            val rows = (cells.size + COLUMNS - 1) / COLUMNS
            val sheet = createBitmap(COLUMNS * (2 * CELL + GAP), rows * (CELL + LABEL + GAP))
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)
            text.append("sheet-${number + 1}.png:\n")
            cells.forEachIndexed { k, (_, page, spot) ->
                val id = number * perSheet + k + 1
                val x = k % COLUMNS * (2 * CELL + GAP)
                val y = k / COLUMNS * (CELL + LABEL + GAP)
                canvas.drawText("$id ${page.name}", x + 2f, y + 14f, labelPaint)
                val part = Rect(spot.left, spot.top, spot.left + SPOT_SIZE, spot.top + SPOT_SIZE)
                val top = y + LABEL
                canvas.drawBitmap(page.original, part, Rect(x, top, x + CELL, top + CELL), smooth)
                canvas.drawBitmap(page.overlay, part, Rect(x + CELL, top, x + 2 * CELL, top + CELL), smooth)
                text.append("  $id ${page.name} at ${spot.left},${spot.top}: +${spot.added} -${spot.removed}\n")
            }
            save(sheet, File(report, "sheet-${number + 1}.png"))
        }
        val left = turns.size - perSheet * MOST_SHEETS
        if (left > 0) text.append("$left more spots are on no sheet; see index.html\n")
        return text.toString()
    }

    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 14f
    }

    private fun html(
        compared: List<Compared>,
        images: List<File>,
        withoutPageBefore: List<File>,
        before: File,
        after: File,
        report: File
    ) = buildString {
        append("<!doctype html><meta charset=utf-8><title>Changed pages</title>")
        append("<style>body{font-family:sans-serif}div{display:grid;grid-template-columns:repeat(4,1fr);gap:8px}a{color:inherit;text-decoration:none}b{display:block}img{width:100%}</style>")
        append("<p>Click a picture for full size.</p>")
        val changed = compared.map { it.name }.toSet()
        for (original in images.filter { it.nameWithoutExtension in changed || it in withoutPageBefore }) {
            val name = original.nameWithoutExtension
            // Copied next to the page, because some viewers do not load files from outside its folder.
            original.copyTo(File(report, "original/${original.name}"), overwrite = true)
            for ((folder, pages) in listOf("before" to before, "after" to after)) {
                val page = File(pages, "$name.png")
                if (page.exists()) page.copyTo(File(report, "$folder/$name.png"), overwrite = true)
            }
            val pictures = listOf(
                "Original" to "original/${original.name}",
                "Before" to "before/$name.png",
                "After" to "after/$name.png",
                "Changes: red is gone, green is new" to "overlay/$name.png"
            )
            append("<h2>$name</h2><div>")
            for ((label, picture) in pictures) {
                // A new image has no page before and no changes.
                if (File(report, picture).exists()) {
                    append("<a href=\"$picture\"><b>$label</b><img src=\"$picture\"></a>")
                } else {
                    append("<span><b>$label</b>none</span>")
                }
            }
            append("</div>")
        }
    }

    private fun page(image: Bitmap) = ComparedPage(pixelsOf(image), image.width, image.height)

    private fun pixelsOf(image: Bitmap): IntArray {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        return pixels
    }

    private fun save(picture: Bitmap, file: File) {
        file.parentFile!!.mkdirs()
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun folder(variable: String) = System.getenv(variable)?.let(::File)
}
