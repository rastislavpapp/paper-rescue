/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.common

import android.graphics.Bitmap
import io.github.rastislavpapp.paperrescue.coloringpage.ConversionStep

/**
 * How far the making of a coloring page is. The [step] is null while the image is still being opened. The [round] says
 * which part of the step is being done, from 1 to [ConversionStep.rounds]. It is 1 if the step has only one part. The
 * [preview] shows the image at first, and then what the page looks like so far. It is null until the image is open.
 */
class PageProgress(val step: ConversionStep? = null, val round: Int = 1, val preview: Bitmap? = null)
