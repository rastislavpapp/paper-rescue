/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

/** How the user selects images on a screen. [selected] is null while the user is not selecting. */
class Selecting(
    val selected: Set<String>?,
    val onStart: () -> Unit,
    val onToggle: (name: String) -> Unit,
    val onSelectAll: () -> Unit,
    val onEnd: () -> Unit
)
