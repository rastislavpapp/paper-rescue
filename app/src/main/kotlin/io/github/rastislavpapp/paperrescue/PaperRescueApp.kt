/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.app.Application
import io.github.rastislavpapp.paperrescue.common.OriginalCopies
import io.github.rastislavpapp.paperrescue.imagefolder.ImageFolder

/** Holds what all screens share. A shared image can open a second copy of the main screen. */
class PaperRescueApp : Application() {
    val imageFolder by lazy { ImageFolder(this) }
    val originalCopies by lazy { OriginalCopies(this) }
}
