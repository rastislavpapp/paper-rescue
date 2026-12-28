/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

/**
 * A small image of an unfinished coloring page. It looks like a pencil sketch, with more texture than the page will
 * have. Its [pixels] are colors in the same form as those of the page that [ColoringPageConverter.convert] returns.
 */
public class ConversionPreview internal constructor(
    public val pixels: IntArray,
    public val width: Int,
    public val height: Int
)
