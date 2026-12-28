/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.AutoCloseOutputStream
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.util.Log
import io.github.rastislavpapp.paperrescue.R
import io.github.rastislavpapp.paperrescue.TAG
import io.github.rastislavpapp.paperrescue.common.ImageLoader
import java.util.concurrent.Executors

/**
 * Gives [document] to the system's print dialog as a PDF file.
 *
 * The dialog first asks for the layout, and again whenever the user changes the paper. Then it asks for the pages it
 * needs: a few for its preview, and all of them to print. They are written in the background, while the dialog shows
 * the wait. The dialog can cancel the writing, which then stops before the next image.
 */
internal class DocumentAdapter(
    private val context: Context,
    private val document: DocumentToPrint
) : PrintDocumentAdapter() {

    /** The paper of the last layout, null before the first one. */
    private var paper: Paper? = null

    private val background = Executors.newSingleThreadExecutor()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellation: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        val newPaper = Paper.of(newAttributes)
        val changed = newPaper != paper
        paper = newPaper
        val info = PrintDocumentInfo.Builder(document.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(document.images.size)
            .build()
        callback.onLayoutFinished(info, changed)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellation: CancellationSignal,
        callback: WriteResultCallback
    ) {
        val paper = checkNotNull(paper) { "Asked for pages before the layout" }
        background.execute {
            try {
                val lastPage = document.images.lastIndex
                val written = pages.map { PageRange(it.start, it.end.coerceAtMost(lastPage)) }
                AutoCloseOutputStream(destination).buffered().use { output ->
                    val file = PdfjetFile(output)
                    written.flatMap { it.start..it.end }.forEach { page ->
                        cancellation.throwIfCanceled()
                        file.add(document.images[page], paper)
                    }
                    cancellation.throwIfCanceled()
                    file.finish()
                }
                callback.onWriteFinished(written.toTypedArray())
            } catch (e: Exception) {
                // Cancelling can also close the file, which then fails the writing.
                if (cancellation.isCanceled) {
                    callback.onWriteCancelled()
                } else {
                    Log.w(TAG, "Cannot write the document", e)
                    callback.onWriteFailed(messageFor(e))
                }
            }
        }
    }

    override fun onFinish() = background.shutdown()

    /** Another app can replace the file after [ImageToPrint.size] was read, so the content says what fits the paper. */
    private fun PdfFile.add(image: ImageToPrint, paper: Paper) = try {
        val content = image.read()
        addPage(paper, content, paper.place(ImageLoader.sizeOf(content)))
    } catch (e: Exception) {
        throw ImageFailed(image, e)
    } catch (e: OutOfMemoryError) {
        // One huge image. The app can go on without it.
        throw ImageFailed(image, e)
    }

    private fun messageFor(failure: Exception): String =
        if (failure is ImageFailed) context.getString(R.string.print_image_failed, failure.image.name)
        else context.getString(R.string.print_failed)

    private class ImageFailed(val image: ImageToPrint, cause: Throwable) : Exception(image.name, cause)
}
