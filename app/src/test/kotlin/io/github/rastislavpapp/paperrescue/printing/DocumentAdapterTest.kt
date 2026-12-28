/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.os.CancellationSignal
import android.print.FakePrintScreen
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintAttributes.Margins
import android.print.PrintAttributes.MediaSize
import android.print.WriteResult
import android.util.Size
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import com.pdfjet.PDF
import io.github.rastislavpapp.paperrescue.PaperRescueApp
import io.github.rastislavpapp.paperrescue.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

/** 4 by 8 inches, so 288 by 576 points. */
private val TALL_PAPER = MediaSize("tall", "Tall", 4000, 8000)

@RunWith(RobolectricTestRunner::class)
class DocumentAdapterTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<PaperRescueApp>()

    @Test
    fun `each image gets a page of the chosen paper, in the order given`() {
        val screen = printScreen(image(10, 20), image(11, 20), image(12, 20))
        screen.layout(TALL_PAPER)

        assertEquals("Frozen", screen.info!!.name)
        assertEquals(3, screen.info!!.pageCount)
        assertEquals(WriteResult.Finished(listOf(PageRange(0, 2))), screen.write(file))
        val pages = readPages()
        assertEquals(listOf(10, 11, 12), pages.map { it.imageWidth })
        assertEquals(setOf(288f to 576f), pages.map { it.width to it.height }.toSet())
    }

    @Test
    fun `an image is as large as fits, in the middle`() {
        // 288 points wide, so 288 high, with 144 left above and below.
        assertEquals(Corners(0f, 144f, 288f, 432f, turned = false), drawn(image(30, 30), TALL_PAPER))
    }

    @Test
    fun `a wide image is turned on tall paper, and a tall one on wide paper`() {
        assertEquals(Corners(0f, 0f, 288f, 576f, turned = true), drawn(image(40, 20), TALL_PAPER))
        assertEquals(Corners(0f, 0f, 576f, 288f, turned = true), drawn(image(20, 40), TALL_PAPER.asLandscape()))
    }

    @Test
    fun `an image that already suits the paper is not turned`() {
        assertEquals(Corners(0f, 0f, 288f, 576f, turned = false), drawn(image(20, 40), TALL_PAPER))
        assertEquals(Corners(0f, 0f, 576f, 288f, turned = false), drawn(image(40, 20), TALL_PAPER.asLandscape()))
    }

    @Test
    fun `an image stays inside the margins the printer cannot print on`() {
        // In thousandths of an inch: left 36 points, top 72, right 36, bottom 72. That leaves 216 by 432.
        val margins = Margins(500, 1000, 500, 1000)

        assertEquals(Corners(36f, 72f, 252f, 504f, turned = false), drawn(image(20, 40), TALL_PAPER, margins))
    }

    @Test
    fun `only the pages asked for are written`() {
        val screen = printScreen(image(10, 20), image(11, 20), image(12, 20), image(13, 20))
        screen.layout(TALL_PAPER)

        val result = screen.write(file, PageRange(0, 0), PageRange(2, 3))

        assertEquals(WriteResult.Finished(listOf(PageRange(0, 0), PageRange(2, 3))), result)
        assertEquals(listOf(10, 12, 13), readPages().map { it.imageWidth })
    }

    @Test
    fun `the pages change with the paper, and not without it`() {
        val screen = printScreen(image(10, 20))
        screen.layout(TALL_PAPER)
        assertTrue(screen.changed)
        screen.layout(TALL_PAPER)
        assertFalse(screen.changed)
        screen.layout(TALL_PAPER.asLandscape())
        assertTrue(screen.changed)
    }

    @Test
    fun `an image that the PDF library refuses is converted`() {
        val webp = image(12, 24, Bitmap.CompressFormat.WEBP_LOSSLESS)

        assertEquals(Corners(0f, 0f, 288f, 576f, turned = false), drawn(webp, TALL_PAPER))
    }

    @Test
    fun `an image that fails while writing stops the job with a message`() {
        val broken = ImageToPrint("olaf.png", Size(10, 20)) { throw IOException("Gone") }
        val screen = printScreen(image(10, 20), broken)
        screen.layout(TALL_PAPER)

        assertEquals(WriteResult.Failed(app.getString(R.string.print_image_failed, "olaf.png")), screen.write(file))
    }

    @Test
    fun `a damaged image stops the job as well`() {
        val screen = printScreen(ImageToPrint("olaf.png", Size(10, 20)) { byteArrayOf(1, 2, 3) })
        screen.layout(TALL_PAPER)

        assertEquals(WriteResult.Failed(app.getString(R.string.print_image_failed, "olaf.png")), screen.write(file))
    }

    @Test
    fun `an image too large for the memory stops the job as well`() {
        val screen = printScreen(ImageToPrint("olaf.png", Size(10, 20)) { throw OutOfMemoryError() })
        screen.layout(TALL_PAPER)

        assertEquals(WriteResult.Failed(app.getString(R.string.print_image_failed, "olaf.png")), screen.write(file))
    }

    @Test
    fun `an image replaced since it was checked keeps its proportions`() {
        val replaced = ImageToPrint("olaf.png", Size(20, 40)) { png(30, 30) }

        assertEquals(Corners(0f, 144f, 288f, 432f, turned = false), drawn(replaced, TALL_PAPER))
    }

    @Test
    fun `cancelling stops before the next image`() {
        val cancellation = CancellationSignal()
        var read = 0
        val cancelling = ImageToPrint("a.png", Size(10, 20)) {
            read++
            cancellation.cancel()
            png(10, 20)
        }
        val screen = printScreen(cancelling, ImageToPrint("b.png", Size(10, 20)) { read++; png(10, 20) })
        screen.layout(TALL_PAPER)

        assertEquals(WriteResult.Cancelled, screen.write(file, cancellation = cancellation))
        assertEquals(1, read)
    }

    @Test
    fun `the paper starts wide only if every image is, and both sides and color are used if possible`() {
        val wide = Printer.wishesFor(DocumentToPrint("Wide", listOf(image(40, 20), image(30, 20))))
        val mixed = Printer.wishesFor(DocumentToPrint("Mixed", listOf(image(40, 20), image(20, 40))))
        val square = Printer.wishesFor(DocumentToPrint("Square", listOf(image(20, 20))))

        assertEquals(MediaSize.UNKNOWN_LANDSCAPE, wide.mediaSize)
        assertEquals(MediaSize.UNKNOWN_PORTRAIT, mixed.mediaSize)
        assertEquals(MediaSize.UNKNOWN_PORTRAIT, square.mediaSize)
        assertEquals(PrintAttributes.DUPLEX_MODE_LONG_EDGE, wide.duplexMode)
        assertEquals(PrintAttributes.COLOR_MODE_COLOR, wide.colorMode)
    }

    private val file: File by lazy { temporary.newFile("document.pdf") }

    private fun printScreen(vararg images: ImageToPrint) =
        FakePrintScreen(DocumentAdapter(app, DocumentToPrint("Frozen", images.toList())))

    private fun image(width: Int, height: Int, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG) =
        ImageToPrint("image", Size(width, height)) { fileOf(width, height, format) }

    private fun png(width: Int, height: Int) = fileOf(width, height, Bitmap.CompressFormat.PNG)

    private fun fileOf(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val image = createBitmap(width, height).apply { eraseColor(Color.RED) }
        return ByteArrayOutputStream().also { image.compress(format, 100, it) }.toByteArray()
    }

    private fun drawn(image: ImageToPrint, paper: MediaSize, margins: Margins = Margins.NO_MARGINS): Corners {
        val screen = printScreen(image)
        screen.layout(paper, margins)
        assertEquals(WriteResult.Finished(listOf(PageRange(0, 0))), screen.write(file))
        return readPages().single().corners
    }

    /** Where an image is on its page, in points from the top left corner. */
    private data class Corners(
        val left: Float, val top: Float, val right: Float, val bottom: Float, val turned: Boolean
    )

    private class PrintedPage(val width: Float, val height: Float, val imageWidth: Int, val corners: Corners)

    private fun readPages(): List<PrintedPage> {
        val pdf = PDF()
        val objects = file.inputStream().use { pdf.read(it) }
        return pdf.getPageObjects(objects).map { page ->
            val size = page.pageSize
            val content = page.getContentObject(objects).data.decodeToString()
            val drawnImage = Regex("/Im([0-9]+) Do").findAll(content).single().groupValues[1].toInt()
            val image = objects.first { it.number == drawnImage }
            PrintedPage(size.width, size.height, image.getValue("/Width").toInt(), cornersIn(content, size.height))
        }
    }

    /**
     * Follows the "cm" operators of a page, which together say where the corners of the image, 0 and 1, go. PDF counts
     * points from the bottom left corner.
     */
    private fun cornersIn(content: String, pageHeight: Float): Corners {
        val number = "(-?[0-9.]+)"
        val cm = Regex(List(6) { number }.joinToString("\\s+") + "\\s+cm")
        val matrix = Matrix()
        cm.findAll(content).forEach { match ->
            val n = match.destructured.toList().map { it.toFloat() }
            matrix.preConcat(Matrix().apply { setValues(floatArrayOf(n[0], n[2], n[4], n[1], n[3], n[5], 0f, 0f, 1f)) })
        }
        val area = RectF(0f, 0f, 1f, 1f).also { matrix.mapRect(it) }
        val alongImage = floatArrayOf(1f, 0f).also { matrix.mapVectors(it) }
        return Corners(
            rounded(area.left), rounded(pageHeight - area.bottom), rounded(area.right), rounded(pageHeight - area.top),
            turned = abs(alongImage[1]) > abs(alongImage[0])
        )
    }

    private fun rounded(points: Float) = (points * 10).roundToInt() / 10f
}
