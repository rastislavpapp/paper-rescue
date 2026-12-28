/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.rastislavpapp.paperrescue.R

/** The ⋮ button of a top bar, with its menu. Shows nothing if there is nothing in it. */
@Composable
fun MoreMenu(entries: List<Action>) {
    if (entries.isEmpty()) return
    WithMenu(entries) { open ->
        IconButton(onClick = open) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more))
        }
    }
}

/** Shows [button], and the menu beside it once the button calls the function it is given. */
@Composable
fun WithMenu(entries: List<Action>, button: @Composable (open: () -> Unit) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        button { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(stringResource(entry.label)) },
                    enabled = entry.enabled,
                    onClick = {
                        isOpen = false
                        entry.onClick()
                    }
                )
            }
        }
    }
}
