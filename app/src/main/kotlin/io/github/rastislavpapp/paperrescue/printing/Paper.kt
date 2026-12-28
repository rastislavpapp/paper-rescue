/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.printing

import android.print.PrintAttributes
import android.util.Size
import kotlin.math.min

private const val POINTS_PER_INCH = 72f

/** Android gives the sizes of paper and margins in mils, which are thousandths of an inch. */
private const val MILS_PER_INCH = 1000f

/**
 * The paper of a print job. All lengths are in points, as in a PDF file: 72 points are an inch. The printer cannot
 * print on the margins.
 */
internal data class Paper(
    val width: Float,
    val height: Float,
    val leftMargin: Float,
    val topMargin: Float,
    val rightMargin: Float,
    val bottomMargin: Float
) {
    /** Puts an image of [size] in the middle, as large as fits between the margins. Turns it if that makes it larger. */
    fun place(size: Size): Placement {
        val roomAcross = width - leftMargin - rightMargin
        val roomDown = height - topMargin - bottomMargin
        val upright = min(roomAcross / size.width, roomDown / size.height)
        val turned = min(roomAcross / size.height, roomDown / size.width)

        val turn = turned > upright
        val across = if (turn) size.height * turned else size.width * upright
        val down = if (turn) size.width * turned else size.height * upright
        return Placement(
            left = leftMargin + (roomAcross - across) / 2,
            top = topMargin + (roomDown - down) / 2,
            width = across,
            height = down,
            turned = turn
        )
    }

    companion object {
        /** The paper that the user has chosen in the print dialog. */
        fun of(attributes: PrintAttributes): Paper {
            val size = requireNotNull(attributes.mediaSize) { "No paper size" }
            val margins = attributes.minMargins ?: PrintAttributes.Margins.NO_MARGINS
            return Paper(
                points(size.widthMils), points(size.heightMils),
                points(margins.leftMils), points(margins.topMils), points(margins.rightMils), points(margins.bottomMils)
            )
        }

        private fun points(mils: Int) = mils * POINTS_PER_INCH / MILS_PER_INCH
    }
}

/**
 * Where an image goes on its page, in points from the top left corner. [width] and [height] are those of the area it
 * covers there. If [turned] is set, the image is turned by 90 degrees to cover it.
 */
internal data class Placement(val left: Float, val top: Float, val width: Float, val height: Float, val turned: Boolean)
