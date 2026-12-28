/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.coloringpage

import io.github.rastislavpapp.paperrescue.coloringpage.pencilfilter.PencilFilterConverter

/** Creates a [ColoringPageConverter]. Code outside this module cannot see the class that implements it. */
public object ColoringPageConverterFactory {

    public fun create(): ColoringPageConverter = PencilFilterConverter()
}
