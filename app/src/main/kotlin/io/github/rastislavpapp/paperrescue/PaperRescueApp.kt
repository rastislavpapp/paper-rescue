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

/**
 * Holds the objects that exist once in the whole app. [MainActivity] cannot hold them: sharing an image from another app
 * can open a second one beside the first, and both have to use the same image folder.
 */
class PaperRescueApp : Application() {
    val imageFolder by lazy { ImageFolder(this) }
    val originalCopies by lazy { OriginalCopies(this) }
}
