/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import io.github.rastislavpapp.paperrescue.printing.DocumentToPrint

/** What the user is asked to confirm: printing [readable], though [unreadable] more images could not be read. */
class IncompleteDocument(val readable: DocumentToPrint, val unreadable: Int)
