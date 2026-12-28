/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage.raster

import java.util.stream.IntStream

/** Does the rows of an image on several processor cores at once. */
internal fun forEachRow(height: Int, action: (Int) -> Unit) = IntStream.range(0, height).parallel().forEach { action(it) }
