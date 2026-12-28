/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.graphics.Bitmap
import com.pdfjet.Image
import com.pdfjet.ImageData
import com.pdfjet.PDF
import com.pdfjet.Page
import com.pdfjet.PageSize
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import io.github.rastislavpapp.paperrescue.common.onWhiteBackground
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** From 0 to 100. At this quality the losses of a JPEG do not show on paper. */
private const val JPEG_QUALITY = 95

/** Writes a PDF file to [output] with the PDFjet library. Nothing else in the app uses that library. */
internal class PdfjetFile(output: OutputStream) : PdfFile {

    private val pdf = PDF(output)

    override fun addPage(paper: Paper, image: ByteArray, placement: Placement) {
        val drawn = Image(pdf, dataOf(image))
        // PDFjet scales the image first and then turns it.
        val width = if (placement.turned) placement.height else placement.width
        val height = if (placement.turned) placement.width else placement.height
        drawn.scaleBy(width / drawn.width, height / drawn.height)
        if (placement.turned) drawn.setRotation(90)
        drawn.setLocation(placement.left, placement.top)
        drawn.drawOn(Page(pdf, PageSize(paper.width, paper.height)))
    }

    /** Leaves the output open, for the caller to close. */
    override fun finish() = pdf.complete(false)

    /** PDFjet takes most JPEG and PNG files as they are. It refuses others, such as WebP and interlaced PNG. */
    private fun dataOf(image: ByteArray): ImageData = try {
        ImageData(image)
    } catch (_: Exception) {
        ImageData(toJpeg(image))
    }

    private fun toJpeg(image: ByteArray): ByteArray {
        val opened = ImageLoader.load(image, maxSide = ImageLoader.A4_LONG_SIDE_AT_300_DPI).onWhiteBackground()
        val jpeg = ByteArrayOutputStream()
        check(opened.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)) { "Cannot convert the image" }
        return jpeg.toByteArray()
    }
}
