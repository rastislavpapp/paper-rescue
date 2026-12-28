/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

/** A small layer, read as if it had been scaled to this size. For smooth values, that saves much memory. */
internal class Enlarged(private val small: Layer, private val width: Int, private val height: Int) {

    operator fun get(i: Int): Float =
        small.between((i % width + 0.5) * small.width / width - 0.5, (i / width + 0.5) * small.height / height - 0.5)
}
