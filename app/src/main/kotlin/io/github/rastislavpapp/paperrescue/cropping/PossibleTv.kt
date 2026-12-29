/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.cropping

/** What may be the picture of a TV. The higher the [score], the more it looks like one. */
internal class PossibleTv(val corners: Corners, val score: Float)

/** Whether a TV in [photo] could have this size and shape. */
internal fun Corners.fitTv(photo: Brightness): Boolean =
    isUsable && area >= TvLimits.SMALLEST && proportions(photo.width, photo.height) in TvLimits.PROPORTIONS
