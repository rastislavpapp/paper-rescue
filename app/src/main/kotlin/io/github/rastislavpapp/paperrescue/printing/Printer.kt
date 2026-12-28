/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.app.Activity
import android.print.PrintAttributes
import android.print.PrintManager

/** Prints images through the system's print dialog, where the user picks the printer and the paper. */
object Printer {

    /** Opens the print dialog. Throws a [RuntimeException] if the phone cannot do that. */
    fun open(activity: Activity, document: DocumentToPrint) {
        val manager = checkNotNull(activity.getSystemService(PrintManager::class.java)) { "This phone cannot print" }
        manager.print(document.name, DocumentAdapter(activity, document), wishesFor(document))
    }

    /**
     * What the dialog starts with. The user can change all of it, and the printer need not support printing on both
     * sides. The paper has no size here, only a direction, so Android picks the usual size of the phone's region.
     */
    internal fun wishesFor(document: DocumentToPrint): PrintAttributes = PrintAttributes.Builder()
        .setMediaSize(
            if (document.images.all { it.isWide }) PrintAttributes.MediaSize.UNKNOWN_LANDSCAPE
            else PrintAttributes.MediaSize.UNKNOWN_PORTRAIT
        )
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .setDuplexMode(PrintAttributes.DUPLEX_MODE_LONG_EDGE)
        .build()
}
