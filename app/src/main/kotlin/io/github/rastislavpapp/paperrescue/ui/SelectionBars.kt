/*
 * Paper Rescue - turns a colored image into a printed coloring page.
 * Copyright (C) 2026 Rastislav Papp
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.rastislavpapp.paperrescue.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rastislavpapp.paperrescue.R

/** The opacity, from 0 to 1, of buttons and images that do not react to a tap. Material Design uses the same. */
internal const val DISABLED_ALPHA = 0.38f

/** Replaces the top bar of a screen while the user selects images on it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(selected: Int, allSelected: Boolean, onClose: () -> Unit, onSelectAll: () -> Unit) {
    TopAppBar(
        title = {
            Text(stringResource(R.string.selected_count, selected), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
            }
        },
        actions = {
            TextButton(onClick = onSelectAll, enabled = !allSelected) { Text(stringResource(R.string.select_all)) }
        }
    )
}

/** What to do with the selected images: a button for each of [actions], and one with a menu for [more], if any. */
@Composable
fun SelectionActionBar(actions: List<Action>, more: List<Action>, enabled: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 4.dp)) {
            actions.forEach { BarButton(it, enabled && it.enabled, Modifier.weight(1f)) }
            if (more.isNotEmpty()) {
                Box(Modifier.weight(1f)) {
                    WithMenu(more) { open ->
                        BarButton(Action(R.string.more, R.drawable.ic_more, onClick = open), enabled, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun BarButton(action: Action, enabled: Boolean, modifier: Modifier) {
    Column(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = action.onClick)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .heightIn(min = 72.dp)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        action.icon?.let { Icon(painterResource(it), null) }
        Text(
            stringResource(action.label),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
