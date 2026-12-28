/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

// Only classes of this package can create the callbacks of an adapter.
package android.print

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Stands in for Android's print screen, which asks [adapter] for the document. */
class FakePrintScreen(private val adapter: PrintDocumentAdapter) {

    private var attributes = PrintAttributes.Builder().build()

    /** What the adapter said about the document at the last [layout]. */
    var info: PrintDocumentInfo? = null
        private set

    /** Whether the pages differ from the layout before, so that the print screen has to ask for them again. */
    var changed = false
        private set

    /** Called when the user picks the paper, or turns it. */
    fun layout(paper: PrintAttributes.MediaSize, margins: PrintAttributes.Margins = PrintAttributes.Margins.NO_MARGINS) {
        val before = attributes
        attributes = PrintAttributes.Builder().setMediaSize(paper).setMinMargins(margins).build()
        adapter.onLayout(before, attributes, CancellationSignal(), object : PrintDocumentAdapter.LayoutResultCallback() {
            override fun onLayoutFinished(info: PrintDocumentInfo, changed: Boolean) {
                this@FakePrintScreen.info = info
                this@FakePrintScreen.changed = changed
            }
        }, Bundle())
    }

    /** Asks for [pages] in [file], and waits for the answer. */
    fun write(
        file: File,
        vararg pages: PageRange = arrayOf(PageRange.ALL_PAGES),
        cancellation: CancellationSignal = CancellationSignal()
    ): WriteResult {
        val answered = CountDownLatch(1)
        var result: WriteResult? = null
        fun answer(with: WriteResult) {
            check(result == null) { "Answered twice" }
            result = with
            answered.countDown()
        }
        val access = ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or
            ParcelFileDescriptor.MODE_TRUNCATE
        val destination = ParcelFileDescriptor.open(file, access)
        adapter.onWrite(pages, destination, cancellation, object : PrintDocumentAdapter.WriteResultCallback() {
            override fun onWriteFinished(pages: Array<PageRange>) = answer(WriteResult.Finished(pages.toList()))
            override fun onWriteFailed(error: CharSequence?) = answer(WriteResult.Failed(error?.toString()))
            override fun onWriteCancelled() = answer(WriteResult.Cancelled)
        })
        check(answered.await(10, TimeUnit.SECONDS)) { "The adapter never answered" }
        return result!!
    }
}

sealed interface WriteResult {
    data class Finished(val pages: List<PageRange>) : WriteResult
    data class Failed(val message: String?) : WriteResult
    data object Cancelled : WriteResult
}
