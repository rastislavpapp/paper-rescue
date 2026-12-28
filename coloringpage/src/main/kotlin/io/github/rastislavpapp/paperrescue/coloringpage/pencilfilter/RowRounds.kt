/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.ConversionProgress
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep

/**
 * Reports the rounds of a [step] that goes through all [rows] of an image once. A round is an equal share of the rows,
 * whichever they are, because several processor cores work on different parts of the image.
 *
 * If a report throws an exception, [rowDone] throws it again after every later row. Otherwise only one part of the
 * image would stop, and the other processor cores would finish theirs, although nobody needs them anymore.
 */
internal class RowRounds(
    private val step: ConversionStep,
    private val rows: Int,
    private val progress: ConversionProgress
) {
    private var rowsDone = 0
    private var round = 1
    private var stoppedBy: Throwable? = null

    init {
        progress.onRound(step, round)
    }

    @Synchronized
    fun rowDone() {
        stoppedBy?.let { throw it }
        rowsDone++
        val next = 1 + rowsDone * step.rounds / rows
        if (next == round || next > step.rounds) return
        round = next
        try {
            progress.onRound(step, round)
        } catch (e: Throwable) {
            stoppedBy = e
            throw e
        }
    }
}
