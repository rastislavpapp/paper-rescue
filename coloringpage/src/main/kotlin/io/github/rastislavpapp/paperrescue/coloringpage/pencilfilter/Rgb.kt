/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter

import io.github.rastislavpapp.paperrescue.coloringpage.raster.Brightness
import kotlin.math.hypot

/** An average color. */
internal class Rgb(private val red: Double, private val green: Double, private val blue: Double) {
    val brightness: Double get() = Brightness.of(red, green, blue)

    /** How different the colors are apart from their brightness, so that a shadow on half a face matters less. */
    fun tintDifferenceTo(other: Rgb): Double =
        hypot((red - green) - (other.red - other.green), (blue - green) - (other.blue - other.green))
}
