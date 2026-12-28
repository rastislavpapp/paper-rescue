/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

/** Makes gray colors, in the form that [ColorImage] describes and with no transparency. */
internal object Gray {

    /** The [brightness] goes from 0 for black to 255 for white. */
    fun of(brightness: Int): Int = 0xff shl 24 or (brightness shl 16) or (brightness shl 8) or brightness
}
