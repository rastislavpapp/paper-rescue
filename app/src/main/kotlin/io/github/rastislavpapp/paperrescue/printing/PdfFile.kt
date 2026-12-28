/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

/** Writes a PDF file page by page, so memory use does not grow with the number of pages. */
internal interface PdfFile {

    /**
     * Adds a page of [paper] with one image, put where [placement] says. [image] is the content of an image file, of any
     * kind that Android can open.
     */
    fun addPage(paper: Paper, image: ByteArray, placement: Placement)

    /** Writes the end of the file, without which nothing can open it. */
    fun finish()
}
