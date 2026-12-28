/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue

import android.content.Context
import androidx.annotation.StringRes

/** A short message for the user. [counts] fill the placeholders of [text], in order. */
data class Message(@param:StringRes val text: Int, val counts: List<Int>) {

    constructor(@StringRes text: Int, vararg counts: Int) : this(text, counts.toList())

    fun inLanguageOf(context: Context): String = context.getString(text, *counts.toTypedArray())
}
