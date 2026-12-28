/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** Something the user can do, shown as a button or a menu entry. [icon] is for the places that show one. */
class Action(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)
